package com.tifflab.viewer.gl

import com.tifflab.viewer.data.DecodedImage
import com.tifflab.viewer.data.PeakDirection
import com.tifflab.viewer.data.Surface3DState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class SurfaceMeshData(
    val gridCols: Int,
    val gridRows: Int,
    val vertices: FloatArray, // x, y, z, nx, ny, nz, r, g, b (9 floats/vertex)
    val indices: IntArray,
    val detectedDarkBands: Boolean,
    val maxHeight: Float,
    val aspectX: Float,
    val aspectY: Float
) {
    companion object {
        const val FLOATS_PER_VERTEX = 9
    }
}

object SurfaceMeshBuilder {

    private const val MAX_GRID_DIM = 180

    fun build(image: DecodedImage, state: Surface3DState): SurfaceMeshData {
        val rect = if (state.useRoi) {
            state.roiRect.normalized()
        } else {
            com.tifflab.viewer.data.NormalizedRect(0f, 0f, 1f, 1f)
        }

        val x0 = (rect.left * image.width).toInt().coerceIn(0, image.width - 2)
        val y0 = (rect.top * image.height).toInt().coerceIn(0, image.height - 2)
        val x1 = (rect.right * image.width).toInt().coerceIn(x0 + 2, image.width)
        val y1 = (rect.bottom * image.height).toInt().coerceIn(y0 + 2, image.height)

        val cropW = (x1 - x0).coerceAtLeast(2)
        val cropH = (y1 - y0).coerceAtLeast(2)

        val cols: Int
        val rows: Int
        if (cropW >= cropH) {
            cols = min(cropW, MAX_GRID_DIM)
            rows = max(2, (cols * cropH.toFloat() / cropW.toFloat()).toInt())
        } else {
            rows = min(cropH, MAX_GRID_DIM)
            cols = max(2, (rows * cropW.toFloat() / cropH.toFloat()).toInt())
        }

        // Area-averaged downsampling from crop region into [rows x cols]
        val grid = FloatArray(rows * cols)
        val rawPeakClipped = BooleanArray(rows * cols)

        for (r in 0 until rows) {
            val srcYStart = y0 + (r * cropH) / rows
            val srcYEnd = max(srcYStart + 1, y0 + ((r + 1) * cropH) / rows).coerceAtMost(image.height)
            for (c in 0 until cols) {
                val srcXStart = x0 + (c * cropW) / cols
                val srcXEnd = max(srcXStart + 1, x0 + ((c + 1) * cropW) / cols).coerceAtMost(image.width)

                var sum = 0f
                var count = 0
                var maxPixel = 0f
                var minPixel = 1f
                for (sy in srcYStart until srcYEnd) {
                    for (sx in srcXStart until srcXEnd) {
                        val lum = sampleLuminance(image, sx, sy)
                        sum += lum
                        if (lum > maxPixel) maxPixel = lum
                        if (lum < minPixel) minPixel = lum
                        count++
                    }
                }
                val avg = if (count > 0) sum / count else 0f
                grid[r * cols + c] = avg
                rawPeakClipped[r * cols + c] = (maxPixel >= 0.995f) || (minPixel <= 0.005f && avg < 0.05f)
            }
        }

        val smoothed = if (state.smoothing) smooth3x3(grid, rows, cols) else grid

        // Determine peak direction (so dark bands on white blot also point UP when Auto)
        val (minVal, maxVal, medianVal) = computeStats(smoothed)
        val detectedDarkBands = when (state.peakDirection) {
            PeakDirection.AUTO -> medianVal > 0.55f && (medianVal - minVal) > (maxVal - medianVal) * 1.15f
            PeakDirection.DARK_UP -> true
            PeakDirection.BRIGHT_UP -> false
        }

        // Convert to height [0..1]
        val heights = FloatArray(rows * cols)
        val rawClippedForDirection = BooleanArray(rows * cols)
        for (i in smoothed.indices) {
            val v = smoothed[i]
            heights[i] = if (detectedDarkBands) 1f - v else v
            rawClippedForDirection[i] = if (detectedDarkBands) {
                v <= 0.008f
            } else {
                rawPeakClipped[i] && v >= 0.985f
            }
        }

        val baseHeightMin = heights.minOrNull() ?: 0f
        val baseHeightMax = heights.maxOrNull() ?: 1f
        val span = (baseHeightMax - baseHeightMin).coerceAtLeast(1e-4f)

        val aspectX: Float
        val aspectY: Float
        if (cropW >= cropH) {
            aspectX = 1.0f
            aspectY = cropH.toFloat() / cropW.toFloat()
        } else {
            aspectX = cropW.toFloat() / cropH.toFloat()
            aspectY = 1.0f
        }

        val zHeightMultiplier = 0.65f * state.zScale.coerceIn(0.2f, 3.0f)
        val vertices = FloatArray(rows * cols * SurfaceMeshData.FLOATS_PER_VERTEX)

        // Precompute positions & colors
        for (r in 0 until rows) {
            val zPos = ((r.toFloat() / (rows - 1)) * 2f - 1f) * aspectY
            for (c in 0 until cols) {
                val xPos = ((c.toFloat() / (cols - 1)) * 2f - 1f) * aspectX
                val idx = r * cols + c
                val normH = ((heights[idx] - baseHeightMin) / span).coerceIn(0f, 1f)
                val yHeight = normH * zHeightMultiplier

                val rgb = if (state.showClipping && rawClippedForDirection[idx]) {
                    RgbColor(1.0f, 0.14f, 0.14f)
                } else {
                    LutPalette.map(normH, state.lut)
                }

                val vBase = idx * SurfaceMeshData.FLOATS_PER_VERTEX
                vertices[vBase + 0] = xPos
                vertices[vBase + 1] = yHeight
                vertices[vBase + 2] = zPos
                vertices[vBase + 6] = rgb.r
                vertices[vBase + 7] = rgb.g
                vertices[vBase + 8] = rgb.b
            }
        }

        // Compute smooth vertex normals via central differences
        val dx = (2f * aspectX) / (cols - 1)
        val dz = (2f * aspectY) / (rows - 1)
        for (r in 0 until rows) {
            val rPrev = max(0, r - 1)
            val rNext = min(rows - 1, r + 1)
            for (c in 0 until cols) {
                val cPrev = max(0, c - 1)
                val cNext = min(cols - 1, c + 1)

                val hL = vertices[(r * cols + cPrev) * SurfaceMeshData.FLOATS_PER_VERTEX + 1]
                val hR = vertices[(r * cols + cNext) * SurfaceMeshData.FLOATS_PER_VERTEX + 1]
                val hD = vertices[(rPrev * cols + c) * SurfaceMeshData.FLOATS_PER_VERTEX + 1]
                val hU = vertices[(rNext * cols + c) * SurfaceMeshData.FLOATS_PER_VERTEX + 1]

                val dX = (hR - hL) / ((cNext - cPrev).coerceAtLeast(1) * dx)
                val dZ = (hU - hD) / ((rNext - rPrev).coerceAtLeast(1) * dz)

                var nx = -dX
                var ny = 1.0f
                var nz = -dZ
                val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                nx /= len
                ny /= len
                nz /= len

                val vBase = (r * cols + c) * SurfaceMeshData.FLOATS_PER_VERTEX
                vertices[vBase + 3] = nx
                vertices[vBase + 4] = ny
                vertices[vBase + 5] = nz
            }
        }

        val quadCount = (rows - 1) * (cols - 1)
        val indices = IntArray(quadCount * 6)
        var ptr = 0
        for (r in 0 until rows - 1) {
            for (c in 0 until cols - 1) {
                val i00 = r * cols + c
                val i10 = i00 + 1
                val i01 = (r + 1) * cols + c
                val i11 = i01 + 1

                indices[ptr++] = i00
                indices[ptr++] = i01
                indices[ptr++] = i10

                indices[ptr++] = i10
                indices[ptr++] = i01
                indices[ptr++] = i11
            }
        }

        return SurfaceMeshData(
            gridCols = cols,
            gridRows = rows,
            vertices = vertices,
            indices = indices,
            detectedDarkBands = detectedDarkBands,
            maxHeight = zHeightMultiplier,
            aspectX = aspectX,
            aspectY = aspectY
        )
    }

