package com.tifflab.viewer.ui

import android.opengl.GLSurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tifflab.viewer.data.AdjustmentState
import com.tifflab.viewer.data.DecodedImage
import com.tifflab.viewer.data.NormalizedRect
import com.tifflab.viewer.gl.Signal3DRenderer
import com.tifflab.viewer.gl.SurfaceMeshData
import com.tifflab.viewer.gl.Tiff2DRenderer
import kotlin.math.abs

@Composable
fun Tiff2DViewport(
    image: DecodedImage,
    adjustment: AdjustmentState,
    isEditingRoi: Boolean,
    roiRect: NormalizedRect,
    onRoiChange: (NormalizedRect) -> Unit,
    resetTrigger: Int,
    onRendererReady: (Tiff2DRenderer, GLSurfaceView) -> Unit,
    modifier: Modifier = Modifier
) {
    val renderer = remember { Tiff2DRenderer() }
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    var viewSize by remember { mutableStateOf(IntSize(1, 1)) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(resetTrigger) {
        zoom = 1f
        panX = 0f
        panY = 0f
        renderer.zoom = 1f
        renderer.panX = 0f
        renderer.panY = 0f
        glViewRef?.requestRender()
    }

    LaunchedEffect(image.id, image.currentPage) {
        renderer.setImage(image)
        glViewRef?.requestRender()
    }

    LaunchedEffect(adjustment) {
        renderer.adjustment = adjustment
        glViewRef?.requestRender()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewSize = it }
    ) {
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    preserveEGLContextOnPause = true
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    glViewRef = this
                    onRendererReady(renderer, this)
                }
            },
            update = { view ->
                glViewRef = view
                view.requestRender()
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isEditingRoi) {
                    if (!isEditingRoi) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            zoom = (zoom * gestureZoom).coerceIn(1f, 28f)
                            val w = viewSize.width.coerceAtLeast(1).toFloat()
                            val h = viewSize.height.coerceAtLeast(1).toFloat()
                            val maxPan = (zoom - 1f).coerceAtLeast(0.2f)
                            panX = (panX + (pan.x * 2f / w)).coerceIn(-maxPan, maxPan)
                            panY = (panY - (pan.y * 2f / h)).coerceIn(-maxPan, maxPan)
                            renderer.zoom = zoom
                            renderer.panX = panX
                            renderer.panY = panY
                            glViewRef?.requestRender()
                        }
                    }
                }
                .pointerInput(isEditingRoi) {
                    if (!isEditingRoi) {
                        detectTapGestures(
                            onDoubleTap = {
                                zoom = 1f
                                panX = 0f
                                panY = 0f
                                renderer.zoom = 1f
                                renderer.panX = 0f
                                renderer.panY = 0f
                                glViewRef?.requestRender()
                            }
                        )
                    }
                }
        )

        if (isEditingRoi) {
            RoiCropOverlay(
                imageWidth = image.width,
                imageHeight = image.height,
                zoom = zoom,
                panX = panX,
                panY = panY,
                roiRect = roiRect,
                onRoiChange = onRoiChange,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            glViewRef = null
        }
    }
}

