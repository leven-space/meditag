package com.meditag.presentation

import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.AiConnectionTest
import com.meditag.domain.model.AiModelInfo
import com.meditag.domain.repository.AiDiagnosticsException
import com.meditag.domain.repository.AiDiagnosticsRepository
import com.meditag.domain.repository.AiSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiSettingsViewModelTest {

    private lateinit var diagnostics: FakeDiagnostics

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        diagnostics = FakeDiagnostics()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state reflects stored settings including generation parameters`() {
        val repository = FakeRepository(
            AiSettings(apiKey = "sk-1", baseUrl = "https://a.example/v1", model = "m1", temperature = 0.7f, maxTokens = 4096),
        )

        val state = AiSettingsViewModel(repository, diagnostics).uiState.value

        assertTrue(state.configured)
        assertFalse(state.editing)
        assertEquals("sk-1", state.apiKey)
        assertEquals("https://a.example/v1", state.baseUrl)
        assertEquals("m1", state.model)
        assertEquals("0.7", state.temperature)
        assertEquals("4096", state.maxTokens)
    }

    @Test
    fun `thinking toggle defaults on and persists on save`() {
        val repository = FakeRepository(
            AiSettings(apiKey = "sk-1", baseUrl = "https://a.example/v1", model = "qwen4-max"),
        )
        val viewModel = AiSettingsViewModel(repository, FakeDiagnostics())

        assertEquals(true, viewModel.uiState.value.enableThinking)
        viewModel.open()
        viewModel.onThinkingToggle(false)
        assertEquals(false, viewModel.uiState.value.enableThinking)
        viewModel.save()

        assertEquals(false, repository.saved!!.enableThinking)
    }

    @Test
    fun `default draft params are zero temperature and 32768 tokens`() {
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()

        assertEquals("0", viewModel.uiState.value.temperature)
        assertEquals("32768", viewModel.uiState.value.maxTokens)
    }

    @Test
    fun `open loads drafts and close keeps saved state`() {
        val repository = FakeRepository(AiSettings())
        val viewModel = AiSettingsViewModel(repository, diagnostics)

        viewModel.open()
        assertTrue(viewModel.uiState.value.editing)
        assertFalse(viewModel.uiState.value.configured)

        viewModel.onApiKeyChange("sk-draft")
        viewModel.dismiss()

        val state = viewModel.uiState.value
        assertFalse(state.editing)
        assertNull(state.error)
        assertFalse("取消不保存草稿", state.configured)
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun `blank api key is rejected with readable message`() {
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository, diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("   ")

        viewModel.save()

        val state = viewModel.uiState.value
        assertTrue(state.editing)
        assertEquals("请填写 AI 密钥（API Key）", state.error)
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun `invalid base url is rejected before saving`() {
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository, diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onBaseUrlChange("ftp://bad")

        viewModel.save()

        val state = viewModel.uiState.value
        assertTrue(state.editing)
        assertTrue(state.error.orEmpty().contains("接口地址需以"))
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun `blank model name is rejected`() {
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository, diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onBaseUrlChange("https://a.example/v1")
        viewModel.onModelChange("  ")

        viewModel.save()

        assertEquals("请填写模型名称，例如 qwen4-max", viewModel.uiState.value.error)
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun `temperature and max tokens are range checked`() {
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository, diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onBaseUrlChange("https://a.example/v1")
        viewModel.onModelChange("qwen-vl-max")

        viewModel.onTemperatureChange("2.5")
        viewModel.save()
        assertTrue(viewModel.uiState.value.error.orEmpty().contains("温度需为 0 到 2"))

        viewModel.onTemperatureChange("abc")
        viewModel.save()
        assertTrue(viewModel.uiState.value.error.orEmpty().contains("温度需为 0 到 2"))

        viewModel.onTemperatureChange("0.3")
        viewModel.onMaxTokensChange("0")
        viewModel.save()
        assertTrue(viewModel.uiState.value.error.orEmpty().contains("最大输出需为 1 到 262144"))

        viewModel.onMaxTokensChange("999999")
        viewModel.save()
        assertTrue(viewModel.uiState.value.error.orEmpty().contains("最大输出需为 1 到 262144"))

        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun `valid settings are normalized saved and mark configured`() {
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository, diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("  sk-1 ")
        viewModel.onBaseUrlChange(" https://a.example/v1/ ")
        viewModel.onModelChange(" qwen-vl-max ")
        viewModel.onTemperatureChange(" 0.4 ")
        viewModel.onMaxTokensChange(" 2048 ")

        viewModel.save()

        val state = viewModel.uiState.value
        assertFalse(state.editing)
        assertTrue(state.configured)
        assertNull(state.error)
        assertEquals(1, repository.saveCalls)
        assertEquals(
            AiSettings(apiKey = "sk-1", baseUrl = "https://a.example/v1", model = "qwen-vl-max", temperature = 0.4f, maxTokens = 2048),
            repository.saved,
        )
        assertEquals("https://a.example/v1", state.baseUrl)
        assertEquals("0.4", state.temperature)
        assertEquals("2048", state.maxTokens)
    }

    @Test
    fun `editing a field clears previous error`() {
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()
        viewModel.save()
        assertNotNull(viewModel.uiState.value.error)

        viewModel.onApiKeyChange("sk-1")

        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun `fetch models without key reports error and skips network`() {
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()

        viewModel.fetchModels()

        assertEquals("请填写 AI 密钥（API Key）", viewModel.uiState.value.error)
        assertEquals(0, diagnostics.listCalls)
        assertFalse(viewModel.uiState.value.loadingModels)
    }

    @Test
    fun `fetch models stores list and selection fills model draft`() {
        val models = listOf(
            AiModelInfo(id = "qwen-vl-max", supportsVision = true, contextWindow = 131072, maxOutputTokens = 8192),
            AiModelInfo(id = "qwen3-max", supportsReasoning = true),
        )
        diagnostics.models = models
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onModelChange("")

        viewModel.fetchModels()

        val fetched = viewModel.uiState.value
        assertEquals(models, fetched.models)
        assertFalse(fetched.loadingModels)
        assertNull(fetched.modelsError)
        assertNull("当前模型不在列表时不显示参数摘要", fetched.selectedModelInfo)

        viewModel.selectModel("qwen-vl-max")

        val selected = viewModel.uiState.value
        assertEquals("qwen-vl-max", selected.model)
        assertEquals("qwen-vl-max", selected.selectedModelInfo?.id)
        assertEquals(131072, selected.selectedModelInfo?.contextWindow)
    }

    @Test
    fun `fetch models failure surfaces readable message on model panel`() {
        diagnostics.listError = AiDiagnosticsException("AI 密钥无效，请到设置里检查")
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-bad")

        viewModel.fetchModels()

        val state = viewModel.uiState.value
        assertFalse(state.loadingModels)
        assertEquals("AI 密钥无效，请到设置里检查", state.modelsError)
        assertTrue(state.models.isEmpty())
    }

    @Test
    fun `test connection validates drafts before network`() {
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onTemperatureChange("9")

        viewModel.testConnection()

        assertEquals(0, diagnostics.testCalls)
        assertTrue(viewModel.uiState.value.error.orEmpty().contains("温度需为 0 到 2"))
    }

    @Test
    fun `test connection success exposes latency and reply`() {
        diagnostics.testResult = AiConnectionTest(true, 820L, "qwen-vl-max", "OK", "连接成功")
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository, diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onTemperatureChange("0.2")
        viewModel.onMaxTokensChange("800")

        viewModel.testConnection()

        val state = viewModel.uiState.value
        assertFalse(state.testing)
        assertEquals(1, diagnostics.testCalls)
        assertEquals(
            AiSettings(apiKey = "sk-1", baseUrl = AiSettings.DEFAULT_BASE_URL, model = AiSettings.DEFAULT_MODEL, temperature = 0.2f, maxTokens = 800),
            diagnostics.lastTestSettings,
        )
        assertTrue(state.testResult?.success == true)
        assertEquals(820L, state.testResult?.latencyMs)
        assertEquals("OK", state.testResult?.reply)
        assertEquals("测试不要求先保存", 0, repository.saveCalls)
    }

    @Test
    fun `test connection failure is reported without throwing`() {
        diagnostics.testResult = AiConnectionTest(false, 120L, "qwen-vl-max", null, "AI 密钥无效，请到设置里检查")
        val viewModel = AiSettingsViewModel(FakeRepository(AiSettings(apiKey = "sk-bad")), diagnostics)
        viewModel.open()

        viewModel.testConnection()

        val state = viewModel.uiState.value
        assertFalse(state.testing)
        assertFalse(state.testResult?.success ?: true)
        assertEquals("AI 密钥无效，请到设置里检查", state.testResult?.message)
    }

    @Test
    fun `changing key or base url invalidates fetched models and test result`() {
        diagnostics.models = listOf(AiModelInfo(id = "qwen-vl-max"))
        diagnostics.testResult = AiConnectionTest(true, 100L, "qwen-vl-max", "OK", "连接成功")
        val viewModel = AiSettingsViewModel(FakeRepository(), diagnostics)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.fetchModels()
        viewModel.testConnection()
        assertTrue(viewModel.uiState.value.models.isNotEmpty())
        assertNotNull(viewModel.uiState.value.testResult)

        viewModel.onBaseUrlChange("https://b.example/v1")

        assertTrue(viewModel.uiState.value.models.isEmpty())
        assertNull(viewModel.uiState.value.testResult)
        assertNull(viewModel.uiState.value.modelsError)
    }

    private class FakeRepository(initial: AiSettings = AiSettings()) : AiSettingsRepository {
        var saved: AiSettings? = null
        var saveCalls = 0
        private var current = initial

        override fun load(): AiSettings = current

        override fun save(settings: AiSettings): AiSettings {
            saveCalls += 1
            val normalized = settings.trimmed()
            saved = normalized
            current = normalized
            return normalized
        }
    }

    private class FakeDiagnostics : AiDiagnosticsRepository {
        var models: List<AiModelInfo> = emptyList()
        var listError: AiDiagnosticsException? = null
        var testResult: AiConnectionTest? = null
        var listCalls = 0
        var testCalls = 0
        var lastTestSettings: AiSettings? = null

        override suspend fun listModels(settings: AiSettings): List<AiModelInfo> {
            listCalls += 1
            listError?.let { throw it }
            return models
        }

        override suspend fun testConnection(settings: AiSettings): AiConnectionTest {
            testCalls += 1
            lastTestSettings = settings
            return testResult ?: AiConnectionTest(false, 0L, settings.model, null, "未配置测试桩")
        }
    }
}
