package com.example.wellbot

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** targetX / bucketX are in frame pixels. */
class Move(val targetX: Float, val bucketX: Float, val bucketY: Float)

/**
 * Tracks every rock's velocity (they fall diagonally), predicts where each one will be when it
 * reaches the bucket, and picks the safest spot that still grabs gems. Tune the constants.
 */
class Controller(private val w: Int, val h: Int) {
    companion object {
        const val BUCKET_HALF = 0.125f // bucket half-width as a fraction of screen width
        const val CLEAR_PAD = 0.03f    // extra clearance around rocks (fraction of width)
        const val BUCKET_SPEED = 1.2f  // screen widths per second the bucket can travel
        const val DEFAULT_VY = 0.5f    // screen heights per second things fall (until measured)
        const val LOOK_S = 1.8f        // how many seconds ahead to plan
        const val MOVE_COST = 0.4f     // higher = lazier
    }

    private class Track(var x: Float, var y: Float, var w: Int, var t: Long) {
        var vx = 0f
        var vy = 0f
        var hasV = false
        var ax = x
        var ay = y
        var at = t
    }

    private class Threat(val x: Float, val vx: Float, val r: Float, val times: FloatArray)

    private val tracks = ArrayList<Track>()
    private var scrollVy = h * DEFAULT_VY
    private var lastBX = w / 2f
    private var lastBY = h * 0.66f

    fun reset() { tracks.clear() }

    private fun update(rocks: List<Blob>, now: Long) {
        val matched = HashSet<Track>()
        val fresh = ArrayList<Track>()
        for (r in rocks) {
            var best: Track? = null
            var bd = Float.MAX_VALUE
            for (t in tracks) {
                if (t in matched) continue
                val dt = (now - t.t) / 1e9f
                val px = t.x + t.vx * dt
                val py = t.y + (if (t.hasV) t.vy else scrollVy) * dt
                val dx = abs(r.cx - px)
                val dy = abs(r.cy - py)
                val gx = w * 0.10f + w * 0.8f * dt
                val gy = h * 0.10f + h * 0.15f * dt
                if (dx < gx && dy < gy && dx + dy < bd) { bd = dx + dy; best = t }
            }
            if (best == null) { fresh.add(Track(r.cx, r.cy, r.w, now)); continue }
            matched.add(best)
            best.x = r.cx; best.y = r.cy; best.w = r.w; best.t = now
            val el = (now - best.at) / 1e9f
            if (el >= 0.15f) {
                val nvx = (best.x - best.ax) / el
                val nvy = (best.y - best.ay) / el
                if (best.hasV) {
                    best.vx = 0.5f * best.vx + 0.5f * nvx
                    best.vy = 0.5f * best.vy + 0.5f * nvy
                } else {
                    best.vx = nvx; best.vy = nvy; best.hasV = true
                }
                best.ax = best.x; best.ay = best.y; best.at = now
            }
        }
        tracks.removeAll { now - it.t > 900_000_000L }
        tracks.addAll(fresh)
        val vys = tracks.filter { it.hasV && it.vy > h * 0.15f }.map { it.vy }.sorted()
        if (vys.isNotEmpty()) scrollVy = 0.8f * scrollVy + 0.2f * vys[vys.size / 2]
    }

    fun decide(s: Scene, now: Long): Move {
        update(s.rocks, now)
        if (s.hasBucket) { lastBX = s.bucketX; lastBY = s.bucketY }
        val bx = lastBX
        val by = lastBY
        val half = w * BUCKET_HALF
        val vb = w * BUCKET_SPEED
        val pad = h * 0.09f

        val threats = ArrayList<Threat>()
        for (t in tracks) {
            val age = (now - t.t) / 1e9f
            if (age > 0.9f) continue
            var vy = if (t.hasV) t.vy else scrollVy
            if (abs(vy) < h * 0.1f) vy = scrollVy
            val vx = if (t.hasV) t.vx else 0f
            val x0 = t.x + vx * age
            val y0 = t.y + vy * age
            val tc = (by - y0) / vy
            val dtw = pad / abs(vy)
            if (tc + dtw < -0.05f || tc - dtw > LOOK_S) continue
            if (!t.hasV && tc > 0.35f) continue // sideways drift unknown yet; wait for a measurement
            val a = max(tc - dtw, 0f)
            val b = max(tc + dtw, 0f)
            threats.add(Threat(x0, vx, t.w / 2f + half + w * CLEAR_PAD, floatArrayOf(a, (a + b) / 2f, b)))
        }

        var bestX = bx
        var bestScore = Float.MAX_VALUE
        var x = half
        while (x <= w - half) {
            val dist = abs(x - bx)
            val dir = if (x >= bx) 1f else -1f
            var pen = 0f
            for (th in threats) {
                for (tt in th.times) {
                    val xb = bx + dir * min(dist, vb * tt)
                    if (abs(xb - (th.x + th.vx * tt)) < th.r) {
                        pen += 1000f * (1f - 0.4f * min(tt, LOOK_S) / LOOK_S)
                        break
                    }
                }
            }
            var bonus = 0f
            for (g in s.gems) {
                val tg = (by - g.cy) / scrollVy
                if (tg < -0.05f || tg > 1.4f) continue
                if (dist / vb > tg + 0.15f) continue
                if (abs(x - g.cx) < half * 0.75f) bonus += min(g.area, 60) * (1f - 0.4f * tg / 1.4f)
            }
            val score = pen + MOVE_COST * dist - bonus
            if (score < bestScore) { bestScore = score; bestX = x }
            x += 3f
        }
        return Move(bestX, bx, by)
    }
}
