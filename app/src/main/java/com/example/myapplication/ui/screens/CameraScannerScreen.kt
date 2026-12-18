package com.example.myapplication.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.myapplication.ocr.NormalizedCropRect
import com.example.myapplication.ui.ActiveScanSession

private val OverlayCyan = Color(0xFF5AD4BA)

@SuppressLint("ClickableViewAccessibility")
@Composable
fun CameraScannerScreen(
    activeSession: ActiveScanSession,
    isProcessingOcr: Boolean,
    processingMessage: String,
    onCapturedBitmap: (Bitmap, Int, Int, Int, NormalizedCropRect) -> Unit,
    onCaptureError: (String) -> Unit,
    onNextBundleClick: () -> Unit,
    onCancelSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val overlayRect = NormalizedCropRect.DEFAULT_ADDRESS_FRAME

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var isTorchEnabled by remember { mutableStateOf(false) }
    var isCapturingFrame by remember { mutableStateOf(false) }
    var showCancelConfirm by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
        }
    }

    fun triggerCapture() {
        val imageCapture = imageCaptureRef ?: return
        val previewView = previewViewRef ?: return
        if (isCapturingFrame || isProcessingOcr) return

        isCapturingFrame = true
        val mainExecutor = ContextCompat.getMainExecutor(context)
        imageCapture.takePicture(
            mainExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    isCapturingFrame = false
                    try {
                        val rotation = image.imageInfo.rotationDegrees
                        val bitmap = image.toBitmap()
                        onCapturedBitmap(
                            bitmap,
                            rotation,
                            previewView.width,
                            previewView.height,
                            overlayRect
                        )
                    } catch (e: Exception) {
                        onCaptureError("Kunne ikke behandle billedet: ${e.message ?: "Ukendt fejl"}")
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturingFrame = false
                    onCaptureError("Kameraoptagelse mislykkedes: ${exception.message ?: "Ukendt fejl"}")
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live CameraX Preview
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val pv = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
                previewViewRef = pv

                pv.setOnTouchListener { _, event ->
                    if (event.action == MotionEvent.ACTION_UP) {
                        val point = pv.meteringPointFactory.createPoint(event.x, event.y)
                        val action = FocusMeteringAction.Builder(point).build()
                        boundCamera?.cameraControl?.startFocusAndMetering(action)
                    }
                    true
                }

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener(
                    {
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = pv.surfaceProvider
                            }
                            val imageCapture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                .build()
                            imageCaptureRef = imageCapture

                            cameraProvider.unbindAll()
                            boundCamera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture
                            )
                        } catch (e: Exception) {
                            onCaptureError("Kunne ikke starte kameraet: ${e.message ?: "Ukendt fejl"}")
                        }
                    },
                    ContextCompat.getMainExecutor(ctx)
                )
                pv
            }
        )

        // 2. Rectangular Crop Overlay Frame (dims everything outside the address block area)
        CropFrameOverlay(
            overlayRect = overlayRect,
            modifier = Modifier.fillMaxSize()
        )

        // 3. Top status bar (close, bundle/route/postal metadata, torch toggle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (activeSession.pendingRows.isNotEmpty()) {
                        showCancelConfirm = true
                    } else {
                        onCancelSession()
                    }
                },
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Luk scanner",
                    tint = Color.White
                )
            }

            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Bundt ${activeSession.currentBundleNumber} af ${activeSession.totalBundles}",
                        color = OverlayCyan,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = buildString {
                            append("Rute ${activeSession.routeNumber} • ${activeSession.postalCode}")
                            if (activeSession.city.isNotBlank()) append(" ${activeSession.city}")
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            val hasFlash = boundCamera?.cameraInfo?.hasFlashUnit() == true
            if (hasFlash) {
                IconButton(
                    onClick = {
                        val next = !isTorchEnabled
                        isTorchEnabled = next
                        boundCamera?.cameraControl?.enableTorch(next)
                    },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(
                        imageVector = if (isTorchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = if (isTorchEnabled) "Sluk lys" else "Tænd lys",
                        tint = if (isTorchEnabled) OverlayCyan else Color.White
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
        }

        // 4. Bottom instructions, live counter, multi-photo capture & "Næste bundt (X/Y)" controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.72f))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Placér kun adresseblokken inden for rammen • Tryk på skærmen for fokus",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center
            )

            // Live session status for current bundle
            if (isProcessingOcr || isCapturingFrame) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = OverlayCyan
                    )
                    Text(
                        text = processingMessage.ifBlank { "Beskærer og aflæser adresser..." },
                        color = OverlayCyan,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                val lastInfo = activeSession.lastPhotoExtractedCount?.let { count ->
                    " • Seneste foto: +$count"
                }.orEmpty()
                Text(
                    text = "Fotos: ${activeSession.photosCapturedForCurrentBundle} • " +
                        "Adresser i bundt ${activeSession.currentBundleNumber}: ${activeSession.pendingRows.size}$lastInfo",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Take photo (multiple photos allowed per bundle!)
                Button(
                    onClick = ::triggerCapture,
                    enabled = !isProcessingOcr && !isCapturingFrame,
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {},
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (activeSession.photosCapturedForCurrentBundle == 0) "Tag foto" else "Tag flere fotos",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Prominent "Næste bundt (X/Y)" / "Afslut bundt (Y/Y)" button
                val isLast = activeSession.currentBundleNumber >= activeSession.totalBundles
                val nextButtonLabel = if (isLast) {
                    "Afslut bundt (${activeSession.currentBundleNumber}/${activeSession.totalBundles})"
                } else {
                    "Næste bundt (${activeSession.currentBundleNumber}/${activeSession.totalBundles})"
                }
                FilledTonalButton(
                    onClick = onNextBundleClick,
                    enabled = !isProcessingOcr && !isCapturingFrame,
                    modifier = Modifier
                        .weight(1.15f)
                        .semantics(mergeDescendants = true) {}
                ) {
                    Text(nextButtonLabel, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = if (isLast) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("Afbryd scanning?") },
            text = {
                Text(
                    "Du har ${activeSession.pendingRows.size} ugemte adresse(r) i bundt ${activeSession.currentBundleNumber}. " +
                        "Vil du afbryde og kassere dette bundt?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelConfirm = false
                        onCancelSession()
                    }
                ) {
                    Text("Afbryd")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCancelConfirm = false }) {
                    Text("Fortsæt scanning")
                }
            }
        )
    }
}

@Composable
private fun CropFrameOverlay(
    overlayRect: NormalizedCropRect,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val left = size.width * overlayRect.left
        val top = size.height * overlayRect.top
        val right = size.width * overlayRect.right
        val bottom = size.height * overlayRect.bottom
        val frameW = right - left
        val frameH = bottom - top

        val scrimColor = Color.Black.copy(alpha = 0.56f)

        // 4 outer scrim rectangles leave the interior 100% transparent
        drawRect(color = scrimColor, topLeft = Offset(0f, 0f), size = Size(size.width, top))
        drawRect(color = scrimColor, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
        drawRect(color = scrimColor, topLeft = Offset(0f, top), size = Size(left, frameH))
        drawRect(color = scrimColor, topLeft = Offset(right, top), size = Size(size.width - right, frameH))

        // Crisp subtle frame outline
        drawRect(
            color = Color.White.copy(alpha = 0.7f),
            topLeft = Offset(left, top),
            size = Size(frameW, frameH),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Bold glowing teal corner brackets matching BundtScanner logo
        val cornerLen = 28.dp.toPx()
        val cornerStroke = 4.dp.toPx()

        // Top-left
        drawLine(OverlayCyan, Offset(left, top), Offset(left + cornerLen, top), cornerStroke, StrokeCap.Round)
        drawLine(OverlayCyan, Offset(left, top), Offset(left, top + cornerLen), cornerStroke, StrokeCap.Round)
        // Top-right
        drawLine(OverlayCyan, Offset(right, top), Offset(right - cornerLen, top), cornerStroke, StrokeCap.Round)
        drawLine(OverlayCyan, Offset(right, top), Offset(right, top + cornerLen), cornerStroke, StrokeCap.Round)
        // Bottom-left
        drawLine(OverlayCyan, Offset(left, bottom), Offset(left + cornerLen, bottom), cornerStroke, StrokeCap.Round)
        drawLine(OverlayCyan, Offset(left, bottom), Offset(left, bottom - cornerLen), cornerStroke, StrokeCap.Round)
        // Bottom-right
        drawLine(OverlayCyan, Offset(right, bottom), Offset(right - cornerLen, bottom), cornerStroke, StrokeCap.Round)
        drawLine(OverlayCyan, Offset(right, bottom), Offset(right, bottom - cornerLen), cornerStroke, StrokeCap.Round)
    }
}
