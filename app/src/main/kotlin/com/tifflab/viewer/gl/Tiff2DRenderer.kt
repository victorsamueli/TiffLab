package com.tifflab.viewer.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.tifflab.viewer.data.AdjustmentState
import com.tifflab.viewer.data.DecodedImage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class Tiff2DRenderer : GLSurfaceView.Renderer {

    @Volatile
    private var pendingImage: DecodedImage? = null
    @Volatile
    private var uploadedImageId: String? = null
    @Volatile
    private var uploadedPage: Int = -1

    @Volatile
    var adjustment: AdjustmentState = AdjustmentState()

    @Volatile
    var zoom: Float = 1.0f
    @Volatile
    var panX: Float = 0.0f
    @Volatile
    var panY: Float = 0.0f

    private var viewportW = 1
    private var viewportH = 1
    private var imgW = 1
    private var imgH = 1
    private var imgChannels = 1

    private var programId = 0
    private var textureId = 0
    private var vaoId = 0
    private var vboId = 0

    private val pendingSnapshot = AtomicReference<((Bitmap) -> Unit)?>(null)

    fun setImage(image: DecodedImage) {
        pendingImage = image
    }

    fun requestSnapshot(callback: (Bitmap) -> Unit) {
        pendingSnapshot.set(callback)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.05f, 0.06f, 0.07f, 1.0f)
        programId = GlUtils.createProgram(VERTEX_SHADER, FRAGMENT_SHADER)

        val quadVertices = floatArrayOf(
            // x, y, u, v
            -1f, -1f, 0f, 1f,
             1f, -1f, 1f, 1f,
            -1f,  1f, 0f, 0f,
             1f,  1f, 1f, 0f
        )
        val vb: FloatBuffer = ByteBuffer.allocateDirect(quadVertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(quadVertices); position(0) }

        val vaos = IntArray(1)
        val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        vaoId = vaos[0]
        vboId = vbos[0]

        GLES30.glBindVertexArray(vaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVertices.size * 4, vb, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)

        val texs = IntArray(1)
        GLES30.glGenTextures(1, texs, 0)
        textureId = texs[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        // Force re-upload if GL context was recreated
        uploadedImageId = null
        uploadedPage = -1
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val image = pendingImage
        if (image != null && (image.id != uploadedImageId || image.currentPage != uploadedPage)) {
            uploadImageTexture(image)
        }

        if (imgW <= 0 || imgH <= 0 || uploadedImageId == null) {
            return
        }

        val viewAspect = viewportW.toFloat() / viewportH.toFloat()
        val imgAspect = imgW.toFloat() / imgH.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (imgAspect > viewAspect) {
            scaleX = 1.0f
            scaleY = viewAspect / imgAspect
        } else {
            scaleX = imgAspect / viewAspect
            scaleY = 1.0f
        }

        val adj = adjustment
        GLES30.glUseProgram(programId)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(programId, "uScale"), scaleX * zoom, scaleY * zoom)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(programId, "uPan"), panX, panY)
        GLES30.glUniform2i(GLES30.glGetUniformLocation(programId, "uTexSize"), imgW, imgH)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uChannels"), imgChannels)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uWinMin"), adj.windowMin)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uWinMax"), adj.windowMax)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uBrightness"), adj.brightness)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uContrast"), adj.contrast)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uGamma"), adj.gamma)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uSaturation"), adj.saturation)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uInvert"), if (adj.invert) 1 else 0)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uShowClipping"), if (adj.showClipping) 1 else 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(programId, "uClipThresh"), adj.clippingThreshold)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uLutMode"), adj.lut.id)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(programId, "uTex"), 0)

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)

        val snap = pendingSnapshot.getAndSet(null)
        if (snap != null) {
            val bmp = GlUtils.captureFramebufferBitmap(viewportW, viewportH)
            snap(bmp)
        }
    }

    private fun uploadImageTexture(image: DecodedImage) {
        imgW = image.width
        imgH = image.height
        imgChannels = image.channels

        val buffer = image.toDirectFloatBuffer()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)

        if (image.channels == 1) {
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_R32F,
                image.width,
                image.height,
                0,
                GLES30.GL_RED,
                GLES30.GL_FLOAT,
                buffer
            )
        } else {
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                GLES30.GL_RGBA32F,
                image.width,
                image.height,
                0,
                GLES30.GL_RGBA,
                GLES30.GL_FLOAT,
                buffer
            )
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        uploadedImageId = image.id
        uploadedPage = image.currentPage
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aTex;
uniform vec2 uScale;
uniform vec2 uPan;
out vec2 vTex;
void main() {
    gl_Position = vec4(aPos * uScale + uPan, 0.0, 1.0);
    vTex = aTex;
}
"""

        private const val FRAGMENT_SHADER = """#version 300 es
precision highp float;
precision highp int;

in vec2 vTex;
out vec4 fragColor;

