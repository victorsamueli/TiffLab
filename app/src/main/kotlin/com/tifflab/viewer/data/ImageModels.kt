package com.tifflab.viewer.data

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

enum class LutMode(val id: Int, val label: String) {
    GRAYSCALE(0, "Gray"),
    FIRE(1, "Fire"),
    VIRIDIS(2, "Viridis")
}

enum class PeakDirection(val label: String) {
    AUTO("Auto"),
    BRIGHT_UP("Bright ↑"),
    DARK_UP("Dark ↑")
}

enum class ViewerMode {
    VIEW_2D,
    VIEW_3D
}

enum class ControlTab(val label: String) {
    ADJUST("Adjust"),
    SURFACE_3D("3D Signal"),
    STACK("Stack")
}

enum class SamplePreset {
    WESTERN_BLOT_SINGLE,
    MICROSCOPY_MULTIPAGE
}

data class NormalizedRect(
    val left: Float = 0.15f,
    val top: Float = 0.20f,
    val right: Float = 0.85f,
    val bottom: Float = 0.80f
) {
    fun normalized(): NormalizedRect {
        val l = left.coerceIn(0f, 0.95f)
        val t = top.coerceIn(0f, 0.95f)
        val r = right.coerceIn(l + 0.05f, 1f)
        val b = bottom.coerceIn(t + 0.05f, 1f)
        return NormalizedRect(l, t, r, b)
    }
}

data class AdjustmentState(
    val windowMin: Float = 0.0f,
    val windowMax: Float = 1.0f,
    val brightness: Float = 0.0f,
    val contrast: Float = 1.0f,
    val gamma: Float = 1.0f,
    val saturation: Float = 1.0f,
    val invert: Boolean = false,
    val showClipping: Boolean = false,
    val clippingThreshold: Float = 0.995f,
    val lut: LutMode = LutMode.GRAYSCALE
)

data class Surface3DState(
    val useRoi: Boolean = false,
    val roiRect: NormalizedRect = NormalizedRect(),
    val isEditingRoiOn2D: Boolean = false,
    val zScale: Float = 1.0f,
    val smoothing: Boolean = true,
    val peakDirection: PeakDirection = PeakDirection.AUTO,
    val lut: LutMode = LutMode.FIRE,
    val showClipping: Boolean = true
)

class DecodedImage(
    val id: String,
    val displayName: String,
    val uriString: String?,
    val width: Int,
    val height: Int,
    val originalWidth: Int,
    val originalHeight: Int,
    val channels: Int,
    val bitDepth: Int,
    val sampleFormat: Int,
    val pageCount: Int,
    val currentPage: Int,
    val dataMin: Float,
    val dataMax: Float,
    val nominalMax: Float,
    val autoMin: Float,
    val autoMax: Float,
    val isTiff: Boolean,
    val isSample: Boolean,
    val pixels: FloatArray,
    val samplePreset: SamplePreset? = null,
    val pageLabel: String? = null
) {
    val clippedFraction: Float by lazy {
        if (pixels.isEmpty()) return@lazy 0f
        var clipped = 0
        var total = 0
        if (channels == 1) {
            for (v in pixels) {
                if (v >= 0.995f) clipped++
                total++
            }
        } else {
            var i = 0
            while (i + 3 < pixels.size) {
                val maxCh = maxOf(pixels[i], pixels[i + 1], pixels[i + 2])
                if (maxCh >= 0.995f) clipped++
                total++
                i += 4
            }
        }
        if (total == 0) 0f else clipped.toFloat() / total.toFloat()
    }

    fun toDirectFloatBuffer(): FloatBuffer {
        val bb = ByteBuffer.allocateDirect(pixels.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(pixels)
        fb.position(0)
        return fb
    }
}

@Serializable
data class RecentFileEntry(
    val uriString: String,
    val displayName: String,
    val width: Int,
    val height: Int,
    val bitDepth: Int,
    val pageCount: Int,
    val lastOpenedEpochMs: Long
)