    private fun sampleLuminance(image: DecodedImage, x: Int, y: Int): Float {
        return if (image.channels == 1) {
            image.pixels[y * image.width + x].coerceIn(0f, 1f)
        } else {
            val base = (y * image.width + x) * 4
            val r = image.pixels[base]
            val g = image.pixels[base + 1]
            val b = image.pixels[base + 2]
            (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
        }
    }

    private fun smooth3x3(src: FloatArray, rows: Int, cols: Int): FloatArray {
        val dst = FloatArray(src.size)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                var acc = 0f
                var weightSum = 0f
                for (dr in -1..1) {
                    val rr = (r + dr).coerceIn(0, rows - 1)
                    for (dc in -1..1) {
                        val cc = (c + dc).coerceIn(0, cols - 1)
                        val w = when {
                            dr == 0 && dc == 0 -> 4f
                            dr == 0 || dc == 0 -> 2f
                            else -> 1f
                        }
                        acc += src[rr * cols + cc] * w
                        weightSum += w
                    }
                }
                dst[r * cols + c] = acc / weightSum
            }
        }
        return dst
    }

    private fun computeStats(values: FloatArray): Triple<Float, Float, Float> {
        if (values.isEmpty()) return Triple(0f, 1f, 0.5f)
        val sorted = values.copyOf()
        sorted.sort()
        val minVal = sorted.first()
        val maxVal = sorted.last()
        val median = sorted[sorted.size / 2]
        return Triple(minVal, maxVal, median)
    }
}
