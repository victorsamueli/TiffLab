package com.tifflab.viewer.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.tifflab.viewer.nativebridge.NativeTiffDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.util.Locale

class ImageRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("tifflab_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun loadRecentFiles(): List<RecentFileEntry> {
        val raw = prefs.getString(KEY_RECENT_FILES, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<RecentFileEntry>>(raw)
                .sortedByDescending { it.lastOpenedEpochMs }
        }.getOrDefault(emptyList())
    }

    fun removeRecentFile(uriString: String): List<RecentFileEntry> {
        val updated = loadRecentFiles().filterNot { it.uriString == uriString }
        saveRecentFiles(updated)
        return updated
    }

    fun clearRecentFiles() {
        prefs.edit().remove(KEY_RECENT_FILES).apply()
    }

    private fun saveRecentFiles(entries: List<RecentFileEntry>) {
        prefs.edit().putString(KEY_RECENT_FILES, json.encodeToString(entries)).apply()
    }

    private fun recordRecentFile(image: DecodedImage) {
        val uri = image.uriString ?: return
        val existing = loadRecentFiles().filterNot { it.uriString == uri }
        val newEntry = RecentFileEntry(
            uriString = uri,
            displayName = image.displayName,
            width = image.originalWidth,
            height = image.originalHeight,
            bitDepth = image.bitDepth,
            pageCount = image.pageCount,
            lastOpenedEpochMs = System.currentTimeMillis()
        )
        saveRecentFiles((listOf(newEntry) + existing).take(MAX_RECENT_FILES))
    }

    suspend fun loadSampleImage(preset: SamplePreset, pageIndex: Int = 0): DecodedImage =
        withContext(Dispatchers.Default) {
            SampleDataGenerator.generate(preset, pageIndex)
        }

    suspend fun loadUri(uri: Uri, pageIndex: Int = 0): Result<DecodedImage> = withContext(Dispatchers.IO) {
        runCatching {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Transient URI (e.g. Share/View from Drive/WhatsApp); still readable in-session
            }

            val displayName = queryDisplayName(uri)
            val isTiff = detectIsTiff(uri, displayName)

            val decoded = if (isTiff) {
                decodeTiffFromUri(uri, displayName, pageIndex)
            } else {
                decodeStandardImageFromUri(uri, displayName)
            }

            recordRecentFile(decoded)
            decoded
        }
    }

    private fun decodeTiffFromUri(uri: Uri, displayName: String, pageIndex: Int): DecodedImage {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open file descriptor for $displayName")

        pfd.use {
            val result = NativeTiffDecoder.nativeDecodeTiffPage(it.fd, pageIndex)
            if (result.error != null) {
                throw IllegalStateException(result.error)
            }
            val pixels = result.pixels
                ?: throw IllegalStateException("TIFF decoder returned empty pixel buffer")

            return DecodedImage(
                id = uri.toString(),
                displayName = displayName,
                uriString = uri.toString(),
                width = result.width,
                height = result.height,
                originalWidth = result.originalWidth,
                originalHeight = result.originalHeight,
                channels = result.channels,
                bitDepth = result.bitDepth,
                sampleFormat = result.sampleFormat,
                pageCount = result.pageCount,
                currentPage = result.currentPage,
                dataMin = result.dataMin,
                dataMax = result.dataMax,
                nominalMax = result.nominalMax,
                autoMin = result.autoMin,
                autoMax = result.autoMax,
                isTiff = true,
                isSample = false,
                pixels = pixels
            )
        }
    }

    private fun decodeStandardImageFromUri(uri: Uri, displayName: String): DecodedImage {
        val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxDim = 4096
                if (w > maxDim || h > maxDim) {
                    val scale = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: throw IllegalStateException("Unable to read image stream.")
        }

        val argbBitmap = if (bitmap.config != Bitmap.Config.ARGB_8888) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false).also { bitmap.recycle() }
        } else {
            bitmap
        }

        val w = argbBitmap.width
        val h = argbBitmap.height
        val intPixels = IntArray(w * h)
        argbBitmap.getPixels(intPixels, 0, w, 0, 0, w, h)
        argbBitmap.recycle()

        var isGrayscale = true
        for (px in intPixels) {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            if (r != g || g != b) {
                isGrayscale = false
                break
            }
        }

        var rawMin = 255f
        var rawMax = 0f
        val floatPixels = if (isGrayscale) {
            FloatArray(w * h).also { out ->
                for (i in intPixels.indices) {
                    val v = (intPixels[i] and 0xFF).toFloat()
                    if (v < rawMin) rawMin = v
                    if (v > rawMax) rawMax = v
                    out[i] = v / 255f
                }
            }
        } else {
            FloatArray(w * h * 4).also { out ->
                for (i in intPixels.indices) {
                    val px = intPixels[i]
                    val r = ((px shr 16) and 0xFF).toFloat()
                    val g = ((px shr 8) and 0xFF).toFloat()
                    val b = (px and 0xFF).toFloat()
                    val a = ((px ushr 24) and 0xFF).toFloat()
                    rawMin = minOf(rawMin, r, g, b)
                    rawMax = maxOf(rawMax, r, g, b)
                    val base = i * 4
                    out[base] = r / 255f
                    out[base + 1] = g / 255f
                    out[base + 2] = b / 255f
                    out[base + 3] = a / 255f
                }
            }
        }

        val minNorm = (rawMin / 255f).coerceIn(0f, 1f)
        val maxNorm = (rawMax / 255f).coerceIn(minNorm + 1e-4f, 1f)

        return DecodedImage(
            id = uri.toString(),
            displayName = displayName,
            uriString = uri.toString(),
            width = w,
            height = h,
            originalWidth = w,
            originalHeight = h,
            channels = if (isGrayscale) 1 else 4,
            bitDepth = 8,
            sampleFormat = 1,
            pageCount = 1,
            currentPage = 0,
            dataMin = rawMin,
            dataMax = rawMax,
            nominalMax = 255f,
            autoMin = minNorm,
            autoMax = maxNorm,
            isTiff = false,
            isSample = false,
            pixels = floatPixels
        )
    }

    private fun queryDisplayName(uri: Uri): String {
        if (uri.scheme == "file") {
            return uri.lastPathSegment ?: "image.tif"
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment ?: "image"
    }

    private fun detectIsTiff(uri: Uri, displayName: String): Boolean {
        val mime = context.contentResolver.getType(uri)?.lowercase(Locale.US)
        if (mime == "image/tiff" || mime == "image/x-tiff") return true

        val lowerName = displayName.lowercase(Locale.US)
        if (lowerName.endsWith(".tif") || lowerName.endsWith(".tiff")) return true

        // Sniff TIFF magic bytes ("II*\0", "MM\0*", or BigTIFF "II+\0" / "MM\0+")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input: InputStream ->
                val header = ByteArray(4)
                val read = input.read(header)
                if (read == 4) {
                    val isLittle = header[0] == 'I'.code.toByte() && header[1] == 'I'.code.toByte() &&
                        (header[2] == 42.toByte() || header[2] == 43.toByte()) && header[3] == 0.toByte()
                    val isBig = header[0] == 'M'.code.toByte() && header[1] == 'M'.code.toByte() &&
                        header[2] == 0.toByte() && (header[3] == 42.toByte() || header[3] == 43.toByte())
                    isLittle || isBig
                } else {
                    false
                }
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val KEY_RECENT_FILES = "recent_files_v1"
        private const val MAX_RECENT_FILES = 15
    }
}
