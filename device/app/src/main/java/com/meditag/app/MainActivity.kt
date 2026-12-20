package com.meditag.app

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.data.nfc.NfcTagWriter
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.presentation.EntryScreen
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.PairingScreen
import com.meditag.presentation.PairingViewModel
import com.meditag.presentation.RecognitionScreen
import com.meditag.presentation.RecognitionViewModel
import com.meditag.presentation.ServerSettingsDialog
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.theme.ElderlySizes
import com.meditag.presentation.theme.ElderlyTheme
import dagger.hilt.android.AndroidEntryPoint
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

/**
 * 首页：横屏两入口（录入药品 / 识别药品）并排，大按钮 ≥64dp，适配固定在药盒翻盖上的使用姿态。
 * 碰一碰走 NFC 前台调度：写标签模式下把标签自身 UID 写入，其余情况读 UID 实时查云端。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val entryViewModel: EntryViewModel by viewModels()
    private val recognitionViewModel: RecognitionViewModel by viewModels()
    private val pairingViewModel: PairingViewModel by viewModels()
    private val tagWriter = NfcTagWriter()

    @Inject
    lateinit var deviceAuthRepository: DeviceAuthRepository

    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null
    private var lastTagUid: String? = null
    private var screen by mutableStateOf(Screen.PAIRING)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 设备不登录：首次使用先配对；已持有令牌则回到上次所在页面（横屏重建不丢页面）。
        screen = restoreScreen(savedInstanceState)
        lastTagUid = savedInstanceState?.getString(KEY_TAG_UID)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        setContent {
            ElderlyTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppNavigation()
                }
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCREEN, screen.name)
        outState.putString(KEY_TAG_UID, lastTagUid)
    }

    override fun onResume() {
        super.onResume()
        nfcAdapter?.enableForegroundDispatch(this, pendingIntent, null, null)
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableForegroundDispatch(this)
    }

    /** 横屏重建（旋转/分屏）后回到原来的页面；未配对时始终回配对页，避免绕过配对。 */
    private fun restoreScreen(state: Bundle?): Screen {
        if (!deviceAuthRepository.isPaired()) return Screen.PAIRING
        val name = state?.getString(KEY_SCREEN) ?: return Screen.HOME
        return Screen.entries.firstOrNull { it.name == name } ?: Screen.HOME
    }

    /** NFC 事件分流：未配对先去配对；录入页等待写标签时执行写入，否则按碰一碰识别处理。 */
    private fun handleIntent(intent: Intent) {
        @Suppress("DEPRECATION")
        val tag: Tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG) ?: return
        if (!deviceAuthRepository.isPaired()) {
            screen = Screen.PAIRING
            return
        }
        if (entryViewModel.uiState.value.awaitingTagWrite) {
            writeTagAndBind(tag)
        } else {
            readTagAndRecognize(tag)
        }
    }

    /** 写标签：把标签自身 UID 写入 NDEF 并回读校验，成功后交给 ViewModel 绑定实物板。 */
    private fun writeTagAndBind(tag: Tag) {
        val uid = tagWriter.uidOf(tag)
        entryViewModel.onTagWritten(tagUid = uid, written = tagWriter.writeSelfUid(tag))
    }

    /** 碰一碰：读标签内 UID → 实时调云端 resolve；无 UID 的标签明确提示重新写入。 */
    private fun readTagAndRecognize(tag: Tag) {
        val uid = readTagText(tag)
        lastTagUid = uid
        screen = Screen.RECOGNITION
        recognitionViewModel.loadByTagUid(uid.orEmpty())
    }

    private fun readTagText(tag: Tag): String? {
        val ndef = Ndef.get(tag) ?: return null
        return try {
            ndef.connect()
            ndef.ndefMessage?.let(tagWriter::readFirstText)
        } catch (e: Exception) {
            null
        } finally {
            try { ndef.close() } catch (_: Exception) {}
        }
    }

    /** 拍照临时文件：应用缓存目录，FileProvider 授权系统相机写入，识别后由系统回收。 */
    private fun createImageFile(): Uri {
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}_${System.nanoTime()}.jpg")
        return FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    }

    /**
     * 压缩到 ≤8MB/张（后端 max-image-bytes）。
     * 先按长边 ≤2048px 降采样再解码，避免 1200 万像素原图直接解码 OOM；
     * 必须在后台线程调用（内部是 CPU/磁盘密集操作）。
     */
    private fun compressImage(uri: Uri): ByteArray = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            ByteArray(0)
        } else {
            var sample = 1
            val maxSide = 2048
            while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val source = contentResolver.openInputStream(uri)
                ?.use { BitmapFactory.decodeStream(it, null, options) }
            if (source == null) {
                ByteArray(0)
            } else {
                val maxBytes = 8 * 1024 * 1024
                var quality = 90
                var bytes: ByteArray
                do {
                    val out = ByteArrayOutputStream()
                    source.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    bytes = out.toByteArray()
                    quality -= 10
                } while (bytes.size > maxBytes && quality > 20)
                source.recycle()
                bytes
            }
        }
    } catch (e: Exception) {
        ByteArray(0)
    } finally {
        // 识别后删除临时文件，不长期留存药品照片（隐私最小化）
        try { contentResolver.delete(uri, null, null) } catch (_: Exception) {}
    }

    @Composable
    private fun AppNavigation() {
        val entryState by entryViewModel.uiState.collectAsStateWithLifecycle()
        val recognitionState by recognitionViewModel.uiState.collectAsStateWithLifecycle()
        val pairingState by pairingViewModel.uiState.collectAsStateWithLifecycle()

        // 拍照采集：系统相机写入应用缓存，回调压缩后追加到 ViewModel 的六面照片列表
        val photoUri = remember { mutableStateOf<Uri?>(null) }
        val takePhoto = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture(),
        ) { success ->
            val uri = photoUri.value
            if (success && uri != null) {
                // 解码/压缩放后台线程，主线程处理大图会卡顿甚至 OOM
                Thread {
                    val bytes = compressImage(uri)
                    runOnUiThread { entryViewModel.addCapturedImage(bytes) }
                }.start()
            }
            // 用户取消拍照：保持当前采集进度不变
        }
        val launchCamera: () -> Unit = {
            val file = createImageFile()
            photoUri.value = file
            takePhoto.launch(file)
        }
        // CAMERA 权限：Manifest 已声明，未授权直接调系统相机会抛 SecurityException 闪退，必须先请求
        val requestCamera = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            if (granted) launchCamera() else entryViewModel.onCameraPermissionDenied()
        }

        // 任一云端调用返回 401 → 令牌被吊销/解绑，立即回到配对页。
        LaunchedEffect(entryState.needsPairing, recognitionState.needsPairing) {
            if (entryState.needsPairing || recognitionState.needsPairing) {
                screen = Screen.PAIRING
            }
        }

        when (screen) {
            Screen.PAIRING -> PairingScreen(
                viewModel = pairingViewModel,
                deviceModel = Build.MODEL ?: "Android",
                onPaired = {
                    entryViewModel.clearPairingRequired()
                    recognitionViewModel.clearPairingRequired()
                    screen = Screen.HOME
                },
            )
            Screen.HOME -> HomeScreen(
                onEntry = { screen = Screen.ENTRY },
                onRecognize = { screen = Screen.RECOGNITION },
                onServerSettings = pairingViewModel::openServerSettings,
            )
            Screen.ENTRY -> EntryScreen(
                viewModel = entryViewModel,
                onBack = {
                    entryViewModel.cancelTagWrite()
                    entryViewModel.cancelCapture()
                    screen = Screen.HOME
                },
                onTakePhoto = {
                    if (ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        launchCamera()
                    } else {
                        requestCamera.launch(Manifest.permission.CAMERA)
                    }
                },
            )
            Screen.RECOGNITION -> RecognitionScreen(
                viewModel = recognitionViewModel,
                currentTagUid = { lastTagUid },
                onBack = {
                    recognitionViewModel.stopSpeech()
                    entryViewModel.cancelTagWrite()
                    screen = Screen.HOME
                },
            )
        }

        // 已配对后如果服务器 IP 变化，也能从首页直接改地址，不必清数据重装
        if (pairingState.editingServer) {
            ServerSettingsDialog(pairingViewModel)
        }
    }

    private enum class Screen { PAIRING, HOME, ENTRY, RECOGNITION }

    private companion object {
        const val KEY_SCREEN = "meditag_screen"
        const val KEY_TAG_UID = "meditag_last_tag_uid"
    }
}

@Composable
private fun HomeScreen(
    onEntry: () -> Unit,
    onRecognize: () -> Unit,
    onServerSettings: () -> Unit,
) {
    ElderlyScreen {
        Text("安心药盒", style = MaterialTheme.typography.titleLarge)
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = ElderlySizes.ContentMaxWidth),
            horizontalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing),
        ) {
            Button(
                onClick = onEntry,
                modifier = Modifier.weight(1f).height(ElderlySizes.ButtonHeight),
            ) { Text("录入药品", fontSize = ElderlySizes.BodyText) }
            Button(
                onClick = onRecognize,
                modifier = Modifier.weight(1f).height(ElderlySizes.ButtonHeight),
            ) { Text("识别药品", fontSize = ElderlySizes.BodyText) }
        }
        TextButton(onClick = onServerSettings) {
            Text("服务器设置", fontSize = ElderlySizes.BodyText)
        }
    }
}
