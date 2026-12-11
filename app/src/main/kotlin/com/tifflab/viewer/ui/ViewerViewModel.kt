package com.tifflab.viewer.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tifflab.viewer.data.AdjustmentState
import com.tifflab.viewer.data.ControlTab
import com.tifflab.viewer.data.DecodedImage
import com.tifflab.viewer.data.ExportManager
import com.tifflab.viewer.data.ImageRepository
import com.tifflab.viewer.data.LutMode
import com.tifflab.viewer.data.NormalizedRect
import com.tifflab.viewer.data.PeakDirection
import com.tifflab.viewer.data.RecentFileEntry
import com.tifflab.viewer.data.SamplePreset
import com.tifflab.viewer.data.Surface3DState
import com.tifflab.viewer.data.ViewerMode
import com.tifflab.viewer.gl.SurfaceMeshBuilder
import com.tifflab.viewer.gl.SurfaceMeshData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ViewerUiState(
    val recentFiles: List<RecentFileEntry> = emptyList(),
    val currentImage: DecodedImage? = null,
    val viewerMode: ViewerMode = ViewerMode.VIEW_2D,
    val activeTab: ControlTab = ControlTab.ADJUST,
    val isControlsExpanded: Boolean = true,
    val adjustment: AdjustmentState = AdjustmentState(),
    val surface3D: Surface3DState = Surface3DState(),
    val meshData: SurfaceMeshData? = null,
    val isLoading: Boolean = false,
    val isBuildingMesh: Boolean = false,
    val isPlayingStack: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class ViewerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ImageRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(
        ViewerUiState(recentFiles = repository.loadRecentFiles())
    )
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private var meshJob: Job? = null
    private var stackPlayJob: Job? = null

    fun openSample(preset: SamplePreset) {
        stopStackPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val sample = repository.loadSampleImage(preset, 0)
            onImageLoaded(sample, resetControls = true)
        }
    }

    fun openUri(uri: Uri) {
        stopStackPlayback()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.loadUri(uri, pageIndex = 0).fold(
                onSuccess = { img ->
                    onImageLoaded(img, resetControls = true)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to open image."
                        )
                    }
                }
            )
        }
    }

    fun selectPage(pageIndex: Int) {
        val current = _uiState.value.currentImage ?: return
        val clamped = pageIndex.coerceIn(0, current.pageCount - 1)
        if (clamped == current.currentPage) return

        viewModelScope.launch {
            if (current.isSample && current.samplePreset != null) {
                val img = repository.loadSampleImage(current.samplePreset, clamped)
                onImageLoaded(img, resetControls = false)
            } else if (current.uriString != null) {
                val uri = Uri.parse(current.uriString)
                repository.loadUri(uri, pageIndex = clamped).fold(
                    onSuccess = { img -> onImageLoaded(img, resetControls = false) },
                    onFailure = { err ->
                        _uiState.update { it.copy(statusMessage = err.message ?: "Page load failed") }
                    }
                )
            }
        }
    }

    fun togglePlayStack() {
        val current = _uiState.value.currentImage ?: return
        if (current.pageCount <= 1) return

        if (_uiState.value.isPlayingStack) {
            stopStackPlayback()
        } else {
            _uiState.update { it.copy(isPlayingStack = true) }
            stackPlayJob = viewModelScope.launch {
                while (true) {
                    delay(450L)
                    val img = _uiState.value.currentImage ?: break
                    val nextPage = (img.currentPage + 1) % img.pageCount
                    if (img.isSample && img.samplePreset != null) {
                        onImageLoaded(
                            repository.loadSampleImage(img.samplePreset, nextPage),
                            resetControls = false
                        )
                    } else if (img.uriString != null) {
                        val res = repository.loadUri(Uri.parse(img.uriString), nextPage)
                        res.getOrNull()?.let { onImageLoaded(it, resetControls = false) }
                    }
                }
            }
        }
    }

    private fun stopStackPlayback() {
        stackPlayJob?.cancel()
        stackPlayJob = null
        _uiState.update { it.copy(isPlayingStack = false) }
    }

    private fun onImageLoaded(image: DecodedImage, resetControls: Boolean) {
        _uiState.update { prev ->
            val newAdj = if (resetControls) AdjustmentState() else prev.adjustment
            val new3d = if (resetControls) Surface3DState() else prev.surface3D
            val newMode = if (resetControls) ViewerMode.VIEW_2D else prev.viewerMode
            val newTab = if (resetControls) ControlTab.ADJUST else prev.activeTab
            prev.copy(
                recentFiles = repository.loadRecentFiles(),
                currentImage = image,
                viewerMode = newMode,
                activeTab = newTab,
                adjustment = newAdj,
                surface3D = new3d,
                meshData = if (resetControls) null else prev.meshData,
                isLoading = false,
                errorMessage = null
            )
        }
        if (_uiState.value.viewerMode == ViewerMode.VIEW_3D) {
            rebuildMesh()
        }
    }

    fun goHome() {
        stopStackPlayback()
        _uiState.update {
            it.copy(
                currentImage = null,
                meshData = null,
                viewerMode = ViewerMode.VIEW_2D,
                recentFiles = repository.loadRecentFiles()
            )
        }
    }

    fun removeRecent(uriString: String) {
        val updated = repository.removeRecentFile(uriString)
        _uiState.update { it.copy(recentFiles = updated) }
    }

    fun clearRecent() {
        repository.clearRecentFiles()
        _uiState.update { it.copy(recentFiles = emptyList()) }
    }

    fun setViewerMode(mode: ViewerMode) {
        _uiState.update { state ->
            val nextTab = when (mode) {
                ViewerMode.VIEW_3D -> ControlTab.SURFACE_3D
                ViewerMode.VIEW_2D -> if (state.activeTab == ControlTab.SURFACE_3D && !state.surface3D.isEditingRoiOn2D) {
                    ControlTab.ADJUST
                } else {
                    state.activeTab
                }
            }
            val nextSurface = if (mode == ViewerMode.VIEW_3D) {
                state.surface3D.copy(isEditingRoiOn2D = false)
            } else {
                state.surface3D
            }
            state.copy(
                viewerMode = mode,
                activeTab = nextTab,
                surface3D = nextSurface
            )
        }
        if (mode == ViewerMode.VIEW_3D) {
            rebuildMesh()
        }
    }

    fun setActiveTab(tab: ControlTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                isControlsExpanded = true
            )
        }
        if (tab == ControlTab.SURFACE_3D && !_uiState.value.surface3D.isEditingRoiOn2D) {
            setViewerMode(ViewerMode.VIEW_3D)
        }
    }

    fun toggleControlsExpanded() {
        _uiState.update { it.copy(isControlsExpanded = !it.isControlsExpanded) }
    }

    fun updateAdjustment(transform: (AdjustmentState) -> AdjustmentState) {
        _uiState.update { it.copy(adjustment = transform(it.adjustment)) }
    }

    fun applyAutoLevel() {
        val img = _uiState.value.currentImage ?: return
        _uiState.update {
            it.copy(
                adjustment = it.adjustment.copy(
                    windowMin = img.autoMin,
                    windowMax = img.autoMax,
                    brightness = 0f,
                    contrast = 1f,
                    gamma = 1f
                )
            )
        }
    }

    fun resetAdjustments() {
        _uiState.update { it.copy(adjustment = AdjustmentState()) }
    }

    fun updateSurface3D(transform: (Surface3DState) -> Surface3DState) {
        _uiState.update { it.copy(surface3D = transform(it.surface3D)) }
        if (_uiState.value.viewerMode == ViewerMode.VIEW_3D) {
            rebuildMesh()
        }
    }

    fun startRoiSelectionOn2D() {
        _uiState.update {
            it.copy(
                viewerMode = ViewerMode.VIEW_2D,
                activeTab = ControlTab.SURFACE_3D,
                surface3D = it.surface3D.copy(
                    useRoi = true,
                    isEditingRoiOn2D = true
                )
            )
        }
    }

    fun confirmRoiAndView3D() {
        _uiState.update {
            it.copy(
                viewerMode = ViewerMode.VIEW_3D,
                activeTab = ControlTab.SURFACE_3D,
                surface3D = it.surface3D.copy(
                    useRoi = true,
                    isEditingRoiOn2D = false
                )
            )
        }
        rebuildMesh()
    }

    fun updateRoiRect(rect: NormalizedRect) {
        _uiState.update {
            it.copy(surface3D = it.surface3D.copy(roiRect = rect.normalized()))
        }
    }

    private fun rebuildMesh() {
        val img = _uiState.value.currentImage ?: return
        val s3d = _uiState.value.surface3D
        meshJob?.cancel()
        meshJob = viewModelScope.launch {
            _uiState.update { it.copy(isBuildingMesh = true) }
            val mesh = withContext(Dispatchers.Default) {
                SurfaceMeshBuilder.build(img, s3d)
            }
            _uiState.update { it.copy(meshData = mesh, isBuildingMesh = false) }
        }
    }

    fun savePngToGallery(bitmap: Bitmap) {
        val img = _uiState.value.currentImage ?: return
        val suffix = if (_uiState.value.viewerMode == ViewerMode.VIEW_3D) "3d" else "2d"
        viewModelScope.launch {
            ExportManager.savePngToGallery(getApplication(), bitmap, img.displayName, suffix).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Saved PNG to Pictures/TiffLab") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Failed to save PNG") }
                }
            )
        }
    }

    fun prepareSharePng(bitmap: Bitmap, onIntentReady: (android.content.Intent) -> Unit) {
        val img = _uiState.value.currentImage ?: return
        val suffix = if (_uiState.value.viewerMode == ViewerMode.VIEW_3D) "3d" else "2d"
        viewModelScope.launch {
            ExportManager.createShareIntent(getApplication(), bitmap, img.displayName, suffix).fold(
                onSuccess = onIntentReady,
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.message ?: "Share failed") }
                }
            )
        }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun consumeErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
