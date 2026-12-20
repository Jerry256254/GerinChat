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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.LifecycleOwner
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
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
                    modifier = Modifier.fillMaxSize().padding(24.dp).padding(top = 68.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Text(
                        "Naskenuj tímto QR kódem nové zařízení, abys na něm pokračoval se stejnou identitou.",
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    if (payload == null) {
                        Text(
                            "I2P identita ještě není připravená. Počkej na připojení a otevři export znovu.",
                            color = MaterialTheme.colorScheme.error,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    } else {
                        AppCard {
                            val bmp = bitmap
                            if (bmp == null) {
                                Box(modifier = Modifier.padding(20.dp).size(240.dp), contentAlignment = Alignment.Center) {
                                    if (qrGenerationFailed) {
                                        Text(
                                            "QR kód se nepodařilo vytvořit. Zavři a otevři export znovu.",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.padding(20.dp),
                                        )
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            AtomSpinner(color = MaterialTheme.colorScheme.primary, size = 28.dp)
                                            Text(
                                                "Připravuje se QR kód…",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }
                            } else {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "QR kód identity",
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    }
                    Text(
                        "Přenáší se jen tvůj kryptografický klíč identity, ne historie zpráv či média - " +
                            "ty zůstávají pouze na tomto zařízení, protože nejsou nikde v cloudu.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    GlassPillButton(
                        text = "Hotovo",
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            GlassBar(title = "Přenos identity", hazeState = hazeState, onBack = onDone, modifier = Modifier.align(Alignment.TopCenter))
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
                Column(modifier = Modifier.fillMaxSize().padding(top = 68.dp)) {
                    Text(
                        "Namiř na QR kód zobrazený na starém zařízení v Profil → Přenést identitu.",
                        modifier = Modifier.padding(16.dp),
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
                                        error = "Neplatný nebo poškozený QR kód"
                                    }
                                }
                            },
                            onError = { error = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 16.dp)
                                .clip(HertzShapes.Media),
                        )
                    } else if (!hasPermission) {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "Pro naskenování QR kódu potřebujeme přístup k fotoaparátu.",
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            GlassPillButton(
                                text = "Povolit fotoaparát",
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                    }
                    if (imported) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Identita byla importována. Aplikace se teď restartuje, aby se změna projevila.")
                            GlassPillButton(
                                text = "Restartovat",
                                onClick = { viewModel.restartApp(context); onDone() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            ExternalChromeBar(title = "Naskenovat identitu", onBack = onDone, modifier = Modifier.align(Alignment.TopCenter))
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
                        if (!disposed) onError("Fotoaparát se nepodařilo spustit. Zkus skener otevřít znovu.")
                    }
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}
