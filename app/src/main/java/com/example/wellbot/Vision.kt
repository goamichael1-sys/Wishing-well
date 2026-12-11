package com.example.wellbot

import kotlin.math.max
import kotlin.math.min

class Blob(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val area: Int) {
    val w: Int get() = x1 - x0 + 1
    val h: Int get() = y1 - y0 + 1
    val cx: Float get() = (x0 + x1) / 2f
    val cy: Float get() = (y0 + y1) / 2f
}

class Scene(
    val playing: Boolean,
    val hasBucket: Boolean,
    val bucketX: Float,
    val bucketY: Float,
    val rocks: List<Blob>,
    val gems: List<Blob>
)

/** Finds rocks (gray), the bucket (its flat silver bands) and gems (bright colours) in a small frame. */
object Vision {
    private fun label(mask: BooleanArray, w: Int, h: Int, minArea: Int): List<Blob> {
        val seen = BooleanArray(mask.size)
        val stack = IntArray(mask.size)
        val out = ArrayList<Blob>()
        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            var sp = 0
            stack[sp++] = start
            seen[start] = true
            var x0 = w
            var y0 = h
            var x1 = 0
            var y1 = 0
            var area = 0
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                area++
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                if (y > y1) y1 = y
                if (x > 0 && mask[p - 1] && !seen[p - 1]) { seen[p - 1] = true; stack[sp++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && !seen[p + 1]) { seen[p + 1] = true; stack[sp++] = p + 1 }
                if (y > 0 && mask[p - w] && !seen[p - w]) { seen[p - w] = true; stack[sp++] = p - w }
                if (y < h - 1 && mask[p + w] && !seen[p + w]) { seen[p + w] = true; stack[sp++] = p + w }
            }
            if (area >= minArea) out.add(Blob(x0, y0, x1, y1, area))
        }
        return out
    }

    fun analyze(px: IntArray, w: Int, h: Int): Scene {
        val rock = BooleanArray(w * h)
        val gem = BooleanArray(w * h)
        val topCut = (h * 0.20f).toInt()
        val botCut = (h * 0.90f).toInt()
        val m0 = (h * 0.25f).toInt()
        val m1 = (h * 0.85f).toInt()
        val ovX = (w * 0.70f).toInt()   // overlay button zone (top-right) is ignored
        val ovY = (h * 0.28f).toInt()
        var brown = 0
        var brownTotal = 0

        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val c = px[i]
                val r = (c shr 16) and 255
                val g = (c shr 8) and 255
                val b = c and 255
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val sat = if (mx == 0) 0f else (mx - mn).toFloat() / mx
                if (y in m0 until m1) {
                    brownTotal++
                    if (r > g && g * 10 >= b * 9 && sat in 0.15f..0.6f && mx in 64..166) brown++
                }
                if (y < topCut || y >= botCut) continue
                if (x >= ovX && y < ovY) continue
                if (sat < 0.14f && mx in 90..191) {
                    rock[i] = true
                } else if (sat > 0.45f) {
                    val gold = r > 190 && g > 140 && b < 130 && r >= g
                    val green = g > r + 30 && g > b + 10 && g > 110
                    val blue = b > r + 50 && b > g + 10 && mx > 130
                    val magenta = r > 150 && b > 150 && g < 120
                    if (gold || green || blue || magenta) gem[i] = true
                }
            }
        }

        val playing = brownTotal > 0 && brown.toFloat() / brownTotal > 0.35f
        if (!playing) return Scene(false, false, w / 2f, h * 0.7f, emptyList(), emptyList())

        val rocks = ArrayList<Blob>()
        val bands = ArrayList<Blob>()
        for (b in label(rock, w, h, 12)) {
            if (b.w >= 2.2f * b.h && b.h <= 10 && b.w >= 14) bands.add(b)
            else if (b.area >= 110 && b.w <= 2.2f * b.h && b.h <= 2.2f * b.w) rocks.add(b)
        }

        var hasBucket = false
        var bx = w / 2f
        var by = h * 0.7f
        if (bands.isNotEmpty()) {
            var sw = 0f; var sx = 0f; var sy = 0f
            for (b in bands) { sw += b.w; sx += b.cx * b.w; sy += b.cy * b.w }
            bx = sx / sw
            by = sy / sw
            hasBucket = true
        }

        val gems: List<Blob>
        if (hasBucket) {
            // ignore items already inside/around the bucket
            val ex0 = (bx - w * 0.17f).toInt().coerceAtLeast(0)
            val ex1 = (bx + w * 0.17f).toInt().coerceAtMost(w - 1)
            val ey0 = (by - h * 0.10f).toInt().coerceAtLeast(0)
            val ey1 = (by + h * 0.08f).toInt().coerceAtMost(h - 1)
            for (y in ey0..ey1) for (x in ex0..ex1) gem[y * w + x] = false
            gems = label(gem, w, h, 6)
        } else {
            gems = emptyList()
        }
        return Scene(true, hasBucket, bx, by, rocks, gems)
    }
}
