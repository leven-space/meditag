package com.meditag.app

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.meditag.app.camera.AutoCaptureViewfinder
import com.meditag.app.camera.BarcodeScanViewfinder
import com.meditag.app.camera.GalleryPhotoImporter
import com.meditag.app.reminder.ExpiryReminderScheduler
import com.meditag.app.reminder.ReminderNotifications
import com.meditag.data.nfc.NfcTagWriter
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.model.MedicineFace
import com.meditag.presentation.AiSettingsDialog
import com.meditag.presentation.AiSettingsViewModel
import com.meditag.presentation.EntryScreen
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.HomeScreen
import com.meditag.presentation.InventoryScreen
import com.meditag.presentation.InventoryViewModel
import com.meditag.presentation.RecognitionScreen
import com.meditag.presentation.RecognitionViewModel
import com.meditag.presentation.theme.ElderlyTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 设备端单机模式入口（不依赖后台，无需配对）：
 * - 首页两入口（录入药品 / 识别药品）并排 + 右上角「AI 设置」填写直连模型密钥；
 * - NFC 前台调度：录入页等待写标签时把自包含药品载荷写入标签并绑定本地档案；
 *   其余情况读标签文本（自包含载荷或历史 UID）→ 本地解析 / 档案反查 → 自动语音播报；
 * - 录入页的实时取景自动拍照由 app 层 [AutoCaptureViewfinder] 注入到 EntryScreen 的 viewfinder 插槽。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val entryViewModel: EntryViewModel by viewModels()
    private val recognitionViewModel: RecognitionViewModel by viewModels()
    private val aiSettingsViewModel: AiSettingsViewModel by viewModels()
    private val inventoryViewModel: InventoryViewModel by viewModels()
    private val tagWriter = NfcTagWriter()

    @Inject lateinit var barcodeScanner: BarcodeScanner

    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null
    private var lastTagContent: String? = null
    private var lastTagUid: String? = null
    private var screen by mutableStateOf(Screen.HOME)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 拒绝也不阻塞使用，仅关闭本地过期提醒 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 单机模式无需配对：首次启动直接进首页；横屏重建回到上次所在页面
        screen = restoreScreen(savedInstanceState)
        lastTagContent = savedInstanceState?.getString(KEY_TAG_CONTENT)
        lastTagUid = savedInstanceState?.getString(KEY_TAG_UID)
        ReminderNotifications.ensureChannel(this)
        ExpiryReminderScheduler.schedule(this)
        requestNotificationPermissionIfNeeded()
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
        outState.putString(KEY_TAG_CONTENT, lastTagContent)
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

    private fun restoreScreen(state: Bundle?): Screen {
        val name = state?.getString(KEY_SCREEN) ?: return Screen.HOME
        return Screen.entries.firstOrNull { it.name == name } ?: Screen.HOME
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** 通知点击直达药箱；NFC 事件分流：录入页/药箱详情等待写标签时执行写入并绑定，否则按碰一碰识别处理。 */
    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra(ReminderNotifications.EXTRA_OPEN_INVENTORY, false)) {
            intent.removeExtra(ReminderNotifications.EXTRA_OPEN_INVENTORY)
            screen = Screen.INVENTORY
        }
        @Suppress("DEPRECATION")
        val tag: Tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG) ?: return
        when {
            entryViewModel.uiState.value.awaitingTagWrite -> writeTagAndBind(tag)
            inventoryViewModel.uiState.value.awaitingTagWrite -> writeTagAndBindInventory(tag)
            else -> readTagAndRecognize(tag)
        }
    }

    /** 药箱详情补写/重写标签：写入当前药板的自包含载荷（含板号）并绑定到该药板。 */
    private fun writeTagAndBindInventory(tag: Tag) {
        val uid = tagWriter.uidOf(tag)
        val payload = inventoryViewModel.buildTagPayload()
        if (payload == null) {
            inventoryViewModel.onTagWritten(
                tagUid = uid,
                written = false,
                failureReason = "药品信息不完整，请检查药名后重试",
            )
            return
        }
        when (val outcome = tagWriter.writePayload(tag, payload)) {
            NfcTagWriter.NfcWriteOutcome.Ok ->
                inventoryViewModel.onTagWritten(tagUid = uid, written = true)
            is NfcTagWriter.NfcWriteOutcome.Failed ->
                inventoryViewModel.onTagWritten(tagUid = uid, written = false, failureReason = outcome.message)
        }
    }

    /** 写标签：把当前药板编码成自包含载荷（含板号）按容量写入 NDEF 并回读校验，成功后绑定该药板。 */
    private fun writeTagAndBind(tag: Tag) {
        val uid = tagWriter.uidOf(tag)
        val payload = entryViewModel.buildTagPayload()
        if (payload == null) {
            entryViewModel.onTagWritten(
                tagUid = uid,
                written = false,
                failureReason = "药品信息不完整，请检查药名后重试",
            )
            return
        }
        when (val outcome = tagWriter.writePayload(tag, payload)) {
            NfcTagWriter.NfcWriteOutcome.Ok ->
                entryViewModel.onTagWritten(tagUid = uid, written = true)
            is NfcTagWriter.NfcWriteOutcome.Failed ->
                entryViewModel.onTagWritten(tagUid = uid, written = false, failureReason = outcome.message)
        }
    }

    /** 碰一碰：读取标签内文本（新版自包含载荷）+ 标签硬件 UID → 本地解析与档案定位 + 系统 TTS 播报。 */
    private fun readTagAndRecognize(tag: Tag) {
        val raw = tagWriter.readNdefText(tag)
        val uid = tagWriter.uidOf(tag)
        lastTagContent = raw
        lastTagUid = uid
        aiSettingsViewModel.dismiss()
        screen = Screen.RECOGNITION
        recognitionViewModel.loadByTagContent(raw.orEmpty(), uid)
    }

    @Composable
    private fun AppNavigation() {
        val aiState by aiSettingsViewModel.uiState.collectAsStateWithLifecycle()
        val inventoryState by inventoryViewModel.uiState.collectAsStateWithLifecycle()

        // 回到首页或进入药箱时重新读本地档案，录入/绑定标签后摘要即时更新
        LaunchedEffect(screen) {
            if (screen == Screen.HOME || screen == Screen.INVENTORY) {
                inventoryViewModel.refresh()
            }
        }

        when (screen) {
            Screen.HOME -> HomeScreen(
                onEntry = { screen = Screen.ENTRY },
                onRecognize = { screen = Screen.RECOGNITION },
                onInventory = { screen = Screen.INVENTORY },
                onOpenSettings = aiSettingsViewModel::open,
                aiConfigured = aiState.configured,
                inventorySummary = inventoryState.summary,
            )
            Screen.ENTRY -> EntryScreen(
                viewModel = entryViewModel,
                onBack = {
                    entryViewModel.cancelTagWrite()
                    entryViewModel.cancelCapture()
                    screen = Screen.HOME
                },
                viewfinder = { modifier, state, viewModel ->
                    AutoCaptureViewfinder(
                        modifier = modifier,
                        state = state,
                        viewModel = viewModel,
                        showTorchButton = state.captureMode,
                    )
                },
                onImportPhotos = { uris ->
                    // 解码/旋转/压缩多张相册图可能耗时数百毫秒，放 IO 线程避免卡顿
                    lifecycleScope.launch {
                        val photos = withContext(Dispatchers.IO) {
                            uris.mapNotNull { uri -> GalleryPhotoImporter.import(this@MainActivity, uri) }
                                .take(EntryViewModel.MAX_CAPTURE_IMAGES)
                                .mapIndexed { index, photo ->
                                    EntryViewModel.CapturedPhoto(
                                        face = MedicineFace.entries[index],
                                        bytes = photo.jpeg,
                                    )
                                }
                        }
                        if (photos.isEmpty()) {
                            entryViewModel.onPhotosImportFailed()
                        } else {
                            entryViewModel.onPhotosImported(photos)
                        }
                    }
                },
                scanViewfinder = { modifier, onFound, onUnavailable ->
                    BarcodeScanViewfinder(
                        scanner = barcodeScanner,
                        onCodeFound = onFound,
                        onUnavailable = onUnavailable,
                        modifier = modifier,
                    )
                },
            )
            Screen.RECOGNITION -> RecognitionScreen(
                viewModel = recognitionViewModel,
                currentTagContent = { lastTagContent },
                currentTagUid = { lastTagUid },
                onBack = {
                    recognitionViewModel.stopSpeech()
                    entryViewModel.cancelTagWrite()
                    screen = Screen.HOME
                },
            )
            Screen.INVENTORY -> InventoryScreen(
                viewModel = inventoryViewModel,
                onBack = {
                    inventoryViewModel.closeDetail()
                    screen = Screen.HOME
                },
                onEntry = {
                    inventoryViewModel.closeDetail()
                    screen = Screen.ENTRY
                },
            )
        }

        if (aiState.editing) {
            AiSettingsDialog(aiSettingsViewModel)
        }
    }

    private enum class Screen { HOME, ENTRY, RECOGNITION, INVENTORY }

    private companion object {
        const val KEY_SCREEN = "meditag_screen"
        const val KEY_TAG_CONTENT = "meditag_last_tag_content"
        const val KEY_TAG_UID = "meditag_last_tag_uid"
    }
}