uniform sampler2D uTex;
uniform ivec2 uTexSize;
uniform int uChannels;
uniform float uWinMin;
uniform float uWinMax;
uniform float uBrightness;
uniform float uContrast;
uniform float uGamma;
uniform float uSaturation;
uniform int uInvert;
uniform int uShowClipping;
uniform float uClipThresh;
uniform int uLutMode;

vec4 sampleBilinearExact(vec2 uv) {
    vec2 fCoord = uv * vec2(uTexSize) - 0.5;
    ivec2 p0 = ivec2(floor(fCoord));
    vec2 f = fCoord - vec2(p0);
    ivec2 maxIdx = uTexSize - ivec2(1);

    ivec2 c00 = clamp(p0, ivec2(0), maxIdx);
    ivec2 c10 = clamp(p0 + ivec2(1, 0), ivec2(0), maxIdx);
    ivec2 c01 = clamp(p0 + ivec2(0, 1), ivec2(0), maxIdx);
    ivec2 c11 = clamp(p0 + ivec2(1, 1), ivec2(0), maxIdx);

    vec4 v00 = texelFetch(uTex, c00, 0);
    vec4 v10 = texelFetch(uTex, c10, 0);
    vec4 v01 = texelFetch(uTex, c01, 0);
    vec4 v11 = texelFetch(uTex, c11, 0);

    return mix(mix(v00, v10, f.x), mix(v01, v11, f.x), f.y);
}

vec3 applyLut(float x, int mode) {
    float t = clamp(x, 0.0, 1.0);
    if (mode == 1) {
        // Fire / Thermal LUT
        vec3 c0 = vec3(0.00, 0.00, 0.00);
        vec3 c1 = vec3(0.18, 0.02, 0.36);
        vec3 c2 = vec3(0.55, 0.05, 0.55);
        vec3 c3 = vec3(0.88, 0.25, 0.12);
        vec3 c4 = vec3(1.00, 0.68, 0.05);
        vec3 c5 = vec3(1.00, 1.00, 0.92);
        float s = t * 5.0;
        if (s < 1.0) return mix(c0, c1, s);
        if (s < 2.0) return mix(c1, c2, s - 1.0);
        if (s < 3.0) return mix(c2, c3, s - 2.0);
        if (s < 4.0) return mix(c3, c4, s - 3.0);
        return mix(c4, c5, s - 4.0);
    } else if (mode == 2) {
        // Viridis LUT
        vec3 c0 = vec3(0.267, 0.004, 0.329);
        vec3 c1 = vec3(0.282, 0.140, 0.457);
        vec3 c2 = vec3(0.190, 0.407, 0.556);
        vec3 c3 = vec3(0.128, 0.567, 0.551);
        vec3 c4 = vec3(0.369, 0.789, 0.383);
        vec3 c5 = vec3(0.993, 0.906, 0.144);
        float s = t * 5.0;
        if (s < 1.0) return mix(c0, c1, s);
        if (s < 2.0) return mix(c1, c2, s - 1.0);
        if (s < 3.0) return mix(c2, c3, s - 2.0);
        if (s < 4.0) return mix(c3, c4, s - 3.0);
        return mix(c4, c5, s - 4.0);
    }
    return vec3(t);
}

float toneMap(float rawVal) {
    float span = max(uWinMax - uWinMin, 0.0001);
    float w = clamp((rawVal - uWinMin) / span, 0.0, 1.0);
    w = pow(w, uGamma);
    w = (w - 0.5) * uContrast + 0.5 + uBrightness;
    w = clamp(w, 0.0, 1.0);
    if (uInvert == 1) {
        w = 1.0 - w;
    }
    return w;
}

void main() {
    vec4 raw = sampleBilinearExact(vTex);
    bool isClipped = false;

    if (uChannels == 1) {
        float val = raw.r;
        isClipped = (val >= uClipThresh);
        float mapped = toneMap(val);
        vec3 col = applyLut(mapped, uLutMode);

        // Allow Color Saturation slider to modulate LUT chroma cleanly
        float lum = dot(col, vec3(0.2126, 0.7152, 0.0722));
        col = clamp(mix(vec3(lum), col, uSaturation), 0.0, 1.0);

        if (uShowClipping == 1 && isClipped) {
            col = vec3(1.0, 0.14, 0.14);
        }
        fragColor = vec4(col, 1.0);
    } else {
        float maxCh = max(raw.r, max(raw.g, raw.b));
        isClipped = (maxCh >= uClipThresh);

        vec3 rgb = vec3(toneMap(raw.r), toneMap(raw.g), toneMap(raw.b));
        float lum = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        rgb = clamp(mix(vec3(lum), rgb, uSaturation), 0.0, 1.0);

        if (uLutMode != 0) {
            rgb = applyLut(lum, uLutMode);
        }
        if (uShowClipping == 1 && isClipped) {
            rgb = vec3(1.0, 0.14, 0.14);
        }
        fragColor = vec4(rgb, raw.a);
    }
}
"""
    }
}
