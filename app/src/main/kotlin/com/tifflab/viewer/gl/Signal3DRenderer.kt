package com.tifflab.viewer.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class Signal3DRenderer : GLSurfaceView.Renderer {

    @Volatile
    private var pendingMesh: SurfaceMeshData? = null
    @Volatile
    private var uploadedMeshRef: SurfaceMeshData? = null

    @Volatile
    var yawDeg: Float = -35f
    @Volatile
    var pitchDeg: Float = 36f
    @Volatile
    var distance: Float = 2.75f
    @Volatile
    var targetX: Float = 0f
    @Volatile
    var targetY: Float = 0.15f

    private var viewportW = 1
    private var viewportH = 1

    private var surfaceProgram = 0
    private var gridProgram = 0

    private var meshVao = 0
    private var meshVbo = 0
    private var meshEbo = 0
    private var indexCount = 0

    private var gridVao = 0
    private var gridVbo = 0
    private var gridVertexCount = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private val pendingSnapshot = AtomicReference<((Bitmap) -> Unit)?>(null)

    fun setMesh(mesh: SurfaceMeshData) {
        pendingMesh = mesh
    }

    fun resetCamera() {
        yawDeg = -35f
        pitchDeg = 36f
        distance = 2.75f
        targetX = 0f
        targetY = 0.15f
    }

    fun requestSnapshot(callback: (Bitmap) -> Unit) {
        pendingSnapshot.set(callback)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.05f, 0.06f, 0.08f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        surfaceProgram = GlUtils.createProgram(SURFACE_VERT, SURFACE_FRAG)
        gridProgram = GlUtils.createProgram(GRID_VERT, GRID_FRAG)

        val vaos = IntArray(2)
        val vbos = IntArray(2)
        val ebos = IntArray(1)
        GLES30.glGenVertexArrays(2, vaos, 0)
        GLES30.glGenBuffers(2, vbos, 0)
        GLES30.glGenBuffers(1, ebos, 0)

        meshVao = vaos[0]
        gridVao = vaos[1]
        meshVbo = vbos[0]
        gridVbo = vbos[1]
        meshEbo = ebos[0]

        uploadedMeshRef = null
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 42f, aspect, 0.1f, 30f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val mesh = pendingMesh
        if (mesh != null && mesh !== uploadedMeshRef) {
            uploadMesh(mesh)
            uploadGrid(mesh.aspectX, mesh.aspectY)
            uploadedMeshRef = mesh
        }

        if (indexCount <= 0) return

        val yawRad = Math.toRadians(yawDeg.toDouble())
        val pitchRad = Math.toRadians(pitchDeg.coerceIn(8f, 86f).toDouble())
        val dist = distance.coerceIn(1.1f, 6.5f)

        val camX = targetX + (dist * kotlin.math.cos(pitchRad) * kotlin.math.sin(yawRad)).toFloat()
        val camY = targetY + (dist * kotlin.math.sin(pitchRad)).toFloat()
        val camZ = (dist * kotlin.math.cos(pitchRad) * kotlin.math.cos(yawRad)).toFloat()

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            targetX, targetY, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Draw subtle floor grid
        if (gridVertexCount > 0) {
            GLES30.glUseProgram(gridProgram)
            GLES30.glUniformMatrix4fv(
                GLES30.glGetUniformLocation(gridProgram, "uMvp"),
                1, false, mvpMatrix, 0
            )
            GLES30.glBindVertexArray(gridVao)
            GLES30.glDrawArrays(GLES30.GL_LINES, 0, gridVertexCount)
            GLES30.glBindVertexArray(0)
        }

        // Draw 3D blot surface mesh
        GLES30.glUseProgram(surfaceProgram)
        GLES30.glUniformMatrix4fv(
            GLES30.glGetUniformLocation(surfaceProgram, "uMvp"),
            1, false, mvpMatrix, 0
        )
        GLES30.glUniform3f(
            GLES30.glGetUniformLocation(surfaceProgram, "uCameraPos"),
            camX, camY, camZ
        )
        GLES30.glBindVertexArray(meshVao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)

        val snap = pendingSnapshot.getAndSet(null)
        if (snap != null) {
            val bmp = GlUtils.captureFramebufferBitmap(viewportW, viewportH)
            snap(bmp)
        }
    }

    private fun uploadMesh(mesh: SurfaceMeshData) {
        val vBuf = ByteBuffer.allocateDirect(mesh.vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(mesh.vertices); position(0) }

        val iBuf = ByteBuffer.allocateDirect(mesh.indices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .apply { put(mesh.indices); position(0) }

        val stride = SurfaceMeshData.FLOATS_PER_VERTEX * 4
        GLES30.glBindVertexArray(meshVao)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, meshVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, meshEbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        // pos
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        // normal
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
        // color
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 24)

        GLES30.glBindVertexArray(0)
        indexCount = mesh.indices.size
    }

    private fun uploadGrid(aspectX: Float, aspectY: Float) {
        val lines = ArrayList<Float>()
        val steps = 8
        for (i in 0..steps) {
            val t = -1f + 2f * i / steps
            // Lines along Z
            lines.add(t * aspectX); lines.add(-0.005f); lines.add(-aspectY)
            lines.add(t * aspectX); lines.add(-0.005f); lines.add(aspectY)
            // Lines along X
            lines.add(-aspectX); lines.add(-0.005f); lines.add(t * aspectY)
            lines.add(aspectX); lines.add(-0.005f); lines.add(t * aspectY)
        }
        val arr = lines.toFloatArray()
        gridVertexCount = arr.size / 3
        val buf = ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(arr); position(0) }

        GLES30.glBindVertexArray(gridVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gridVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, arr.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glBindVertexArray(0)
    }

    companion object {
        private const val SURFACE_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;

uniform mat4 uMvp;

out vec3 vWorldPos;
out vec3 vNormal;
out vec3 vColor;

void main() {
    gl_Position = uMvp * vec4(aPos, 1.0);
    vWorldPos = aPos;
    vNormal = aNormal;
    vColor = aColor;
}
"""

        private const val SURFACE_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec3 vColor;

uniform vec3 uCameraPos;
out vec4 fragColor;

void main() {
    vec3 n = normalize(vNormal);
    if (!gl_FrontFacing) {
        n = -n;
    }
    vec3 lightDir = normalize(vec3(0.45, 0.85, 0.40));
    vec3 viewDir = normalize(uCameraPos - vWorldPos);
    vec3 halfDir = normalize(lightDir + viewDir);

    float diff = max(dot(n, lightDir), 0.0);
    float spec = pow(max(dot(n, halfDir), 0.0), 28.0) * 0.16;
    vec3 lit = vColor * (0.48 + 0.56 * diff) + vec3(spec);
    fragColor = vec4(clamp(lit, 0.0, 1.0), 1.0);
}
"""

        private const val GRID_VERT = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uMvp;
void main() {
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

        private const val GRID_FRAG = """#version 300 es
precision mediump float;
out vec4 fragColor;
void main() {
    fragColor = vec4(0.22, 0.27, 0.33, 1.0);
}
"""
    }
}
