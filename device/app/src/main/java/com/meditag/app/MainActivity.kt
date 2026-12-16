package com.meditag.app

import android.app.PendingIntent
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.data.nfc.NfcTagWriter
import com.meditag.presentation.EntryScreen
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.RecognitionViewModel
import com.meditag.presentation.TapScreen
import com.meditag.presentation.theme.ElderlyTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * 认药流主界面（原型 v2）：默认「待碰页」，取消首页「录入/识别」选择题；
 * 建档降为角落备用入口。NFC 前台调度读到硬件 UID 后自动分流：
 * 已建档 → 播报；未建档 → 自动进建档；建档贴标签阶段 → 写入 UID 并回读校验。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val entryViewModel: EntryViewModel by viewModels()
    private val recognitionViewModel: RecognitionViewModel by viewModels()

    private val nfcTagWriter = NfcTagWriter()

    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null

    /** 当前页面（由 Compose 侧同步），用于决定碰一碰是「写标签」还是「反查」。 */
    private var currentScreen: Screen = Screen.TAP

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        setContent { ElderlyTheme { MeditagApp() } }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        nfcAdapter?.enableForegroundDispatch(this, pendingIntent, null, null)
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableForegroundDispatch(this)
    }

    /** 碰一碰：贴标签阶段 → 写入 UID 并回读；待碰页 → 按 UID 反查云端。 */
    private fun handleIntent(intent: Intent) {
        val tag: Tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG) ?: return
        if (currentScreen == Screen.ENTRY) {
            val entryState = entryViewModel.uiState.value
            val awaiting = entryState.awaitingPackIndex
            // 建档页只在「贴标签」阶段响应碰一碰，其余阶段忽略，避免打断录入
            if (entryState.step == EntryViewModel.Step.PACK_TAGS && awaiting != null) {
                val result = nfcTagWriter.write(tag)
                entryViewModel.onTagWritten(awaiting, result.uid, result.ok, result.message)
            }
            return
        }
        recognitionViewModel.onTagTapped(nfcTagWriter.uidOf(tag))
    }

    @Composable
    private fun MeditagApp() {
        var screen by remember { mutableStateOf(Screen.TAP) }
        val tapState by recognitionViewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(screen) {
            currentScreen = screen
        }

        // 一碰两自动分流：未建档的标签直接进建档页，并复用这张标签作为第 1 板
        LaunchedEffect(tapState) {
            val state = tapState
            if (state is RecognitionViewModel.TapState.NeedRegister) {
                entryViewModel.beginWithKnownTag(state.uid)
                recognitionViewModel.resetToIdle()
                screen = Screen.ENTRY
            }
        }

        when (screen) {
            Screen.TAP -> TapScreen(recognitionViewModel) { uid ->
                if (!uid.isNullOrBlank()) entryViewModel.beginWithKnownTag(uid)
                screen = Screen.ENTRY
            }

            Screen.ENTRY -> EntryScreen(entryViewModel) {
                entryViewModel.reset()
                recognitionViewModel.resetToIdle()
                screen = Screen.TAP
            }
        }
    }

    private enum class Screen { TAP, ENTRY }
}
