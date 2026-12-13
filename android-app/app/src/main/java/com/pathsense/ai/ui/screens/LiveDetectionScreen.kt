package com.pathsense.ai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.ai.OnnxHazardDetector
import com.pathsense.ai.camera.HazardImageAnalyzer
import com.pathsense.ai.data.local.AccessibilityConfig
import com.pathsense.ai.data.model.DetectionFrameResult
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.GpsStatus
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.data.model.ModelState
import com.pathsense.ai.ui.LiveDetectionUiState
import com.pathsense.ai.ui.components.AccessibleActionButton
import com.pathsense.ai.ui.components.AccessibleSecondaryButton
import com.pathsense.ai.ui.components.DetectionOverlay
import com.pathsense.ai.ui.theme.PathSenseColors
import java.util.concurrent.Executors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveDetectionScreen(
    liveState: LiveDetectionUiState,
    modelState: ModelState,
    gpsState: GpsState,
    nearbyHazards: List<HazardRead>,
    config: AccessibilityConfig,
    detector: OnnxHazardDetector,
    onStartSession: () -> Unit,
    onStopSession: () -> Unit,
    onFrameResult: (DetectionFrameResult?) -> Unit,
    onPermissionsGranted: () -> Unit,
    onRepeatAlert: () -> Unit,
    onOpenModelSettings: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val camOk = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        hasCameraPermission = camOk
        if (camOk) {
            onPermissionsGranted()
            onStartSession()
        }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.CAMERA)
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (needed.isEmpty()) {
            hasCameraPermission = true
            onPermissionsGranted()
            onStartSession()
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopSession()
        }
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val latestConfig = remember { mutableStateOf(config) }
    latestConfig.value = config

    DisposableEffect(hasCameraPermission, lifecycleOwner) {
        if (!hasCameraPermission) {
            onDispose { }
        } else {
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            val listener = Runnable {
                try {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .build()
                        .apply {
                            setAnalyzer(
                                analysisExecutor,
                                HazardImageAnalyzer(
                                    detector = detector,
                                    confidenceProvider = { latestConfig.value.confidenceThreshold },
                                    onResult = onFrameResult
                                )
                            )
                        }

                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                } catch (_: Exception) {
                    onFrameResult(null)
                }
            }
            cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

            onDispose {
                try {
                    cameraProviderFuture.get().unbindAll()
                } catch (_: Exception) {
                    // Ignore unbind failures during teardown.
                }
            }
        }
    }

    val borderColor = when (liveState.activeAlertSeverity) {
        HazardSeverity.CRITICAL, HazardSeverity.HIGH -> PathSenseColors.DangerRed
        HazardSeverity.MEDIUM -> PathSenseColors.AmberPrimary
        HazardSeverity.LOW -> PathSenseColors.CyanAccent
    }

    val closestNearby = nearbyHazards.minByOrNull { it.distanceM ?: Double.MAX_VALUE }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Live Hazard Scanner") },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onStopSession()
                            onBack()
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Back to Home Screen"
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRepeatAlert,
                        modifier = Modifier.semantics {
                            contentDescription = "Repeat last voice alert"
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Camera permission is required to scan sidewalk obstacles ahead.",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    AccessibleActionButton(
                        label = "Grant Camera & Location Access",
                        onClick = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black)
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )

                    DetectionOverlay(
                        detections = liveState.detections,
                        sourceWidth = liveState.sourceWidth,
                        sourceHeight = liveState.sourceHeight
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusBadge(
                            text = when (modelState) {
                                is ModelState.Loaded -> "ONNX: ${liveState.inferenceMs.roundToInt()} ms"
                                is ModelState.Missing -> "NO ONNX MODEL"
                                is ModelState.Error -> "MODEL ERROR"
                                ModelState.Uninitialized -> "LOADING MODEL"
                            },
                            bgColor = if (modelState is ModelState.Loaded) {
                                Color(0xCC0B0F14)
                            } else {
                                Color(0xCC991B1B)
                            }
                        )
                        StatusBadge(
                            text = when (gpsState.status) {
                                GpsStatus.LOCKED -> "GPS OK (${gpsState.accuracyMeters?.roundToInt() ?: 0}m)"
                                GpsStatus.SEARCHING -> "GPS SEARCHING"
                                GpsStatus.DISABLED -> "GPS OFF"
                                GpsStatus.PERMISSION_REQUIRED -> "GPS DENIED"
                            },
                            bgColor = Color(0xCC0B0F14)
                        )
                    }
                }

                Card(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(2.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = liveState.activeAlertMessage,
                            style = MaterialTheme.typography.titleLarge,
                            color = borderColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Assertive
                            }
                        )

                        if (liveState.detections.isNotEmpty()) {
                            val summaryLine = liveState.detections.take(3).joinToString(" • ") {
                                "${HazardSpeechFormatter.formatReadableClass(it.className)} (${it.direction.wireValue}, ${(it.confidence * 100).toInt()}%)"
                            }
                            Text(
                                text = summaryLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (closestNearby != null) {
                            Text(
                                text = "GPS: ${HazardSpeechFormatter.formatNearbyHazardAlert(closestNearby)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        if (modelState is ModelState.Missing || modelState is ModelState.Error) {
                            AccessibleSecondaryButton(
                                label = "Import Member 1 ONNX Model (.onnx)",
                                icon = Icons.Default.FolderOpen,
                                minHeight = 56.dp,
                                onClick = onOpenModelSettings
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AccessibleSecondaryButton(
                                label = "Repeat",
                                icon = Icons.Default.Replay,
                                minHeight = 58.dp,
                                onClick = onRepeatAlert,
                                modifier = Modifier.weight(1f)
                            )
                            AccessibleActionButton(
                                label = "Stop",
                                icon = Icons.Default.Stop,
                                minHeight = 58.dp,
                                containerColor = PathSenseColors.DangerRed,
                                contentColor = Color.Black,
                                onClick = {
                                    onStopSession()
                                    onBack()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(text: String, bgColor: Color) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
