package com.tifflab.viewer.ui

import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tifflab.viewer.data.AdjustmentState
import com.tifflab.viewer.data.ControlTab
import com.tifflab.viewer.data.DecodedImage
import com.tifflab.viewer.data.NormalizedRect
import com.tifflab.viewer.data.Surface3DState
import com.tifflab.viewer.data.ViewerMode
import com.tifflab.viewer.gl.Signal3DRenderer
import com.tifflab.viewer.gl.Tiff2DRenderer
import java.util.Locale

@Composable
fun ViewerScreen(
    uiState: ViewerUiState,
    image: DecodedImage,
    onBack: () -> Unit,
    onSetViewerMode: (ViewerMode) -> Unit,
    onSelectTab: (ControlTab) -> Unit,
    onToggleExpanded: () -> Unit,
    onUpdateAdjustment: ((AdjustmentState) -> AdjustmentState) -> Unit,
    onAutoLevel: () -> Unit,
    onResetAdjustments: () -> Unit,
    onUpdateSurface3D: ((Surface3DState) -> Surface3DState) -> Unit,
    onStartRoiEdit: () -> Unit,
    onConfirmRoi: () -> Unit,
    onRoiChange: (NormalizedRect) -> Unit,
    onSelectPage: (Int) -> Unit,
    onTogglePlayStack: () -> Unit,
    onSavePng: (Bitmap) -> Unit,
    onSharePng: (Bitmap) -> Unit,
    modifier: Modifier = Modifier
) {
    var renderer2D by remember { mutableStateOf<Tiff2DRenderer?>(null) }
    var glView2D by remember { mutableStateOf<GLSurfaceView?>(null) }
    var renderer3D by remember { mutableStateOf<Signal3DRenderer?>(null) }
    var glView3D by remember { mutableStateOf<GLSurfaceView?>(null) }

    var reset2DTrigger by remember { mutableIntStateOf(0) }
    var reset3DCamTrigger by remember { mutableIntStateOf(0) }
    var showExportMenu by remember { mutableStateOf(false) }

    fun captureCurrentView(onBitmapReady: (Bitmap) -> Unit) {
        if (uiState.viewerMode == ViewerMode.VIEW_2D) {
            val r = renderer2D
            val v = glView2D
            if (r != null && v != null) {
                r.requestSnapshot(onBitmapReady)
                v.requestRender()
            }
        } else {
            val r = renderer3D
            val v = glView3D
            if (r != null && v != null) {
                r.requestSnapshot(onBitmapReady)
                v.requestRender()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Minimal Top Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = image.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val pageText = if (image.pageCount > 1) " • P${image.currentPage + 1}/${image.pageCount}" else ""
                    Text(
                        text = "${image.originalWidth}×${image.originalHeight} • ${image.bitDepth}-bit$pageText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Spacer(Modifier.width(6.dp))

                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(
                        selected = uiState.viewerMode == ViewerMode.VIEW_2D,
                        onClick = { onSetViewerMode(ViewerMode.VIEW_2D) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        label = { Text("2D", style = MaterialTheme.typography.labelMedium) }
                    )
                    SegmentedButton(
                        selected = uiState.viewerMode == ViewerMode.VIEW_3D,
                        onClick = { onSetViewerMode(ViewerMode.VIEW_3D) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        label = { Text("3D", style = MaterialTheme.typography.labelMedium) }
                    )
                }

                Box {
                    IconButton(onClick = { showExportMenu = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Export & Options")
                    }
                    DropdownMenu(
                        expanded = showExportMenu,
                        onDismissRequest = { showExportMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Save PNG to Gallery") },
                            leadingIcon = { Icon(Icons.Outlined.Download, null) },
                            onClick = {
                                showExportMenu = false
                                captureCurrentView(onSavePng)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share PNG Snapshot") },
                            leadingIcon = { Icon(Icons.Outlined.IosShare, null) },
                            onClick = {
                                showExportMenu = false
                                captureCurrentView(onSharePng)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reset Zoom / View") },
                            onClick = {
                                showExportMenu = false
                                if (uiState.viewerMode == ViewerMode.VIEW_2D) {
                                    reset2DTrigger++
                                } else {
                                    reset3DCamTrigger++
                                }
                            }
                        )
                    }
                }
            }
        }

        // Main OpenGL Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (uiState.viewerMode == ViewerMode.VIEW_2D) {
                Tiff2DViewport(
                    image = image,
                    adjustment = uiState.adjustment,
                    isEditingRoi = uiState.surface3D.isEditingRoiOn2D,
                    roiRect = uiState.surface3D.roiRect,
                    onRoiChange = onRoiChange,
                    resetTrigger = reset2DTrigger,
                    onRendererReady = { r, v ->
                        renderer2D = r
                        glView2D = v
                    }
                )
            } else {
                Signal3DViewport(
                    meshData = uiState.meshData,
                    resetCameraTrigger = reset3DCamTrigger,
                    onRendererReady = { r, v ->
                        renderer3D = r
                        glView3D = v
                    }
                )
            }

            // Floating status / scientific HUD pill
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.viewerMode == ViewerMode.VIEW_2D && uiState.adjustment.showClipping) {
                    val pct = image.clippedFraction * 100f
                    val isAnyClipped = pct > 0.01f
                    HudPill(
                        text = if (isAnyClipped) {
                            String.format(Locale.US, "Saturated: %.2f%%", pct)
                        } else {
                            "No clipped pixels"
                        },
                        containerColor = if (isAnyClipped) Color(0xCC7F1D1D) else Color(0xB31E293B),
                        textColor = if (isAnyClipped) Color(0xFFFECACA) else Color(0xFFE2E8F0)
                    )
                }

                if (uiState.viewerMode == ViewerMode.VIEW_3D) {
                    val mesh = uiState.meshData
                    val peakLabel = if (mesh?.detectedDarkBands == true) "Dark ↑" else "Bright ↑"
                    val scopeLabel = if (uiState.surface3D.useRoi) "ROI" else "Full"
                    HudPill(
                        text = "3D $scopeLabel • Peaks: $peakLabel • Drag to orbit",
                        containerColor = Color(0xB3131922),
                        textColor = Color(0xFFE2E8F0)
                    )
                }
            }

            if (uiState.isLoading || uiState.isBuildingMesh) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp)
                )
            }
        }

        // Bottom Collapsible Scientific Control Sheet
        ViewerBottomControlSheet(
            image = image,
            activeTab = uiState.activeTab,
            isExpanded = uiState.isControlsExpanded,
            adjustment = uiState.adjustment,
            surface3D = uiState.surface3D,
            isPlayingStack = uiState.isPlayingStack,
            onSelectTab = onSelectTab,
            onToggleExpanded = onToggleExpanded,
            onUpdateAdjustment = onUpdateAdjustment,
            onAutoLevel = onAutoLevel,
            onResetAdjustments = onResetAdjustments,
            onUpdateSurface3D = onUpdateSurface3D,
            onStartRoiEdit = onStartRoiEdit,
            onConfirmRoi = onConfirmRoi,
            onReset3DCamera = { reset3DCamTrigger++ },
            onSelectPage = onSelectPage,
            onTogglePlayStack = onTogglePlayStack
        )
    }
}

@Composable
private fun HudPill(
    text: String,
    containerColor: Color,
    textColor: Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
