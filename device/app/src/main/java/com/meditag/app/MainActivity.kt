package com.meditag.app

import android.app.PendingIntent
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.data.nfc.NfcTagWriter
import com.meditag.presentation.EntryScreen
import com.meditag.presentation.EntryViewModel
import com.meditag.presentation.RecognitionScreen
import com.meditag.presentation.RecognitionViewModel
import com.meditag.presentation.theme.ElderlySizes
import com.meditag.presentation.theme.ElderlyTheme
import dagger.hilt.android.AndroidEntryPoint

/** 首页：适老化两入口（录入药品 / 识别药品），大按钮 ≥64dp。碰一碰走 NFC 前台调度。 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val entryViewModel: EntryViewModel by viewModels()
    private val recognitionViewModel: RecognitionViewModel by viewModels()

    private var nfcAdapter: NfcAdapter? = null
    private var pendingIntent: PendingIntent? = null
    private var lastTagId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        setContent { ElderlyTheme { AppNavigation() } }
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

    /** 碰一碰：从 NDEF 首条文本记录读出药品 ID，交给识别页实时查云端。 */
    private fun handleIntent(intent: Intent) {
        val tag: Tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG) ?: return
        val ndef = Ndef.get(tag) ?: return
        val id = try {
            ndef.connect()
            ndef.ndefMessage?.let { NfcTagWriter().readFirstText(it) }
        } catch (e: Exception) {
            null
        } finally {
            try { ndef.close() } catch (_: Exception) {}
        }
        if (!id.isNullOrBlank()) {
            lastTagId = id
            recognitionViewModel.loadByNfc(id)
        }
    }

    @Composable
    private fun AppNavigation() {
        var screen by remember { mutableStateOf(Screen.HOME) }
        when (screen) {
            Screen.HOME -> HomeScreen(
                onEntry = { screen = Screen.ENTRY },
                onRecognize = { screen = Screen.RECOGNITION },
            )
            Screen.ENTRY -> EntryScreen(entryViewModel)
            Screen.RECOGNITION -> RecognitionScreen(recognitionViewModel) { lastTagId }
        }
    }

    private enum class Screen { HOME, ENTRY, RECOGNITION }
}

@Composable
private fun HomeScreen(onEntry: () -> Unit, onRecognize: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(ElderlySizes.Padding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ElderlySizes.Spacing, Alignment.CenterVertically),
    ) {
        Text("安心药盒", style = MaterialTheme.typography.titleLarge)
        Button(
            onClick = onEntry,
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        ) { Text("录入药品", fontSize = ElderlySizes.BodyText) }
        Button(
            onClick = onRecognize,
            modifier = Modifier.fillMaxWidth().height(ElderlySizes.ButtonHeight),
        ) { Text("识别药品", fontSize = ElderlySizes.BodyText) }
    }
}
