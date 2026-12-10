package com.tifflab.viewer.data

import kotlin.math.exp
import kotlin.math.pow

/**
 * Generates a synthetic 2-page 16-bit scientific Western blot / gel doc dataset so
 * users and testers can immediately exercise 16-bit window/leveling, invert,
 * overexposure clipping detection, multi-page stacks, and 3D signal topology.
 */
object SampleBlotGenerator {

    const val SAMPLE_ID = "sample://western-blot-16bit"

    fun generatePage(pageIndex: Int): DecodedImage {
        val page = pageIndex.coerceIn(0, 1)
        val w = 512
        val h = 384
        val pixels = FloatArray(w * h)

        val ladderX = 72f
        val laneXs = floatArrayOf(155f, 235f, 315f, 395f)

        // Page 0: Target protein blot (includes faint band + flat-topped saturated band)
        // Page 1: Loading control (GAPDH/Actin housekeeping bands, cleaner uniform exposure)
        val bandSpecs = if (page == 0) {
            listOf(
                // Molecular weight ladder
                Band(ladderX, 62f, 18f, 6f, 0.55f),
                Band(ladderX, 112f, 18f, 6f, 0.72f),
                Band(ladderX, 168f, 18f, 6f, 0.65f),
                Band(ladderX, 235f, 18f, 6f, 0.80f),
                Band(ladderX, 305f, 18f, 6f, 0.50f),
                // Lane 1: Low expression (faint band, tests contrast stretch)
                Band(laneXs[0], 172f, 22f, 9f, 0.14f),
                // Lane 2: Medium expression
                Band(laneXs[1], 170f, 23f, 10f, 0.48f),
                // Lane 3: High expression
                Band(laneXs[2], 169f, 24f, 11f, 0.82f),
                // Lane 4: Overexposed / saturated band (clipped flat top at 1.0)
                Band(laneXs[3], 168f, 26f, 13f, 1.38f),
                // Secondary non-specific faint band across lanes
                Band(laneXs[1], 255f, 20f, 8f, 0.10f),
                Band(laneXs[2], 255f, 21f, 8f, 0.16f),
                Band(laneXs[3], 255f, 22f, 9f, 0.25f)
            )
        } else {
            listOf(
                Band(ladderX, 112f, 18f, 6f, 0.65f),
                Band(ladderX, 235f, 18f, 6f, 0.75f),
                Band(ladderX, 305f, 18f, 6f, 0.55f),
                // Uniform housekeeping control across lanes
                Band(laneXs[0], 242f, 23f, 9f, 0.58f),
                Band(laneXs[1], 241f, 23f, 9f, 0.61f),
                Band(laneXs[2], 242f, 23f, 9f, 0.59f),
                Band(laneXs[3], 243f, 23f, 9f, 0.62f)
            )
        }

        val gxTable = Array(bandSpecs.size) { idx ->
            val b = bandSpecs[idx]
            FloatArray(w) { x ->
                val dx = (x.toFloat() - b.cx) / b.sigmaX
                exp(-0.5f * (dx * dx).pow(1.6f))
            }
        }
        val gyTable = Array(bandSpecs.size) { idx ->
            val b = bandSpecs[idx]
            FloatArray(h) { y ->
                val dy = (y.toFloat() - b.cy) / b.sigmaY
                b.amplitude * exp(-0.5f * dy * dy)
            }
        }

        var rawMin = Float.MAX_VALUE
        var rawMax = -Float.MAX_VALUE

        for (y in 0 until h) {
            val yf = y.toFloat()
            val gradY = 0.035f + 0.015f * (yf / h)
            val rowOffset = y * w
            for (x in 0 until w) {
                // Subtle membrane uneven background + deterministic pseudo-noise
                val hash = (((x * 374761393) xor (y * 668265263) xor (page * 1442695041)) and 0xFFFF) / 65535f
                var signal = gradY + (hash - 0.5f) * 0.012f

                for (bIdx in bandSpecs.indices) {
                    signal += gyTable[bIdx][y] * gxTable[bIdx][x]
                }

                val clamped = signal.coerceIn(0f, 1f)
                pixels[rowOffset + x] = clamped
                if (clamped < rawMin) rawMin = clamped
                if (clamped > rawMax) rawMax = clamped
            }
        }

        return DecodedImage(
            id = SAMPLE_ID,
            displayName = "Sample_WesternBlot_16bit.tif",
            uriString = null,
            width = w,
            height = h,
            originalWidth = w,
            originalHeight = h,
            channels = 1,
            bitDepth = 16,
            sampleFormat = 1,
            pageCount = 2,
            currentPage = page,
            dataMin = rawMin * 65535f,
            dataMax = rawMax * 65535f,
            nominalMax = 65535f,
            autoMin = 0.02f,
            autoMax = 0.92f,
            isTiff = true,
            isSample = true,
            pixels = pixels
        )
    }

    private data class Band(
        val cx: Float,
        val cy: Float,
        val sigmaX: Float,
        val sigmaY: Float,
        val amplitude: Float
    )
}
