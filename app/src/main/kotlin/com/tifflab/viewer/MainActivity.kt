package com.tifflab.viewer

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tifflab.viewer.data.SamplePreset
import com.tifflab.viewer.ui.HomeScreen
import com.tifflab.viewer.ui.ViewerScreen
import com.tifflab.viewer.ui.ViewerViewModel
import com.tifflab.viewer.ui.theme.TiffLabTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ViewerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            TiffLabTheme {
                TiffLabApp(
                    viewModel = viewModel,
                    onShareIntent = { shareIntent ->
                        startActivity(Intent.createChooser(shareIntent, "Share PNG snapshot"))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
        if (uri != null) {
            viewModel.openUri(uri)
        }
    }
}

@Composable
private fun TiffLabApp(
    viewModel: ViewerViewModel,
    onShareIntent: (Intent) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.openUri(uri)
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        val err = uiState.errorMessage
        if (err != null) {
            snackbarHostState.showSnackbar(err)
            viewModel.consumeErrorMessage()
        }
    }

    val currentImage = uiState.currentImage

    if (currentImage != null) {
        BackHandler {
            viewModel.goHome()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (currentImage == null) innerPadding.calculateBottomPadding() else innerPadding.calculateBottomPadding() * 0f)
        ) {
            if (currentImage == null) {
                HomeScreen(
                    recentFiles = uiState.recentFiles,
                    onPickFileClick = {
                        openDocumentLauncher.launch(
                            arrayOf("image/tiff", "image/x-tiff", "image/*")
                        )
                    },
                    onOpenBlotSampleClick = { viewModel.openSample(SamplePreset.WESTERN_BLOT_SINGLE) },
                    onOpenMicroscopySampleClick = { viewModel.openSample(SamplePreset.MICROSCOPY_MULTIPAGE) },
                    onOpenRecentClick = { uri -> viewModel.openUri(uri) },
                    onRemoveRecentClick = { uriStr -> viewModel.removeRecent(uriStr) },
                    onClearRecentClick = { viewModel.clearRecent() }
                )
            } else {
                ViewerScreen(
                    uiState = uiState,
                    image = currentImage,
                    onBack = { viewModel.goHome() },
                    onSetViewerMode = { mode -> viewModel.setViewerMode(mode) },
                    onSelectTab = { tab -> viewModel.setActiveTab(tab) },
                    onToggleExpanded = { viewModel.toggleControlsExpanded() },
                    onUpdateAdjustment = { fn -> viewModel.updateAdjustment(fn) },
                    onAutoLevel = { viewModel.applyAutoLevel() },
                    onResetAdjustments = { viewModel.resetAdjustments() },
                    onUpdateSurface3D = { fn -> viewModel.updateSurface3D(fn) },
                    onStartRoiEdit = { viewModel.startRoiSelectionOn2D() },
                    onConfirmRoi = { viewModel.confirmRoiAndView3D() },
                    onRoiChange = { rect -> viewModel.updateRoiRect(rect) },
                    onSelectPage = { page -> viewModel.selectPage(page) },
                    onTogglePlayStack = { viewModel.togglePlayStack() },
                    onSavePng = { bmp -> viewModel.savePngToGallery(bmp) },
                    onSharePng = { bmp ->
                        viewModel.prepareSharePng(bmp) { intent ->
                            onShareIntent(intent)
                        }
                    }
                )
            }
        }
    }
}
