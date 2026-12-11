package com.example.wellhelper

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max

data class SteeringDecision(
    val targetNormX: Float,
    val mode: String,
    val bucketNormX: Float,
    val rockCount: Int,
    val treasureCount: Int
)

object VisionEngine {

    /**
     * Tuned to Wishing Well gameplay footage:
     * - Bucket glows warm amber/orange in lower-mid shaft (~0.45..0.80 height, above bottom ad banner)
     * - Rocks emit vivid red warning particles/glow around gray rock bodies
     * - Gems & treasures include green emeralds, red rubies, gold crowns/nuggets/rings/bags, and magenta/cyan items
     */
    fun analyzeFrame(bitmap: Bitmap): SteeringDecision {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            return SteeringDecision(0.5f, "IDLE", 0.5f, 0, 0)
        }

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val hudCutY = (height * 0.13f).toInt()
        val bucketMinY = (height * 0.45f).toInt()
        val bucketMaxY = (height * 0.80f).toInt()
        val playBottomY = (height * 0.84f).toInt() // Keep clear of bottom banner ads
        val dangerCutY = (height * 0.72f).toInt()

        var bucketSumX = 0.0
        var bucketWeightSum = 0.0

        val rockXPositions = ArrayList<Float>()
        val treasureCandidates = ArrayList<Triple<Float, Float, Float>>() // (normX, normY, valueWeight)

        val hsv = FloatArray(3)
        val step = 2

        for (y in hudCutY until playBottomY step step) {
            val rowOffset = y * width
            val normY = y.toFloat() / height.toFloat()

            for (x in 0 until width step step) {
                val color = pixels[rowOffset + x]
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)

                if (max(r, max(g, b)) < 85) continue

                Color.RGBToHSV(r, g, b, hsv)
                val hue = hsv[0]        // 0..360
                val sat = hsv[1]        // 0..1
                val bright = hsv[2]     // 0..1

                val normX = x.toFloat() / width.toFloat()

                // 1. Bucket glow / body in mid-to-lower well shaft
                if (y in bucketMinY..bucketMaxY &&
                    hue in 16f..36f && sat > 0.42f && bright > 0.55f
                ) {
                    val weight = (sat * bright).toDouble()
                    bucketSumX += normX * weight
                    bucketWeightSum += weight
                }

                // 2. Red rock glow / ember particles (avoiding bottom banner ad area)
                if (y < dangerCutY &&
                    ((hue <= 12f || hue >= 348f) && sat > 0.55f && bright > 0.45f)
                ) {
                    rockXPositions.add(normX)
                }

                // 3. Gems & treasures: green gems, gold crowns/rings/bags/nuggets, bright red/magenta gems
                val isGreenGem = hue in 75f..170f && sat > 0.40f && bright > 0.42f
                val isMagentaGem = hue in 275f..338f && sat > 0.45f && bright > 0.45f
                val isGoldTreasure = y < bucketMinY && hue in 38f..62f && sat > 0.55f && bright > 0.65f
                val isRedGem = y < bucketMinY && (hue <= 10f || hue >= 350f) && sat > 0.65f && bright > 0.65f

                if (isGreenGem || isMagentaGem || isGoldTreasure || isRedGem) {
                    val weight = when {
                        isGoldTreasure -> 1.3f
                        isGreenGem || isRedGem -> 1.2f
                        else -> 1.0f
                    }
                    treasureCandidates.add(Triple(normX, normY, weight))
                }
            }
        }

        val bucketNormX = if (bucketWeightSum > 1.0) {
            (bucketSumX / bucketWeightSum).toFloat().coerceIn(0.1f, 0.9f)
        } else {
            0.5f
        }

        val safeMargin = 0.12f

        // Priority 1: Dodge red-glowing rocks threatening current lane
        val threateningRocks = rockXPositions.filter { rx -> abs(rx - bucketNormX) < safeMargin }
        if (threateningRocks.isNotEmpty()) {
            val laneCandidates = listOf(0.15f, 0.32f, 0.50f, 0.68f, 0.85f)
            val bestSafeLane = laneCandidates.maxByOrNull { candidate ->
                if (rockXPositions.isEmpty()) 1.0f
                else rockXPositions.minOf { rx -> abs(candidate - rx) }
            } ?: 0.5f

            return SteeringDecision(
                targetNormX = bestSafeLane,
                mode = "DODGE",
                bucketNormX = bucketNormX,
                rockCount = rockXPositions.size,
                treasureCount = treasureCandidates.size
            )
        }

        // Priority 2: Steer toward highest-priority treasure in a rock-free lane
        val safeTreasures = treasureCandidates.filter { (tx, _, _) ->
            rockXPositions.none { rx -> abs(tx - rx) < safeMargin }
        }

        if (safeTreasures.isNotEmpty()) {
            val chosen = safeTreasures.maxByOrNull { (_, ty, weight) ->
                (ty * 1.4f) * weight
            }!!
            return SteeringDecision(
                targetNormX = chosen.first,
                mode = "LOOT",
                bucketNormX = bucketNormX,
                rockCount = rockXPositions.size,
                treasureCount = treasureCandidates.size
            )
        }

        return SteeringDecision(
            targetNormX = bucketNormX,
            mode = "HOLD",
            bucketNormX = bucketNormX,
            rockCount = rockXPositions.size,
            treasureCount = treasureCandidates.size
        )
    }
}
