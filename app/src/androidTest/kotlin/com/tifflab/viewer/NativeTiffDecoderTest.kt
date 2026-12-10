package com.tifflab.viewer

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tifflab.viewer.nativebridge.NativeTiffDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class NativeTiffDecoderTest {

    @Test
    fun decode16BitMultiPageGrayscaleTiff_preservesBitDepthAndValues() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, "test_16bit_stack.tif")
        val bytes = buildTwoPage16BitGrayscaleTiff(width = 16, height = 12)
        file.writeBytes(bytes)

        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use {
            val page0 = NativeTiffDecoder.nativeDecodeTiffPage(it.fd, 0)
            assertNull("Unexpected decode error: ${page0.error}", page0.error)
            assertEquals(16, page0.width)
            assertEquals(12, page0.height)
            assertEquals(1, page0.channels)
            assertEquals(16, page0.bitDepth)
            assertEquals(2, page0.pageCount)
            assertEquals(0, page0.currentPage)
            assertEquals(65535f, page0.nominalMax, 0.1f)
            val p0Pixels = page0.pixels!!
            assertEquals(16 * 12, p0Pixels.size)
            assertTrue("Expected max pixel near 1.0", p0Pixels.max() > 0.99f)

            val page1 = NativeTiffDecoder.nativeDecodeTiffPage(it.fd, 1)
            assertNull(page1.error)
            assertEquals(2, page1.pageCount)
            assertEquals(1, page1.currentPage)
            val p1Pixels = page1.pixels!!
            assertEquals(16 * 12, p1Pixels.size)
            assertTrue("Expected page 1 mid-range signal", p1Pixels.max() in 0.45f..0.55f)
        }
        file.delete()
    }

    private fun buildTwoPage16BitGrayscaleTiff(width: Int, height: Int): ByteArray {
        val pixelCount = width * height
        val stripBytes = pixelCount * 2

        // Little-endian classic TIFF ("II", 42) with 2 IFDs
        val page0Offset = 8
        val page1Offset = page0Offset + stripBytes

        val ifd0Offset = page1Offset + stripBytes
        val ifdEntryCount = 9
        val ifdSize = 2 + ifdEntryCount * 12 + 4
        val ifd1Offset = ifd0Offset + ifdSize

        val totalSize = ifd1Offset + ifdSize
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // Header
        buf.put('I'.code.toByte())
        buf.put('I'.code.toByte())
        buf.putShort(42)
        buf.putInt(ifd0Offset)

        // Page 0 pixel data: ramp up to 65535
        for (i in 0 until pixelCount) {
            val v = if (i == pixelCount - 1) 65535 else (i * 250).coerceAtMost(65535)
            buf.putShort(v.toShort())
        }

        // Page 1 pixel data: constant ~32768
        for (i in 0 until pixelCount) {
            buf.putShort(32768.toShort())
        }

        fun writeIfd(stripOffset: Int, nextIfdOffset: Int) {
            buf.putShort(ifdEntryCount.toShort())
            fun tag(id: Int, type: Int, count: Int, value: Int) {
                buf.putShort(id.toShort())
                buf.putShort(type.toShort())
                buf.putInt(count)
                buf.putInt(value)
            }
            tag(256, 4, 1, width)         // ImageWidth
            tag(257, 4, 1, height)        // ImageLength
            tag(258, 3, 1, 16)            // BitsPerSample
            tag(259, 3, 1, 1)             // Compression = None
            tag(262, 3, 1, 1)             // Photometric = MinIsBlack
            tag(273, 4, 1, stripOffset)   // StripOffsets
            tag(277, 3, 1, 1)             // SamplesPerPixel
            tag(278, 4, 1, height)        // RowsPerStrip
            tag(279, 4, 1, stripBytes)    // StripByteCounts
            buf.putInt(nextIfdOffset)
        }

        writeIfd(page0Offset, ifd1Offset)
        writeIfd(page1Offset, 0)

        return ByteArrayOutputStream().apply { write(buf.array()) }.toByteArray()
    }
}
