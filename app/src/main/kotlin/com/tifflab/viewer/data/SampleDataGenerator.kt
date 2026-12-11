package com.tifflab.viewer.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Generates deterministic 16-bit synthetic scientific datasets for instant testing:
 * 1. WESTERN_BLOT_SINGLE: 1-page 16-bit grayscale Western blot with MW ladder,
 *    faint-to-strong target bands, and a saturated flat-topped band.
 * 2. MICROSCOPY_MULTIPAGE: 4-page 16-bit fluorescence microscopy stack
 *    (Page 1: DAPI Nuclei, Page 2: GFP Filaments, Page 3: RFP Puncta, Page 4: Merged RGB).
 */
object SampleDataGenerator {

    const val BLOT_SAMPLE_ID = "sample://western-blot-16bit-single"
    const val MICROSCOPY_SAMPLE_ID = "sample://microscopy-16bit-stack"

    private const val W = 512
    private const val H = 384

    fun generate(preset: SamplePreset, pageIndex: Int = 0): DecodedImage {
        return when (preset) {
            SamplePreset.WESTERN_BLOT_SINGLE -> generateSinglePageBlot()
            SamplePreset.MICROSCOPY_MULTIPAGE -> generateMicroscopyPage(pageIndex)
        }
    }

    private fun generateSinglePageBlot(): DecodedImage {
        val pixels = FloatArray(W * H)
        val ladderX = 72f
        val laneXs = floatArrayOf(155f, 235f, 315f, 395f)

        val bandSpecs = listOf(
            // Molecular weight ladder
            Band(ladderX, 58f, 18f, 6f, 0.56f),
            Band(ladderX, 110f, 18f, 6f, 0.72f),
            Band(ladderX, 168f, 18f, 6f, 0.66f),
            Band(ladderX, 236f, 18f, 6f, 0.80f),
            Band(ladderX, 308f, 18f, 6f, 0.50f),
            // Lane 1: Faint expression (tests contrast stretch / Auto-Level)
            Band(laneXs[0], 172f, 22f, 9f, 0.14f),
            // Lane 2: Medium expression
            Band(laneXs[1], 170f, 23f, 10f, 0.48f),
            // Lane 3: High expression
            Band(laneXs[2], 169f, 24f, 11f, 0.82f),
            // Lane 4: Overexposed / saturated band (clipped flat top at 1.0)
            Band(laneXs[3], 168f, 26f, 13f, 1.38f),
            // Secondary non-specific lower band across lanes
            Band(laneXs[1], 256f, 20f, 8f, 0.10f),
            Band(laneXs[2], 256f, 21f, 8f, 0.17f),
            Band(laneXs[3], 256f, 22f, 9f, 0.26f)
        )

        val gxTable = Array(bandSpecs.size) { idx ->
            val b = bandSpecs[idx]
            FloatArray(W) { x ->
                val dx = (x.toFloat() - b.cx) / b.sigmaX
                exp(-0.5f * (dx * dx).pow(1.6f))
            }
        }
        val gyTable = Array(bandSpecs.size) { idx ->
            val b = bandSpecs[idx]
            FloatArray(H) { y ->
                val dy = (y.toFloat() - b.cy) / b.sigmaY
                b.amplitude * exp(-0.5f * dy * dy)
            }
        }

        var rawMin = Float.MAX_VALUE
        var rawMax = -Float.MAX_VALUE

        for (y in 0 until H) {
            val gradY = 0.035f + 0.015f * (y.toFloat() / H)
            val rowOffset = y * W
            for (x in 0 until W) {
                val hash = (((x * 374761393) xor (y * 668265263)) and 0xFFFF) / 65535f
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
            id = BLOT_SAMPLE_ID,
            displayName = "Sample_WesternBlot_16bit.tif",
            uriString = null,
            width = W,
            height = H,
            originalWidth = W,
            originalHeight = H,
            channels = 1,
            bitDepth = 16,
            sampleFormat = 1,
            pageCount = 1,
            currentPage = 0,
            dataMin = rawMin * 65535f,
            dataMax = rawMax * 65535f,
            nominalMax = 65535f,
            autoMin = 0.02f,
            autoMax = 0.92f,
            isTiff = true,
            isSample = true,
            pixels = pixels,
            samplePreset = SamplePreset.WESTERN_BLOT_SINGLE,
            pageLabel = "Chemiluminescence Blot"
        )
    }

    private fun generateMicroscopyPage(pageIndex: Int): DecodedImage {
        val page = pageIndex.coerceIn(0, 3)

        val cells = listOf(
            CellSpec(88f, 76f, 22f, 15f, 0.35f, 0.72f),
            CellSpec(182f, 68f, 20f, 14f, -0.45f, 0.58f),
            CellSpec(296f, 84f, 24f, 16f, 0.20f, 0.78f),
            CellSpec(412f, 74f, 21f, 15f, -0.25f, 0.65f),
            CellSpec(126f, 168f, 25f, 17f, -0.30f, 0.80f),
            CellSpec(248f, 178f, 27f, 18f, 0.40f, 1.32f), // Bright overexposed mitotic nucleus
            CellSpec(368f, 164f, 22f, 16f, 0.55f, 0.62f),
            CellSpec(448f, 192f, 19f, 14f, -0.50f, 0.54f),
            CellSpec(76f, 274f, 23f, 16f, 0.15f, 0.68f),
            CellSpec(196f, 294f, 22f, 15f, -0.20f, 0.74f),
            CellSpec(316f, 276f, 24f, 17f, 0.42f, 0.84f),
            CellSpec(420f, 306f, 21f, 15f, -0.35f, 0.46f)
        )

        return when (page) {
            0 -> buildSingleChannelMicroscopy(
                page = 0,
                label = "DAPI Nuclei",
                buf = renderDapiNuclei(cells),
                autoMin = 0.02f,
                autoMax = 0.90f
            )
            1 -> buildSingleChannelMicroscopy(
                page = 1,
                label = "GFP Filaments",
                buf = renderGfpFilaments(cells),
                autoMin = 0.02f,
                autoMax = 0.72f
            )
            2 -> buildSingleChannelMicroscopy(
                page = 2,
                label = "RFP Puncta",
                buf = renderRfpPuncta(cells),
                autoMin = 0.01f,
                autoMax = 0.85f
            )
            else -> buildMergedRgbMicroscopy(cells)
        }
    }

    private fun buildSingleChannelMicroscopy(
        page: Int,
        label: String,
        buf: FloatArray,
        autoMin: Float,
        autoMax: Float
    ): DecodedImage {
        var rawMin = Float.MAX_VALUE
        var rawMax = -Float.MAX_VALUE
        for (v in buf) {
            if (v < rawMin) rawMin = v
            if (v > rawMax) rawMax = v
        }
        return DecodedImage(
            id = MICROSCOPY_SAMPLE_ID,
            displayName = "Sample_Microscopy_4page_16bit.tif",
            uriString = null,
            width = W,
            height = H,
            originalWidth = W,
            originalHeight = H,
            channels = 1,
            bitDepth = 16,
            sampleFormat = 1,
            pageCount = 4,
            currentPage = page,
            dataMin = rawMin * 65535f,
            dataMax = rawMax * 65535f,
            nominalMax = 65535f,
            autoMin = autoMin,
            autoMax = autoMax,
            isTiff = true,
            isSample = true,
            pixels = buf,
            samplePreset = SamplePreset.MICROSCOPY_MULTIPAGE,
            pageLabel = label
        )
    }

    private fun buildMergedRgbMicroscopy(cells: List<CellSpec>): DecodedImage {
        val dapi = renderDapiNuclei(cells)
        val gfp = renderGfpFilaments(cells)
        val rfp = renderRfpPuncta(cells)
        val rgba = FloatArray(W * H * 4)

        var rawMin = Float.MAX_VALUE
        var rawMax = -Float.MAX_VALUE

        for (i in 0 until W * H) {
            val d = dapi[i]
            val g = gfp[i]
            val r = rfp[i]

            // Map channels to cyan-blue DAPI, emerald GFP, and warm orange-red RFP
            val outR = (0.12f * d + 0.14f * g + 1.00f * r).coerceIn(0f, 1f)
            val outG = (0.48f * d + 0.95f * g + 0.28f * r).coerceIn(0f, 1f)
            val outB = (1.00f * d + 0.36f * g + 0.12f * r).coerceIn(0f, 1f)

            val base = i * 4
            rgba[base] = outR
            rgba[base + 1] = outG
            rgba[base + 2] = outB
            rgba[base + 3] = 1.0f

            val mx = maxOf(outR, outG, outB)
            val mn = minOf(outR, outG, outB)
            if (mn < rawMin) rawMin = mn
            if (mx > rawMax) rawMax = mx
        }

        return DecodedImage(
            id = MICROSCOPY_SAMPLE_ID,
            displayName = "Sample_Microscopy_4page_16bit.tif",
            uriString = null,
            width = W,
            height = H,
            originalWidth = W,
            originalHeight = H,
            channels = 4,
            bitDepth = 16,
            sampleFormat = 1,
            pageCount = 4,
            currentPage = 3,
            dataMin = rawMin * 65535f,
            dataMax = rawMax * 65535f,
            nominalMax = 65535f,
            autoMin = 0.02f,
            autoMax = 0.95f,
            isTiff = true,
            isSample = true,
            pixels = rgba,
            samplePreset = SamplePreset.MICROSCOPY_MULTIPAGE,
            pageLabel = "Merged RGB"
        )
    }

    private fun renderDapiNuclei(cells: List<CellSpec>): FloatArray {
        val out = FloatArray(W * H)
        for (y in 0 until H) {
            val row = y * W
            for (x in 0 until W) {
                val n = (((x * 374761393) xor (y * 668265263)) and 0xFFFF) / 65535f
                out[row + x] = 0.025f + (n - 0.5f) * 0.012f
            }
        }

        for ((idx, cell) in cells.withIndex()) {
            val cosA = cos(cell.angle)
            val sinA = sin(cell.angle)
            val pad = max(cell.rx, cell.ry) * 2.2f
            val xStart = max(0, (cell.cx - pad).toInt())
            val xEnd = min(W - 1, (cell.cx + pad).toInt())
            val yStart = max(0, (cell.cy - pad).toInt())
            val yEnd = min(H - 1, (cell.cy + pad).toInt())

            for (y in yStart..yEnd) {
                val dy = y - cell.cy
                val row = y * W
                for (x in xStart..xEnd) {
                    val dx = x - cell.cx
                    val u = (dx * cosA + dy * sinA) / cell.rx
                    val v = (-dx * sinA + dy * cosA) / cell.ry
                    val r2 = u * u + v * v
                    if (r2 < 3.5f) {
                        val body = exp(-0.75f * r2.pow(1.4f))
                        val texture = 0.88f + 0.14f * sin(u * 3.1f + idx) * cos(v * 2.8f - idx)
                        out[row + x] = (out[row + x] + cell.intensity * body * texture).coerceIn(0f, 1f)
                    }
                }
            }
        }
        return out
    }

    private fun renderGfpFilaments(cells: List<CellSpec>): FloatArray {
        val out = FloatArray(W * H)
        for (y in 0 until H) {
            val row = y * W
            for (x in 0 until W) {
                val n = (((x * 1597334677) xor (y * 3812015801.toInt())) and 0xFFFF) / 65535f
                out[row + x] = 0.020f + (n - 0.5f) * 0.010f
            }
        }

        // Radiating curved cytoskeleton filaments around each nucleus
        for ((cellIdx, cell) in cells.withIndex()) {
            val strandCount = 7
            for (s in 0 until strandCount) {
                val baseAngle = cell.angle + s * (2f * PI.toFloat() / strandCount) + (cellIdx % 3) * 0.25f
                val length = 36f + ((cellIdx + s) % 4) * 11f
                val amp = 0.22f + (s % 2) * 0.14f
                val intensity = 0.26f + ((cellIdx * 3 + s) % 5) * 0.09f

                // Sample curved strand into short segments
                val steps = 18
                var prevX = cell.cx + cos(baseAngle) * (cell.rx * 0.7f)
                var prevY = cell.cy + sin(baseAngle) * (cell.ry * 0.7f)
                for (st in 1..steps) {
                    val t = st.toFloat() / steps
                    val theta = baseAngle + sin(t * PI.toFloat()) * amp
                    val rad = (cell.rx * 0.7f) + t * length
                    val curX = cell.cx + cos(theta) * rad
                    val curY = cell.cy + sin(theta) * rad
                    val fade = intensity * (1f - 0.45f * t)
                    drawSoftSegment(out, prevX, prevY, curX, curY, sigma = 1.9f, intensity = fade)
                    prevX = curX
                    prevY = curY
                }
            }
        }
        return out
    }

    private fun renderRfpPuncta(cells: List<CellSpec>): FloatArray {
        val out = FloatArray(W * H)
        for (y in 0 until H) {
            val row = y * W
            for (x in 0 until W) {
                val n = (((x * 2654435761.toInt()) xor (y * 2246822519.toInt())) and 0xFFFF) / 65535f
                out[row + x] = 0.018f + (n - 0.5f) * 0.008f
            }
        }

        for ((cellIdx, cell) in cells.withIndex()) {
            val punctaCount = 4 + (cellIdx % 3)
            for (p in 0 until punctaCount) {
                val theta = cell.angle + p * (2f * PI.toFloat() / punctaCount) + cellIdx * 0.7f
                val dist = 16f + ((cellIdx * 7 + p * 11) % 24).toFloat()
                val px = cell.cx + cos(theta) * dist
                val py = cell.cy + sin(theta) * dist
                val sigma = 2.4f + (p % 2) * 0.8f
                val amp = if (cellIdx == 5 && p == 0) 1.15f else 0.45f + ((cellIdx + p) % 4) * 0.14f

                val pad = (sigma * 3.2f).toInt()
                val x0 = max(0, (px - pad).toInt())
                val x1 = min(W - 1, (px + pad).toInt())
                val y0 = max(0, (py - pad).toInt())
                val y1 = min(H - 1, (py + pad).toInt())
                val invTwoSig2 = 1f / (2f * sigma * sigma)

                for (y in y0..y1) {
                    val dy = y - py
                    val row = y * W
                    for (x in x0..x1) {
                        val dx = x - px
                        val g = amp * exp(-(dx * dx + dy * dy) * invTwoSig2)
                        out[row + x] = (out[row + x] + g).coerceIn(0f, 1f)
                    }
                }
            }
        }
        return out
    }

    private fun drawSoftSegment(
        buf: FloatArray,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        sigma: Float,
        intensity: Float
    ) {
        val pad = sigma * 2.5f
        val minX = max(0, (min(x0, x1) - pad).toInt())
        val maxX = min(W - 1, (max(x0, x1) + pad).toInt())
        val minY = max(0, (min(y0, y1) - pad).toInt())
        val maxY = min(H - 1, (max(y0, y1) + pad).toInt())

        val vx = x1 - x0
        val vy = y1 - y0
        val len2 = (vx * vx + vy * vy).coerceAtLeast(1e-4f)
        val invTwoSig2 = 1f / (2f * sigma * sigma)

        for (y in minY..maxY) {
            val row = y * W
            val py = y - y0
            for (x in minX..maxX) {
                val px = x - x0
                val t = ((px * vx + py * vy) / len2).coerceIn(0f, 1f)
                val dx = px - t * vx
                val dy = py - t * vy
                val valAdd = intensity * exp(-(dx * dx + dy * dy) * invTwoSig2)
                buf[row + x] = max(buf[row + x], valAdd).coerceIn(0f, 1f)
            }
        }
    }

    private data class Band(
        val cx: Float,
        val cy: Float,
        val sigmaX: Float,
        val sigmaY: Float,
        val amplitude: Float
    )

    private data class CellSpec(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        val angle: Float,
        val intensity: Float
    )
}
