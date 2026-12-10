package com.tifflab.viewer

import com.tifflab.viewer.data.DecodedImage
import com.tifflab.viewer.data.LutMode
import com.tifflab.viewer.data.NormalizedRect
import com.tifflab.viewer.data.PeakDirection
import com.tifflab.viewer.data.SampleBlotGenerator
import com.tifflab.viewer.data.Surface3DState
import com.tifflab.viewer.gl.LutPalette
import com.tifflab.viewer.gl.SurfaceMeshBuilder
import com.tifflab.viewer.gl.SurfaceMeshData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceMeshBuilderTest {

    @Test
    fun lutPalette_endpointsAndMidpointsAreBounded() {
        for (mode in LutMode.entries) {
            val low = LutPalette.map(0f, mode)
            val mid = LutPalette.map(0.5f, mode)
            val high = LutPalette.map(1f, mode)
            listOf(low, mid, high).forEach { c ->
                assertTrue(c.r in 0f..1f)
                assertTrue(c.g in 0f..1f)
                assertTrue(c.b in 0f..1f)
            }
        }
        val gray = LutPalette.map(0.25f, LutMode.GRAYSCALE)
        assertEquals(0.25f, gray.r, 1e-4f)
        assertEquals(0.25f, gray.g, 1e-4f)
        assertEquals(0.25f, gray.b, 1e-4f)
    }

    @Test
    fun sampleBlot_autoDetectsBrightBandsAndClippedPixels() {
        val sample = SampleBlotGenerator.generatePage(0)
        assertEquals(512, sample.width)
        assertEquals(384, sample.height)
        assertEquals(16, sample.bitDepth)
        assertEquals(2, sample.pageCount)
        assertTrue("Sample blot should have clipped saturated pixels", sample.clippedFraction > 0.001f)

        val mesh = SurfaceMeshBuilder.build(sample, Surface3DState())
        assertFalse(mesh.detectedDarkBands)
        assertTrue(mesh.vertices.isNotEmpty())
        assertTrue(mesh.indices.isNotEmpty())
        assertEquals(0, mesh.indices.size % 3)
        assertEquals(0, mesh.vertices.size % SurfaceMeshData.FLOATS_PER_VERTEX)
    }

    @Test
    fun darkBandsOnWhiteBackground_autoFlipsPeaksUpward() {
        val w = 64
        val h = 64
        val pixels = FloatArray(w * h) { 0.92f }
        // Paint a dark protein band in center
        for (y in 24..36) {
            for (x in 16..48) {
                pixels[y * w + x] = 0.08f
            }
        }
        val img = DecodedImage(
            id = "test-dark-blot",
            displayName = "dark_blot.tif",
            uriString = null,
            width = w,
            height = h,
            originalWidth = w,
            originalHeight = h,
            channels = 1,
            bitDepth = 16,
            sampleFormat = 1,
            pageCount = 1,
            currentPage = 0,
            dataMin = 5000f,
            dataMax = 60000f,
            nominalMax = 65535f,
            autoMin = 0.08f,
            autoMax = 0.92f,
            isTiff = true,
            isSample = false,
            pixels = pixels
        )

        val mesh = SurfaceMeshBuilder.build(img, Surface3DState(peakDirection = PeakDirection.AUTO))
        assertTrue("Expected dark bands on bright membrane to flip upward", mesh.detectedDarkBands)

        // Center vertex height should be higher than corner background vertex height
        val centerRow = mesh.gridRows / 2
        val centerCol = mesh.gridCols / 2
        val centerY = mesh.vertices[(centerRow * mesh.gridCols + centerCol) * SurfaceMeshData.FLOATS_PER_VERTEX + 1]
        val cornerY = mesh.vertices[1]
        assertTrue("Band center ($centerY) must rise above background ($cornerY)", centerY > cornerY + 0.2f)
    }

    @Test
    fun roiCrop_buildsMeshOnlyFromSubRegion() {
        val sample = SampleBlotGenerator.generatePage(0)
        val roiState = Surface3DState(
            useRoi = true,
            roiRect = NormalizedRect(0.60f, 0.25f, 0.90f, 0.65f)
        )
        val mesh = SurfaceMeshBuilder.build(sample, roiState)
        assertTrue(mesh.gridCols <= 180)
        assertTrue(mesh.gridRows <= 180)
        assertTrue(mesh.indices.isNotEmpty())
    }
}
