package com.tifflab.viewer.nativebridge

data class TiffMetadataResult(
    val width: Int,
    val height: Int,
    val channels: Int,
    val bitDepth: Int,
    val sampleFormat: Int,
    val pageCount: Int,
    val isMinIsWhite: Boolean,
    val error: String?
)

class NativeDecodedImage(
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
    val isMinIsWhite: Boolean,
    val pixels: FloatArray?,
    val error: String?
)

object NativeTiffDecoder {
    init {
        System.loadLibrary("tifflab_native")
    }

    external fun nativeInspectTiff(fd: Int, pageIndex: Int): TiffMetadataResult
    external fun nativeDecodeTiffPage(fd: Int, pageIndex: Int): NativeDecodedImage
}
