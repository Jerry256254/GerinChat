package cz.kuclab.hertzchat.ui.migration

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import androidx.camera.view.PreviewView
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.LifecycleOwner
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dense Gerin identity QR codes need more than CameraX's default analysis size.
 * Both scanner screens use this selector so their decoding resolution cannot drift.
 */
internal fun qrAnalysisResolutionSelector(): ResolutionSelector =
    ResolutionSelector.Builder()
        .setResolutionStrategy(
            ResolutionStrategy(
                Size(1280, 720),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
            ),
        )
        .build()

@Composable
fun QrExportScreen(onDone: () -> Unit, viewModel: QrMigrationViewModel = hiltViewModel()) {
    val payload = remember { viewModel.exportPayload() }
    // QR encoding and the pixel loop run on IO - never synchronously in composition.
    // Null means loading only until the producer finishes; a failed encode gets an
    // explicit error below instead of leaving an indistinguishable endless spinner.
    var qrGenerationFailed by remember(payload) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, payload) {
        value = null
        val content = payload
        if (content != null) {
            val generated = withContext(Dispatchers.IO) {
                runCatching { generateQrBitmap(content) }.getOrNull()
            }
            qrGenerationFailed = generated == null
            value = generated
        }
    }
    val hazeState = remember { HazeState() }

    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
                GlassAmbientBackground()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = HertzDimensions.ScreenPadding)
                        .padding(
                            top = HertzDimensions.BarContentTop,
                            bottom = HertzDimensions.SectionSpace,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridXLarge),
                ) {
                    Text(
                        stringResource(R.string.migration_export_instructions),
                        textAlign = TextAlign.Center,
                    )
                    if (payload == null) {
                        Text(
                            stringResource(R.string.migration_export_not_ready),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            val bmp = bitmap
                            if (bmp == null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(HertzDimensions.CardPadding)
                                        .heightIn(min = HertzDimensions.QrCodeSizeLarge),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (qrGenerationFailed) {
                                        Text(
                                            stringResource(R.string.migration_qr_generation_failed),
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(HertzDimensions.GridXLarge),
                                        )
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing),
                                        ) {
                                            AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.SpinnerSizeMedium)
                                            Text(
                                                stringResource(R.string.migration_qr_preparing),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(HertzDimensions.CardPadding),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = stringResource(R.string.migration_qr_content_desc),
                                        modifier = Modifier.size(HertzDimensions.QrCodeSizeLarge),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.migration_export_privacy_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    GlassPillButton(
                        text = stringResource(R.string.migration_done),
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            GlassBar(title = stringResource(R.string.migration_export_title), hazeState = hazeState, onBack = onDone, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
fun QrImportScreen(onDone: () -> Unit, viewModel: QrMigrationViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) { if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA) }

    var imported by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            // CameraX is an external surface: never put Haze around it. The
            // shared external chrome below uses a readable scrim instead.
            Box(modifier = Modifier.fillMaxSize()) {
                GlassAmbientBackground()
                Column(modifier = Modifier.fillMaxSize().padding(top = HertzDimensions.BarContentTop)) {
                    Text(
                        stringResource(R.string.migration_import_instructions),
                        modifier = Modifier.padding(HertzDimensions.GridXLarge),
                    )
                    if (hasPermission && !imported) {
                        QrScannerView(
                            lifecycleOwner = lifecycleOwner,
                            onDecoded = { text ->
                                if (!imported) {
                                    val ok = viewModel.importPayload(text)
                                    if (ok) {
                                        imported = true
                                    } else {
                                        error = context.getString(R.string.migration_import_invalid)
                                    }
                                }
                            },
                            onError = { error = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = HertzDimensions.GridXLarge)
                                .clip(HertzShapes.Media),
                        )
                    } else if (!hasPermission) {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(HertzDimensions.ScreenPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                stringResource(R.string.migration_camera_permission_rationale),
                                textAlign = TextAlign.Center,
                            )
                            GlassPillButton(
                                text = stringResource(R.string.migration_camera_permission_button),
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.padding(top = HertzDimensions.GridXLarge),
                            )
                        }
                    }
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(HertzDimensions.GridXLarge))
                    }
                    if (imported) {
                        Column(modifier = Modifier.padding(HertzDimensions.GridXLarge), verticalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing)) {
                            Text(stringResource(R.string.migration_import_success))
                            GlassPillButton(
                                text = stringResource(R.string.migration_restart),
                                onClick = { viewModel.restartApp(context); onDone() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            ExternalChromeBar(title = stringResource(R.string.migration_import_title), onBack = onDone, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * The camera scanner. Frame analysis keeps its own single-thread background
 * executor (it must never run on main), and both the analyzer and that executor
 * are released when the scanner leaves the composition - the analyzer is cleared
 * before the executor shuts down so no frame is ever submitted to a dead executor.
 */
@Composable
private fun QrScannerView(
    lifecycleOwner: LifecycleOwner,
    onDecoded: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cameraStartFailed = stringResource(R.string.migration_camera_start_failed)
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(qrAnalysisResolutionSelector())
            .build()
            .also { it.setAnalyzer(analyzerExecutor, QrCodeScannerAnalyzer(onDecoded)) }
    }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var disposed by remember(analyzer, analyzerExecutor) { mutableStateOf(false) }
    DisposableEffect(analyzer, analyzerExecutor) {
        disposed = false
        onDispose {
            // The future can complete after disposal; its listener checks this flag
            // before binding so a closed scanner cannot resurrect the camera.
            disposed = true
            runCatching { cameraProvider?.unbindAll() }
            runCatching { analyzer.clearAnalyzer() }
            analyzerExecutor.shutdown()
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                if (!disposed) {
                    runCatching {
                        val provider = providerFuture.get()
                        cameraProvider = provider
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analyzer)
                    }.onFailure {
                        if (!disposed) onError(cameraStartFailed)
                    }
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}
