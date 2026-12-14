package com.romakan.examtrainer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black, surface = Color.Black,
                    onBackground = Color.White, onSurface = Color.White,
                    primary = Color(0xFFFFD600), onPrimary = Color.Black,
                )
            ) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

@Composable
fun App() {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(Settings.load(context)) }
    var showSettings by remember { mutableStateOf(!settings.isComplete) }

    if (showSettings) {
        SettingsScreen(settings) { updated ->
            Settings.save(context, updated)
            settings = updated
            showSettings = false
        }
    } else {
        CameraScreen(settings, onOpenSettings = { showSettings = true })
    }
}

@Composable
fun CameraScreen(settings: Settings, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { hasPermission = it }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Наведите камеру на вопрос и нажмите в любом месте экрана.") }

    fun check() {
        if (busy || !hasPermission) return
        busy = true
        status = "Фотографирую…"
        scope.launch {
            try {
                val jpeg = capture(context, imageCapture)
                status = "Нейросеть думает…"
                val answer = Api.askAi(jpeg, settings)
                status = answer
                Api.sendTelegram(answer, settings)
                status = "$answer\n\nОтправлено в Telegram."
            } catch (e: Exception) {
                status = "Ошибка: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (hasPermission) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                            providerFuture.addListener({
                                val provider = providerFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview, imageCapture
                                )
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        }
                    )
                } else {
                    Text(
                        "Нужно разрешение на камеру. Разрешите его в настройках телефона.",
                        fontSize = 22.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                if (busy) {
                    CircularProgressIndicator(Modifier.size(72.dp).align(Alignment.Center))
                }
            }

            Spacer(Modifier.height(12.dp))
            // liveRegion: TalkBack сам зачитывает текст, как только он меняется
            Text(
                status,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFFD600),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp)
                    .semantics { liveRegion = LiveRegionMode.Assertive }
            )
        }

        // Прозрачный слой на весь экран: нажатие в любом месте делает снимок.
        // С включённым TalkBack это двойное касание в любом месте.
        Box(
            Modifier
                .fillMaxSize()
                .clickable(enabled = hasPermission && !busy, onClickLabel = "сфотографировать") { check() }
                .semantics { contentDescription = "Проверить вопрос. Нажмите в любом месте экрана." }
        )

        // Настройки — поверх слоя, в правом верхнем углу.
        OutlinedButton(
            onClick = onOpenSettings,
            enabled = !busy,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).height(64.dp)
        ) { Text("Настройки", fontSize = 18.sp) }
    }
}

/** Делает снимок, поворачивает как надо и сжимает в JPEG (до 2000 px по длинной стороне). */
private suspend fun capture(context: android.content.Context, imageCapture: ImageCapture): ByteArray {
    val image: ImageProxy = suspendCancellableCoroutine { cont ->
        imageCapture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)
                override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
            }
        )
    }
    return withContext(Dispatchers.Default) {
        val rotation = image.imageInfo.rotationDegrees
        var bitmap = image.toBitmap()
        image.close()
        if (rotation != 0) {
            val m = Matrix().apply { postRotate(rotation.toFloat()) }
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        }
        val longSide = max(bitmap.width, bitmap.height)
        if (longSide > 2000) {
            val scale = 2000f / longSide
            bitmap = Bitmap.createScaledBitmap(
                bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true
            )
        }
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    }
}

@Composable
fun SettingsScreen(initial: Settings, onSave: (Settings) -> Unit) {
    var openAiKey by remember { mutableStateOf(initial.openAiKey) }
    var model by remember { mutableStateOf(initial.model) }
    var token by remember { mutableStateOf(initial.telegramToken) }
    var chatId by remember { mutableStateOf(initial.telegramChatId) }
    var explain by remember { mutableStateOf(initial.showExplanation) }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Настройки", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Данные хранятся только на этом телефоне.", fontSize = 18.sp)
        OutlinedTextField(
            openAiKey, { openAiKey = it }, label = { Text("Ключ OpenAI (sk-…)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            model, { model = it }, label = { Text("Модель OpenAI") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            token, { token = it }, label = { Text("Токен Telegram-бота") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            chatId, { chatId = it }, label = { Text("Ваш Telegram ID (число)") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(explain, { explain = it })
            Spacer(Modifier.width(8.dp))
            Text("Добавлять короткое пояснение", fontSize = 18.sp)
        }
        val s = Settings(openAiKey, model, token, chatId, explain)
        Button(onClick = { onSave(s) }, enabled = s.isComplete, modifier = Modifier.fillMaxWidth().height(72.dp)) {
            Text("Сохранить", fontSize = 22.sp)
        }
    }
}
