package `in`.balmitra.ai.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import `in`.balmitra.ai.AppState
import `in`.balmitra.ai.R
import `in`.balmitra.ai.media.*
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@Composable
fun VoiceScreen(state: AppState, back: () -> Unit, submit: (String) -> Unit) {
    val context = LocalContext.current
    var transcript by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var permissionInfo by remember { mutableStateOf(false) }
    val language = state.profile?.language ?: state.language

    val voicePopupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                transcript = spoken.take(500)
                error = false
            } else {
                error = true
            }
        }
    }

    val speech = remember {
        OfflineSpeech(
            context,
            onText = {
                transcript = it
                error = false
            },
            onListening = { listening = it },
            onError = { error = true },
            onFallbackIntent = {
                error = false
                runCatching {
                    voicePopupLauncher.launch(
                        android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE,
                                when (language) {
                                    "hi" -> "hi-IN"
                                    "mr" -> "mr-IN"
                                    else -> "en-IN"
                                },
                            ),
                    )
                }.onFailure { error = true }
            },
        )
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speech.start(language) else error = true
    }
    DisposableEffect(speech) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) speech.cancel() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            speech.cancel()
        }
    }

    PageColumn {
        PageTitle(stringResource(R.string.voice_title), stringResource(R.string.voice_instruction), back)
        Art("microphone", Modifier.size(180.dp).align(Alignment.CenterHorizontally))
        if (speech.available()) {
            PrimaryButton(
                stringResource(if (listening) R.string.stop_recording else R.string.start_recording),
                {
                    if (listening) {
                        speech.stop()
                    } else {
                        error = false
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            speech.start(language)
                        } else {
                            permissionInfo = true
                        }
                    }
                },
                icon = if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
            )
            OutlinedButton(
                {
                    speech.cancel()
                    error = false
                    runCatching { voicePopupLauncher.launch(speech.recognitionIntent(language)) }.onFailure { error = true }
                },
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(Icons.Rounded.GraphicEq, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.use_voice_popup))
            }
        } else {
            Text(stringResource(R.string.voice_unavailable), color = Muted)
        }
        if (listening) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Purple, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.listening), color = DeepPurple)
            }
        }
        if (error) {
            Text(stringResource(if (speech.available()) R.string.voice_failed else R.string.voice_unavailable), color = MaterialTheme.colorScheme.error)
        }
        OutlinedTextField(
            transcript,
            { if (it.length <= 500) transcript = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.transcript)) },
            placeholder = { Text(stringResource(R.string.topic_hint)) },
            minLines = 3,
            shape = RoundedCornerShape(20.dp),
            supportingText = { Text(stringResource(R.string.characters, transcript.length)) },
        )
        PrimaryButton(stringResource(R.string.open_lesson), { speech.cancel(); submit(transcript) }, enabled = transcript.isNotBlank() && !listening)
        Text(stringResource(R.string.input_kept), color = Muted, style = MaterialTheme.typography.bodySmall)
    }
    if (permissionInfo) {
        AlertDialog(
            onDismissRequest = { permissionInfo = false },
            title = { Text(stringResource(R.string.voice)) },
            text = { Text(stringResource(R.string.microphone_permission)) },
            confirmButton = {
                TextButton({ permissionInfo = false; permission.launch(Manifest.permission.RECORD_AUDIO) }) {
                    Text(stringResource(R.string.continue_action))
                }
            },
            dismissButton = { TextButton({ permissionInfo = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun CameraScreen(state: AppState, back: () -> Unit, submitOcrText: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val language = state.profile?.language ?: state.language
    var permission by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var noTextError by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var ocrText by remember { mutableStateOf("") }
    var ocrReady by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val provider = remember { ProcessCameraProvider.getInstance(context) }
    var activeProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var crop by remember { mutableStateOf(Rect(.04f, .04f, .96f, .96f)) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
        denied = !it
    }
    fun read(uri: Uri, temp: File? = null) {
        loading = true
        error = false
        noTextError = false
        ocrReady = false
        ocrText = ""
        scope.launch {
            try {
                bitmap = ImageTools.read(context, uri)
                crop = Rect(.04f, .04f, .96f, .96f)
            } catch (_: Exception) {
                error = true
            } finally {
                temp?.delete()
                loading = false
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) read(uri) }
    DisposableEffect(Unit) {
        onDispose {
            activeProvider?.unbindAll()
            val dir = context.cacheDir.resolve("capture")
            if (dir.canonicalFile.parentFile == context.cacheDir.canonicalFile) dir.listFiles()?.forEach { it.delete() }
        }
    }
    PageColumn {
        PageTitle(stringResource(R.string.camera_title), stringResource(R.string.camera_instruction), back)
        if (bitmap != null) {
            if (!ocrReady) {
                Text(stringResource(R.string.crop_help), color = Muted)
                CropPreview(bitmap!!, crop) { crop = it }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        { bitmap = ImageTools.rotate(bitmap!!); crop = Rect(.04f, .04f, .96f, .96f) },
                        Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Rotate90DegreesCcw, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.rotate))
                    }
                    OutlinedButton(
                        {
                            val b = bitmap!!
                            val x = (crop.left * b.width).toInt().coerceIn(0, b.width - 1)
                            val y = (crop.top * b.height).toInt().coerceIn(0, b.height - 1)
                            bitmap = Bitmap.createBitmap(
                                b,
                                x,
                                y,
                                ((crop.width * b.width).toInt()).coerceIn(1, b.width - x),
                                ((crop.height * b.height).toInt()).coerceIn(1, b.height - y),
                            )
                            crop = Rect(0f, 0f, 1f, 1f)
                        },
                        Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Crop, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.crop))
                    }
                }
                PrimaryButton(
                    stringResource(R.string.scan_photo),
                    {
                        val b = bitmap!!
                        loading = true
                        error = false
                        noTextError = false
                        scope.launch {
                            try {
                                val text = OcrTools.recognize(b, language)
                                if (text.isBlank()) {
                                    noTextError = true
                                } else {
                                    ocrText = text
                                    ocrReady = true
                                }
                            } catch (_: Exception) {
                                error = true
                            } finally {
                                loading = false
                            }
                        }
                    },
                    enabled = !loading,
                )
            } else {
                OutlinedTextField(
                    ocrText,
                    { if (it.length <= 500) ocrText = it },
                    Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.ocr_extracted_label)) },
                    minLines = 4,
                    maxLines = 10,
                    shape = RoundedCornerShape(20.dp),
                    supportingText = { Text(stringResource(R.string.characters, ocrText.length)) },
                )
                PrimaryButton(
                    stringResource(R.string.open_lesson),
                    {
                        activeProvider?.unbindAll()
                        bitmap = null
                        submitOcrText(ocrText)
                    },
                    enabled = ocrText.isNotBlank() && !loading,
                )
            }
            TextButton(
                { bitmap = null; ocrReady = false; ocrText = ""; error = false; noTextError = false },
                Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.retake)) }
        } else if (permission && !unavailable) {
            Box(Modifier.fillMaxWidth().height(350.dp).clip(RoundedCornerShape(24.dp)).background(Ink)) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            provider.addListener(
                                {
                                    try {
                                        val p = provider.get()
                                        activeProvider = p
                                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(surfaceProvider) }
                                        p.unbindAll()
                                        camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                                    } catch (_: Exception) {
                                        unavailable = true
                                    }
                                },
                                ContextCompat.getMainExecutor(ctx),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(Modifier.fillMaxSize().padding(30.dp)) {
                    drawRoundRect(
                        Color.White.copy(alpha = .85f),
                        style = Stroke(3.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                IconButton(
                    { flash = !flash; camera?.cameraControl?.enableTorch(flash) },
                    enabled = camera?.cameraInfo?.hasFlashUnit() == true,
                ) {
                    Icon(if (flash) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, stringResource(R.string.flash))
                }
                PrimaryButton(
                    stringResource(R.string.take_photo),
                    {
                        loading = true
                        val dir = context.cacheDir.resolve("capture").apply { mkdirs() }
                        val file = File(dir, "${UUID.randomUUID()}.jpg")
                        imageCapture.takePicture(
                            ImageCapture.OutputFileOptions.Builder(file).build(),
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                                    read(Uri.fromFile(file), file)
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    file.delete()
                                    loading = false
                                    error = true
                                }
                            },
                        )
                    },
                    Modifier.weight(1f),
                    enabled = !loading,
                    icon = Icons.Rounded.CameraAlt,
                )
            }
        } else {
            Art("camera", Modifier.size(180.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(if (unavailable) R.string.camera_unavailable else R.string.camera_permission), color = Muted)
            if (!unavailable) {
                PrimaryButton(stringResource(R.string.enable_camera), { launcher.launch(Manifest.permission.CAMERA) }, icon = Icons.Rounded.CameraAlt)
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Purple)
        if (denied) Text(stringResource(R.string.permission_denied), color = Muted)
        if (noTextError) Text(stringResource(R.string.no_text_in_photo), color = MaterialTheme.colorScheme.error)
        if (error) Text(stringResource(R.string.image_error), color = MaterialTheme.colorScheme.error)
        OutlinedButton(
            { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
            enabled = !loading,
        ) {
            Icon(Icons.Rounded.PhotoLibrary, null)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.gallery))
        }
    }
}

