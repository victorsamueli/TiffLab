package com.tifflab.viewer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tifflab.viewer.data.AdjustmentState
import com.tifflab.viewer.data.ControlTab
import com.tifflab.viewer.data.DecodedImage
import com.tifflab.viewer.data.LutMode
import com.tifflab.viewer.data.PeakDirection
import com.tifflab.viewer.data.Surface3DState
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ViewerBottomControlSheet(
    image: DecodedImage,
    activeTab: ControlTab,
    isExpanded: Boolean,
    adjustment: AdjustmentState,
    surface3D: Surface3DState,
    isPlayingStack: Boolean,
    onSelectTab: (ControlTab) -> Unit,
    onToggleExpanded: () -> Unit,
    onUpdateAdjustment: ((AdjustmentState) -> AdjustmentState) -> Unit,
    onAutoLevel: () -> Unit,
    onResetAdjustments: () -> Unit,
    onUpdateSurface3D: ((Surface3DState) -> Surface3DState) -> Unit,
    onStartRoiEdit: () -> Unit,
    onConfirmRoi: () -> Unit,
    onReset3DCamera: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onTogglePlayStack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // Tab Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TabChip(
                        selected = activeTab == ControlTab.ADJUST,
                        label = ControlTab.ADJUST.label,
                        icon = Icons.Outlined.Tune,
                        onClick = { onSelectTab(ControlTab.ADJUST) }
                    )
                    TabChip(
                        selected = activeTab == ControlTab.SURFACE_3D,
                        label = ControlTab.SURFACE_3D.label,
                        icon = Icons.Outlined.ViewInAr,
                        onClick = { onSelectTab(ControlTab.SURFACE_3D) }
                    )
                    if (image.pageCount > 1) {
                        TabChip(
                            selected = activeTab == ControlTab.STACK,
                            label = "Stack (${image.currentPage + 1}/${image.pageCount})",
                            icon = Icons.Outlined.Layers,
                            onClick = { onSelectTab(ControlTab.STACK) }
                        )
                    }
                }

                IconButton(onClick = onToggleExpanded, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                        contentDescription = if (isExpanded) "Collapse controls" else "Expand controls"
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    Spacer(Modifier.height(8.dp))

                    when (activeTab) {
                        ControlTab.ADJUST -> AdjustControlsPanel(
                            image = image,
                            adjustment = adjustment,
                            onUpdate = onUpdateAdjustment,
                            onAutoLevel = onAutoLevel,
                            onReset = onResetAdjustments
                        )
                        ControlTab.SURFACE_3D -> Surface3DControlsPanel(
                            surface3D = surface3D,
                            onUpdate = onUpdateSurface3D,
                            onStartRoiEdit = onStartRoiEdit,
                            onConfirmRoi = onConfirmRoi,
                            onResetCamera = onReset3DCamera
                        )
                        ControlTab.STACK -> StackControlsPanel(
                            image = image,
                            isPlaying = isPlayingStack,
                            onSelectPage = onSelectPage,
                            onTogglePlay = onTogglePlayStack
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabChip(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun AdjustControlsPanel(
    image: DecodedImage,
    adjustment: AdjustmentState,
    onUpdate: ((AdjustmentState) -> AdjustmentState) -> Unit,
    onAutoLevel: () -> Unit,
    onReset: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Quick Action Row: Invert, Saturation/Clipping Alert, Auto, Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = adjustment.invert,
                onClick = { onUpdate { it.copy(invert = !it.invert) } },
                label = { Text("Invert") },
                leadingIcon = { Icon(Icons.Outlined.InvertColors, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = adjustment.showClipping,
                onClick = { onUpdate { it.copy(showClipping = !it.showClipping) } },
                label = { Text("Clip Alert") },
                leadingIcon = { Icon(Icons.Outlined.WarningAmber, null, Modifier.size(16.dp)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF5A1616),
                    selectedLabelColor = Color(0xFFFFB4AB),
                    selectedLeadingIconColor = Color(0xFFFF453A)
                )
            )
            FilterChip(
                selected = false,
                onClick = onAutoLevel,
                label = { Text("Auto") },
                leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onReset,
                label = { Text("Reset") },
                leadingIcon = { Icon(Icons.Outlined.RestartAlt, null, Modifier.size(16.dp)) }
            )
        }

        // LUT row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LUT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp)
            )
            LutMode.entries.forEach { lut ->
                FilterChip(
                    selected = adjustment.lut == lut,
                    onClick = { onUpdate { it.copy(lut = lut) } },
                    label = { Text(lut.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        LabeledSlider(
            label = "Brightness",
            valueText = String.format(Locale.US, "%+.2f", adjustment.brightness),
            value = adjustment.brightness,
            range = -0.5f..0.5f,
            onValueChange = { v -> onUpdate { it.copy(brightness = v) } }
        )

        LabeledSlider(
            label = "Contrast",
            valueText = String.format(Locale.US, "%.2fx", adjustment.contrast),
            value = adjustment.contrast,
            range = 0.25f..4.0f,
            onValueChange = { v -> onUpdate { it.copy(contrast = v) } }
        )

        LabeledSlider(
            label = "Color Saturation",
            valueText = String.format(Locale.US, "%.2fx", adjustment.saturation),
            value = adjustment.saturation,
            range = 0.0f..2.0f,
            onValueChange = { v -> onUpdate { it.copy(saturation = v) } }
        )

        // Window / Level Min-Max range slider mapped to actual bit-depth scale
        val minDisplay = (adjustment.windowMin * image.nominalMax).roundToInt()
        val maxDisplay = (adjustment.windowMax * image.nominalMax).roundToInt()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Window Level (Min–Max)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$minDisplay – $maxDisplay",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        RangeSlider(
            value = adjustment.windowMin..adjustment.windowMax,
            onValueChange = { range ->
                val lo = range.start.coerceIn(0f, 0.98f)
                val hi = range.endInclusive.coerceIn(lo + 0.01f, 1f)
                onUpdate { it.copy(windowMin = lo, windowMax = hi) }
            },
            valueRange = 0f..1f,
            modifier = Modifier.height(34.dp)
        )
    }
}

@Composable
private fun Surface3DControlsPanel(
    surface3D: Surface3DState,
    onUpdate: ((Surface3DState) -> Surface3DState) -> Unit,
    onStartRoiEdit: () -> Unit,
    onConfirmRoi: () -> Unit,
    onResetCamera: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (surface3D.isEditingRoiOn2D) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Selecting 3D Blot ROI",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Drag the box or corners over the lanes you want to plot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onConfirmRoi) {
                    Text("View 3D ROI")
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Full vs ROI + Select ROI on 2D + Reset Camera
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !surface3D.useRoi,
                onClick = { onUpdate { it.copy(useRoi = false, isEditingRoiOn2D = false) } },
                label = { Text("Full Image") }
            )
            FilterChip(
                selected = surface3D.useRoi,
                onClick = { onUpdate { it.copy(useRoi = true) } },
                label = { Text("ROI Crop") }
            )
            OutlinedButton(
                onClick = onStartRoiEdit,
                modifier = Modifier.height(34.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Outlined.Crop, null, Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Edit ROI", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onResetCamera,
                modifier = Modifier.height(34.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Outlined.CenterFocusWeak, null, Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset View", style = MaterialTheme.typography.labelMedium)
            }
        }

        Spacer(Modifier.height(4.dp))

        LabeledSlider(
            label = "Z-Height Scale",
            valueText = String.format(Locale.US, "%.2fx", surface3D.zScale),
            value = surface3D.zScale,
            range = 0.25f..3.0f,
            onValueChange = { v -> onUpdate { it.copy(zScale = v) } }
        )

        // Peak direction
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Peaks",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PeakDirection.entries.forEach { dir ->
                FilterChip(
                    selected = surface3D.peakDirection == dir,
                    onClick = { onUpdate { it.copy(peakDirection = dir) } },
                    label = { Text(dir.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
            FilterChip(
                selected = surface3D.smoothing,
                onClick = { onUpdate { it.copy(smoothing = !it.smoothing) } },
                label = { Text("Smooth", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = { Icon(Icons.Outlined.BlurOn, null, Modifier.size(15.dp)) }
            )
            FilterChip(
                selected = surface3D.showClipping,
                onClick = { onUpdate { it.copy(showClipping = !it.showClipping) } },
                label = { Text("Clip Red", style = MaterialTheme.typography.labelSmall) }
            )
        }

        // 3D LUT chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LUT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp)
            )
            LutMode.entries.forEach { lut ->
                FilterChip(
                    selected = surface3D.lut == lut,
                    onClick = { onUpdate { it.copy(lut = lut) } },
                    label = { Text(lut.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}

@Composable
private fun StackControlsPanel(
    image: DecodedImage,
    isPlaying: Boolean,
    onSelectPage: (Int) -> Unit,
    onTogglePlay: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Page ${image.currentPage + 1} of ${image.pageCount}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                if (!image.pageLabel.isNullOrBlank()) {
                    Text(
                        text = image.pageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { onSelectPage((image.currentPage - 1).coerceAtLeast(0)) },
                    enabled = image.currentPage > 0,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous page")
                    Text("Prev")
                }
                Button(
                    onClick = onTogglePlay,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPlaying) "Pause" else "Play")
                }
                OutlinedButton(
                    onClick = { onSelectPage((image.currentPage + 1).coerceAtMost(image.pageCount - 1)) },
                    enabled = image.currentPage < image.pageCount - 1,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
                ) {
                    Text("Next")
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Next page")
                }
            }
        }

        Slider(
            value = image.currentPage.toFloat(),
            onValueChange = { onSelectPage(it.roundToInt()) },
            valueRange = 0f..(image.pageCount - 1).coerceAtLeast(1).toFloat(),
            steps = (image.pageCount - 2).coerceAtLeast(0)
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.height(34.dp)
        )
    }
}
