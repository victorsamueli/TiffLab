package com.tifflab.viewer.gl

import com.tifflab.viewer.data.LutMode

data class RgbColor(val r: Float, val g: Float, val b: Float)

object LutPalette {

    private val fireStops = arrayOf(
        RgbColor(0.00f, 0.00f, 0.00f),
        RgbColor(0.18f, 0.02f, 0.36f),
        RgbColor(0.55f, 0.05f, 0.55f),
        RgbColor(0.88f, 0.25f, 0.12f),
        RgbColor(1.00f, 0.68f, 0.05f),
        RgbColor(1.00f, 1.00f, 0.92f)
    )

    private val viridisStops = arrayOf(
        RgbColor(0.267f, 0.004f, 0.329f),
        RgbColor(0.282f, 0.140f, 0.457f),
        RgbColor(0.190f, 0.407f, 0.556f),
        RgbColor(0.128f, 0.567f, 0.551f),
        RgbColor(0.369f, 0.789f, 0.383f),
        RgbColor(0.993f, 0.906f, 0.144f)
    )

    fun map(t: Float, mode: LutMode): RgbColor {
        val x = t.coerceIn(0f, 1f)
        return when (mode) {
            LutMode.GRAYSCALE -> RgbColor(x, x, x)
            LutMode.FIRE -> sampleStops(x, fireStops)
            LutMode.VIRIDIS -> sampleStops(x, viridisStops)
        }
    }

    private fun sampleStops(x: Float, stops: Array<RgbColor>): RgbColor {
        val scaled = x * (stops.size - 1)
        val idx = scaled.toInt().coerceIn(0, stops.size - 2)
        val frac = scaled - idx
        val a = stops[idx]
        val b = stops[idx + 1]
        return RgbColor(
            r = a.r + (b.r - a.r) * frac,
            g = a.g + (b.g - a.g) * frac,
            b = a.b + (b.b - a.b) * frac
        )
    }
}