@Composable
fun CropPreview(bitmap: Bitmap, rect: Rect, onChange: (Rect) -> Unit) {
    val latest by rememberUpdatedState(rect)
    Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height).clip(RoundedCornerShape(20.dp))) {
        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize())
        Canvas(
            Modifier.fillMaxSize().pointerInput(bitmap) {
                var handle = 0
                detectDragGestures(
                    onDragStart = { p ->
                        val r = latest
                        val nx = p.x / size.width
                        val ny = p.y / size.height
                        val points = listOf(Offset(r.left, r.top), Offset(r.right, r.top), Offset(r.right, r.bottom), Offset(r.left, r.bottom))
                        handle = points.indices.minBy { (points[it] - Offset(nx, ny)).getDistance() }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        val r = latest
                        val dx = amount.x / size.width
                        val dy = amount.y / size.height
                        onChange(
                            when (handle) {
                                0 -> Rect((r.left + dx).coerceIn(0f, r.right - .15f), (r.top + dy).coerceIn(0f, r.bottom - .15f), r.right, r.bottom)
                                1 -> Rect(r.left, (r.top + dy).coerceIn(0f, r.bottom - .15f), (r.right + dx).coerceIn(r.left + .15f, 1f), r.bottom)
                                2 -> Rect(r.left, r.top, (r.right + dx).coerceIn(r.left + .15f, 1f), (r.bottom + dy).coerceIn(r.top + .15f, 1f))
                                else -> Rect((r.left + dx).coerceIn(0f, r.right - .15f), r.top, r.right, (r.bottom + dy).coerceIn(r.top + .15f, 1f))
                            },
                        )
                    },
                )
            },
        ) {
            val r = Rect(rect.left * size.width, rect.top * size.height, rect.right * size.width, rect.bottom * size.height)
            drawRect(Color.Black.copy(alpha = .35f), size = androidx.compose.ui.geometry.Size(size.width, r.top))
            drawRect(Color.Black.copy(alpha = .35f), topLeft = Offset(0f, r.bottom), size = androidx.compose.ui.geometry.Size(size.width, size.height - r.bottom))
            drawRect(Color.Black.copy(alpha = .35f), topLeft = Offset(0f, r.top), size = androidx.compose.ui.geometry.Size(r.left, r.height))
            drawRect(Color.Black.copy(alpha = .35f), topLeft = Offset(r.right, r.top), size = androidx.compose.ui.geometry.Size(size.width - r.right, r.height))
            drawRect(Color.White, topLeft = r.topLeft, size = r.size, style = Stroke(2.dp.toPx()))
            listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight).forEach {
                drawCircle(Purple, 8.dp.toPx(), it)
                drawCircle(Color.White, 5.dp.toPx(), it)
            }
        }
    }
}
