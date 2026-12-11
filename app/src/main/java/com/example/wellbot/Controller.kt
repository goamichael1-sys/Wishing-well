package com.example.wellbot

import kotlin.math.abs
import kotlin.math.max

class Move(val targetX: Float, val bucketX: Float, val bucketY: Float)

/** Picks the horizontal spot that dodges rocks and grabs gems. Tune the constants below. */
class Controller(private val w: Int, private val h: Int) {
    companion object {
        const val LOOK_ROCK = 0.40f   // how far ahead (fraction of screen height) rocks matter
        const val LOOK_GEM = 0.55f    // how far ahead gems attract
        const val BUCKET_HALF = 0.13f // bucket half-width as fraction of screen width
        const val MOVE_COST = 0.5f    // higher = lazier steering
        const val DEADZONE = 0.03f    // ignore moves smaller than this (fraction of width)
    }

    private var prevRocks: List<Blob> = emptyList()
    private var dir = 0f // > 0: rocks move down the screen, < 0: up
    private var lastBX = w / 2f
    private var lastBY = h * 0.70f

    fun reset() { prevRocks = emptyList(); dir = 0f }

    private fun updateDir(rocks: List<Blob>) {
        val dys = ArrayList<Float>()
        for (r in rocks) {
            var best: Blob? = null
            var bd = 1e9f
            for (p in prevRocks) {
                val dx = abs(p.cx - r.cx)
                if (dx < 6f && abs(r.cy - p.cy) < h * 0.12f && dx < bd) { bd = dx; best = p }
            }
            if (best != null) dys.add(r.cy - best.cy)
        }
        if (dys.isEmpty()) return
        dys.sort()
        val med = dys[dys.size / 2]
        if (abs(med) >= 0.5f) dir = 0.6f * dir + 0.4f * (if (med > 0) 1f else -1f)
    }

    fun decide(s: Scene): Move? {
        updateDir(s.rocks)
        prevRocks = s.rocks
        if (s.hasBucket) { lastBX = s.bucketX; lastBY = s.bucketY }
        val bx = lastBX
        val by = lastBY
        val d = if (dir > 0.2f) 1 else if (dir < -0.2f) -1 else 0

        fun approach(cy: Float): Float = when (d) {
            1 -> by - cy
            -1 -> cy - by
            else -> abs(cy - by)
        }

        val half = w * BUCKET_HALF
        val margin = half + w * 0.03f
        val lookR = h * LOOK_ROCK
        val lookG = h * LOOK_GEM
        val threats = s.rocks.filter { approach(it.cy) in (-0.08f * h)..lookR }
        val goodies = s.gems.filter { approach(it.cy) in (-0.02f * h)..lookG }
        if (threats.isEmpty() && goodies.isEmpty()) return null

        var bestX = bx
        var bestScore = Float.MAX_VALUE
        var x = half
        while (x <= w - half) {
            var pen = 0f
            for (r in threats) {
                if (abs(x - r.cx) < r.w / 2f + margin) {
                    pen += 1000f * (1f - 0.5f * max(0f, approach(r.cy)) / lookR)
                }
            }
            var bonus = 0f
            for (g in goodies) {
                if (abs(x - g.cx) < half * 0.8f) {
                    bonus += minOf(g.area, 60) * (1f - 0.6f * max(0f, approach(g.cy)) / lookG)
                }
            }
            val score = pen + MOVE_COST * abs(x - bx) - bonus
            if (score < bestScore) { bestScore = score; bestX = x }
            x += 3f
        }
        if (abs(bestX - bx) < w * DEADZONE) return null
        return Move(bestX, bx, by)
    }
}