@Composable
private fun RoiCropOverlay(
    imageWidth: Int,
    imageHeight: Int,
    zoom: Float,
    panX: Float,
    panY: Float,
    roiRect: NormalizedRect,
    onRoiChange: (NormalizedRect) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestRoi by rememberUpdatedState(roiRect)
    var dragMode by remember { mutableStateOf(RoiDragMode.NONE) }

    Canvas(
        modifier = modifier.pointerInput(imageWidth, imageHeight, zoom, panX, panY) {
            detectDragGestures(
                onDragStart = { startOffset ->
                    val bounds = computeImageScreenBounds(
                        size.width.toFloat(),
                        size.height.toFloat(),
                        imageWidth,
                        imageHeight,
                        zoom,
                        panX,
                        panY
                    )
                    val cur = latestRoi.normalized()
                    val leftPx = bounds.left + cur.left * bounds.width
                    val topPx = bounds.top + cur.top * bounds.height
                    val rightPx = bounds.left + cur.right * bounds.width
                    val bottomPx = bounds.top + cur.bottom * bounds.height
                    val tol = 36.dp.toPx()

                    dragMode = when {
                        abs(startOffset.x - leftPx) < tol && abs(startOffset.y - topPx) < tol -> RoiDragMode.TOP_LEFT
                        abs(startOffset.x - rightPx) < tol && abs(startOffset.y - topPx) < tol -> RoiDragMode.TOP_RIGHT
                        abs(startOffset.x - leftPx) < tol && abs(startOffset.y - bottomPx) < tol -> RoiDragMode.BOTTOM_LEFT
                        abs(startOffset.x - rightPx) < tol && abs(startOffset.y - bottomPx) < tol -> RoiDragMode.BOTTOM_RIGHT
                        startOffset.x in leftPx..rightPx && startOffset.y in topPx..bottomPx -> RoiDragMode.MOVE
                        else -> RoiDragMode.NONE
                    }
                },
                onDragEnd = { dragMode = RoiDragMode.NONE },
                onDragCancel = { dragMode = RoiDragMode.NONE },
                onDrag = { change, dragAmount ->
                    if (dragMode == RoiDragMode.NONE) return@detectDragGestures
                    change.consume()
                    val bounds = computeImageScreenBounds(
                        size.width.toFloat(),
                        size.height.toFloat(),
                        imageWidth,
                        imageHeight,
                        zoom,
                        panX,
                        panY
                    )
                    val dx = dragAmount.x / bounds.width.coerceAtLeast(1f)
                    val dy = dragAmount.y / bounds.height.coerceAtLeast(1f)
                    val cur = latestRoi.normalized()
                    val updated = when (dragMode) {
                        RoiDragMode.TOP_LEFT -> cur.copy(
                            left = (cur.left + dx).coerceIn(0f, cur.right - 0.06f),
                            top = (cur.top + dy).coerceIn(0f, cur.bottom - 0.06f)
                        )
                        RoiDragMode.TOP_RIGHT -> cur.copy(
                            right = (cur.right + dx).coerceIn(cur.left + 0.06f, 1f),
                            top = (cur.top + dy).coerceIn(0f, cur.bottom - 0.06f)
                        )
                        RoiDragMode.BOTTOM_LEFT -> cur.copy(
                            left = (cur.left + dx).coerceIn(0f, cur.right - 0.06f),
                            bottom = (cur.bottom + dy).coerceIn(cur.top + 0.06f, 1f)
                        )
                        RoiDragMode.BOTTOM_RIGHT -> cur.copy(
                            right = (cur.right + dx).coerceIn(cur.left + 0.06f, 1f),
                            bottom = (cur.bottom + dy).coerceIn(cur.top + 0.06f, 1f)
                        )
                        RoiDragMode.MOVE -> {
                            val w = cur.right - cur.left
                            val h = cur.bottom - cur.top
                            val nl = (cur.left + dx).coerceIn(0f, 1f - w)
                            val nt = (cur.top + dy).coerceIn(0f, 1f - h)
                            NormalizedRect(nl, nt, nl + w, nt + h)
                        }
                        RoiDragMode.NONE -> cur
                    }
                    onRoiChange(updated)
                }
            )
        }
    ) {
        val bounds = computeImageScreenBounds(
            size.width,
            size.height,
            imageWidth,
            imageHeight,
            zoom,
            panX,
            panY
        )
        val cur = roiRect.normalized()
        val l = bounds.left + cur.left * bounds.width
        val t = bounds.top + cur.top * bounds.height
        val r = bounds.left + cur.right * bounds.width
        val b = bounds.top + cur.bottom * bounds.height

        // Dim outside ROI
        drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, 0f), Size(size.width, t.coerceAtLeast(0f)))
        drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, b), Size(size.width, (size.height - b).coerceAtLeast(0f)))
        drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, t), Size(l.coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))
        drawRect(Color.Black.copy(alpha = 0.45f), Offset(r, t), Size((size.width - r).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)))

        val accent = Color(0xFF38BDF8)
        drawRect(
            color = accent,
            topLeft = Offset(l, t),
            size = Size(r - l, b - t),
            style = Stroke(width = 2.5.dp.toPx())
        )

        val handleRadius = 8.dp.toPx()
        listOf(
            Offset(l, t),
            Offset(r, t),
            Offset(l, b),
            Offset(r, b)
        ).forEach { corner ->
            drawCircle(Color.White, radius = handleRadius, center = corner)
            drawCircle(accent, radius = handleRadius * 0.65f, center = corner)
        }
    }
}

private enum class RoiDragMode {
    NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE
}

private data class ScreenBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

private fun computeImageScreenBounds(
    viewW: Float,
    viewH: Float,
    imgW: Int,
    imgH: Int,
    zoom: Float,
    panX: Float,
    panY: Float
): ScreenBounds {
    val viewAspect = viewW / viewH.coerceAtLeast(1f)
    val imgAspect = imgW.toFloat() / imgH.coerceAtLeast(1).toFloat()
    val scaleX: Float
    val scaleY: Float
    if (imgAspect > viewAspect) {
        scaleX = 1f
        scaleY = viewAspect / imgAspect
    } else {
        scaleX = imgAspect / viewAspect
        scaleY = 1f
    }

    val halfW = viewW * 0.5f * scaleX * zoom
    val halfH = viewH * 0.5f * scaleY * zoom
    val cx = viewW * 0.5f + panX * viewW * 0.5f
    val cy = viewH * 0.5f - panY * viewH * 0.5f

    return ScreenBounds(
        left = cx - halfW,
        top = cy - halfH,
        width = halfW * 2f,
        height = halfH * 2f
    )
}

@Composable
fun Signal3DViewport(
    meshData: SurfaceMeshData?,
    resetCameraTrigger: Int,
    onRendererReady: (Signal3DRenderer, GLSurfaceView) -> Unit,
    modifier: Modifier = Modifier
) {
    val renderer = remember { Signal3DRenderer() }
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

    LaunchedEffect(resetCameraTrigger) {
        renderer.resetCamera()
        glViewRef?.requestRender()
    }

    LaunchedEffect(meshData) {
        if (meshData != null) {
            renderer.setMesh(meshData)
            glViewRef?.requestRender()
        }
    }

    AndroidView(
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                preserveEGLContextOnPause = true
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                glViewRef = this
                onRendererReady(renderer, this)
            }
        },
        update = { view ->
            glViewRef = view
            view.requestRender()
        },
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    if (abs(gestureZoom - 1f) > 0.01f) {
                        renderer.distance = (renderer.distance / gestureZoom).coerceIn(1.1f, 6.5f)
                    } else {
                        renderer.yawDeg = (renderer.yawDeg - pan.x * 0.35f) % 360f
                        renderer.pitchDeg = (renderer.pitchDeg + pan.y * 0.25f).coerceIn(8f, 86f)
                    }
                    glViewRef?.requestRender()
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        renderer.resetCamera()
                        glViewRef?.requestRender()
                    }
                )
            }
    )

    DisposableEffect(Unit) {
        onDispose {
            glViewRef = null
        }
    }
}
