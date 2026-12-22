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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.meditag.app.camera.GalleryPhotoImporter
import com.meditag.app.camera.unified.UnifiedCaptureViewfinder
import com.meditag.app.reminder.ReminderNotifications
import com.meditag.data.nfc.NfcTagWriter
import com.meditag.data.scan.BarcodeScanner
import com.meditag.domain.assistant.AssistantDestination
import com.meditag.domain.model.AssistantPage
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.repository.ReminderScheduler
import com.meditag.presentation.AiSettingsDialog
import com.meditag.presentation.AiSettingsViewModel
import com.meditag.presentation.EntryScreen
import com.meditag.presentation.CameraMode
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.GeneralSettingsDialog
import com.meditag.presentation.GeneralSettingsViewModel
import com.meditag.presentation.HomeScreen
import com.meditag.presentation.InventoryScreen
import com.meditag.presentation.InventoryViewModel
import com.meditag.presentation.RecognitionScreen
import com.meditag.presentation.RecognitionViewModel
import com.meditag.presentation.assistant.AssistantOverlay
import com.meditag.presentation.assistant.AssistantScreenSnapshots
import com.meditag.presentation.assistant.AssistantViewModel
import com.meditag.presentation.components.GlobalAssistantBall
import com.meditag.presentation.theme.AppBackgroundBrush
import com.meditag.presentation.theme.ElderlyTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 设备端单机模式入口（不依赖后台，无需配对）：
 * - 首页三入口（录入药品 / 识别药品 / 我的药箱）+ 右上角「AI 设置」填写直连模型密钥；
 * - NFC 前台调度：录入页等待写标签时把自包含药品载荷写入标签并绑定本地档案；
 *   其余情况读标签文本（自包含载荷）→ 本地解析 / 档案反查 → 大字展示；
 * - 全局语音助手（[AssistantViewModel]）挂在根层级，四个页面均可唤起，感知当前页面/药品/库存并支持语音导航；
 * - 录入页的统一相机（AI 一体化采集 + 相机内扫码模式）由 app 层
 *   [com.meditag.app.camera.unified.UnifiedCaptureViewfinder] 注入到 EntryScreen 的 viewfinder 插槽。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val entryViewModel: EntryViewModel by viewModels()
    private val recognitionViewModel: RecognitionViewModel by viewModels()
    private val aiSettingsViewModel: AiSettingsViewModel by viewModels()
    private val generalSettingsViewModel: GeneralSettingsViewModel by viewModels()
    private val inventoryViewModel: InventoryViewModel by viewModels()
    private val assistantViewModel: AssistantViewModel by viewModels()
    private val tagWriter = NfcTagWriter()

    @Inject lateinit var barcodeScanner: BarcodeScanner

    // 提醒调度已迁移到 Hilt 装配的 AndroidReminderScheduler（设置页可配提醒时刻/开关）。
    @Inject lateinit var reminderScheduler: ReminderScheduler

    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null
    private var lastTagContent: String? = null
    private var lastTagUid: String? = null
    private var screen by mutableStateOf(Screen.HOME)

    /** 统一设置浮层（提醒/语音 + AI 下钻）的显隐；NFC 碰一碰时自动关闭。 */
    private var showGeneralSettings by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 拒绝也不阻塞使用，仅关闭本地过期提醒 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 固定横屏药箱：允许内容延伸到左侧挖孔区，避免系统保留 130px 黑边；
        // 可交互内容仍由 ElderlyScreen/HealthOverlayPanel 的 displayCutout inset 避让。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        // 单机模式无需配对：首次启动直接进首页；横屏重建回到上次所在页面
        screen = restoreScreen(savedInstanceState)
        lastTagContent = savedInstanceState?.getString(KEY_TAG_CONTENT)
        lastTagUid = savedInstanceState?.getString(KEY_TAG_UID)
        ReminderNotifications.ensureChannel(this)
        reminderScheduler.reschedule()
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
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppBackgroundBrush),
                    color = Color.Transparent,
                ) {
                    var assistantOpen by rememberSaveable { mutableStateOf(false) }
                    Box(modifier = Modifier.fillMaxSize()) {
                        AppNavigation()
                        AssistantHost(
                            open = assistantOpen,
                            onOpenChange = { assistantOpen = it },
                        )
                    }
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
        // 退后台/熄屏立即释放助手麦克风与 WebSocket，避免后台占用录音。
        assistantViewModel.stopSession()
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
            navigateTo(AssistantDestination.INVENTORY)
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

    /** 碰一碰：读取标签内文本（新版自包含载荷）+ 标签硬件 UID → 本地解析与档案定位 → 大字展示。 */
    private fun readTagAndRecognize(tag: Tag) {
        val raw = tagWriter.readNdefText(tag)
        val uid = tagWriter.uidOf(tag)
        lastTagContent = raw
        lastTagUid = uid
        aiSettingsViewModel.dismiss()
        showGeneralSettings = false
        screen = Screen.RECOGNITION
        recognitionViewModel.loadByTagContent(raw.orEmpty(), uid)
    }

    /**
     * 统一页面导航（含全局助手语音导航）：先执行离开当前页面的副作用清理（取消采集/写标签等待/详情态），
     * 再切到目标页；进入首页/药箱时刷新库存摘要。
     */
    private fun navigateTo(destination: AssistantDestination) {
        when (screen) {
            Screen.ENTRY -> {
                entryViewModel.cancelTagWrite()
                entryViewModel.cancelCapture()
            }
            Screen.RECOGNITION -> entryViewModel.cancelTagWrite()
            Screen.INVENTORY -> inventoryViewModel.closeDetail()
            Screen.HOME -> Unit
        }
        screen = when (destination) {
            AssistantDestination.HOME -> Screen.HOME
            AssistantDestination.ENTRY -> Screen.ENTRY
            AssistantDestination.RECOGNITION -> Screen.RECOGNITION
            AssistantDestination.INVENTORY -> Screen.INVENTORY
        }
        if (destination == AssistantDestination.HOME || destination == AssistantDestination.INVENTORY) {
            inventoryViewModel.refresh()
        }
    }

    private fun Screen.toAssistantPage(): AssistantPage = when (this) {
        Screen.HOME -> AssistantPage.HOME
        Screen.ENTRY -> AssistantPage.ENTRY
        Screen.RECOGNITION -> AssistantPage.RECOGNITION
        Screen.INVENTORY -> AssistantPage.INVENTORY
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
                onInventory = { navigateTo(AssistantDestination.INVENTORY) },
                onOpenSettings = { showGeneralSettings = true },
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
                viewfinder = { modifier, state, vm ->
                    UnifiedCaptureViewfinder(
                        modifier = modifier,
                        state = state,
                        viewModel = vm,
                        scanner = barcodeScanner,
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
                                        face = MedicineFace.GUIDED_FACES[index],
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
            )
            Screen.RECOGNITION -> RecognitionScreen(
                viewModel = recognitionViewModel,
                currentTagContent = { lastTagContent },
                currentTagUid = { lastTagUid },
                onBack = {
                    entryViewModel.cancelTagWrite()
                    screen = Screen.HOME
                },
                onRegisterAndWrite = {
                    // 空白/外来标签分流：保存成功后自动进入写第一板等待态（EntryViewModel 内武装）
                    entryViewModel.armWriteAfterSave()
                    screen = Screen.ENTRY
                },
                onRewriteTag = { drugId, packId, boardId ->
                    // 档案不一致分流：带药板上下文跳药箱，库存加载完成后自动打开详情并武装重写
                    inventoryViewModel.startExternalBoardWrite(drugId, packId, boardId)
                    screen = Screen.INVENTORY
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

        if (showGeneralSettings) {
            GeneralSettingsDialog(
                viewModel = generalSettingsViewModel,
                onDismiss = { showGeneralSettings = false },
                onOpenAiSettings = {
                    // 下钻 AI 设置：先关通用浮层，AI 保存/取消后直接回到主页
                    showGeneralSettings = false
                    aiSettingsViewModel.open()
                },
            )
        }

        if (aiState.editing) {
            AiSettingsDialog(aiSettingsViewModel)
        }
    }

    /**
     * 全局助手挂载点：推送最新页面快照、收集语音导航事件、渲染悬浮球与面板。
     * 视频采集全屏态与扫码全屏态隐藏悬浮球并收起面板，避免遮挡相机按钮、与采集语音/相机流程互相干扰。
     */
    @Composable
    private fun BoxScope.AssistantHost(open: Boolean, onOpenChange: (Boolean) -> Unit) {
        val assistantState by assistantViewModel.uiState.collectAsStateWithLifecycle()
        val entryState by entryViewModel.uiState.collectAsStateWithLifecycle()
        val recognitionState by recognitionViewModel.uiState.collectAsStateWithLifecycle()
        val inventoryState by inventoryViewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(screen, entryState, recognitionState, inventoryState) {
            assistantViewModel.updateSnapshots(
                AssistantScreenSnapshots(
                    page = screen.toAssistantPage(),
                    entry = entryState,
                    recognition = recognitionState,
                    inventory = inventoryState,
                ),
            )
        }

        LaunchedEffect(Unit) {
            assistantViewModel.navigationEvents.collect { destination ->
                navigateTo(destination)
                // 切页清理（可能停止采集语音）完成后再播确认语，避免被 voiceGuide.stop 掐断。
                assistantViewModel.confirmNavigation(destination)
            }
        }

        val cameraFocused = entryState.captureMode || entryState.cameraMode == CameraMode.SCAN
        LaunchedEffect(cameraFocused) {
            if (cameraFocused && open) {
                assistantViewModel.stopSession()
                onOpenChange(false)
            }
        }

        if (!cameraFocused) {
            GlobalAssistantBall(
                onClick = { onOpenChange(true) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 16.dp),
            )
        }

        if (open) {
            AssistantOverlay(
                state = assistantState,
                onStart = assistantViewModel::startSession,
                onClose = {
                    onOpenChange(false)
                    assistantViewModel.stopSession()
                },
                onPrimaryAction = assistantViewModel::primaryAction,
                onMicPermissionDenied = assistantViewModel::onMicPermissionDenied,
            )
        }
    }

    private enum class Screen { HOME, ENTRY, RECOGNITION, INVENTORY }

    private companion object {
        const val KEY_SCREEN = "meditag_screen"
        const val KEY_TAG_CONTENT = "meditag_last_tag_content"
        const val KEY_TAG_UID = "meditag_last_tag_uid"
    }
}
