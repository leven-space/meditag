package com.meditag.presentation

import com.meditag.domain.config.AiSettings
import com.meditag.domain.repository.AiSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSettingsViewModelTest {

    @Test
    fun `initial state reflects stored settings`() {
        val repository = FakeRepository(AiSettings(apiKey = "sk-1", baseUrl = "https://a.example/v1", model = "m1"))

        val state = AiSettingsViewModel(repository).uiState.value

        assertTrue(state.configured)
        assertFalse(state.editing)
        assertEquals("sk-1", state.apiKey)
        assertEquals("https://a.example/v1", state.baseUrl)
        assertEquals("m1", state.model)
    }

    @Test
    fun `open loads drafts and close keeps saved state`() {
        val repository = FakeRepository(AiSettings())
        val viewModel = AiSettingsViewModel(repository)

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
        val viewModel = AiSettingsViewModel(repository)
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
        val viewModel = AiSettingsViewModel(repository)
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
        val viewModel = AiSettingsViewModel(repository)
        viewModel.open()
        viewModel.onApiKeyChange("sk-1")
        viewModel.onBaseUrlChange("https://a.example/v1")
        viewModel.onModelChange("  ")

        viewModel.save()

        assertEquals("请填写模型名称，例如 qwen-vl-max", viewModel.uiState.value.error)
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun `valid settings are normalized saved and mark configured`() {
        val repository = FakeRepository()
        val viewModel = AiSettingsViewModel(repository)
        viewModel.open()
        viewModel.onApiKeyChange("  sk-1 ")
        viewModel.onBaseUrlChange(" https://a.example/v1/ ")
        viewModel.onModelChange(" qwen-vl-max ")

        viewModel.save()

        val state = viewModel.uiState.value
        assertFalse(state.editing)
        assertTrue(state.configured)
        assertNull(state.error)
        assertEquals(1, repository.saveCalls)
        assertEquals(
            AiSettings(apiKey = "sk-1", baseUrl = "https://a.example/v1", model = "qwen-vl-max"),
            repository.saved,
        )
        assertEquals("https://a.example/v1", state.baseUrl)
    }

    @Test
    fun `editing a field clears previous error`() {
        val viewModel = AiSettingsViewModel(FakeRepository())
        viewModel.open()
        viewModel.save()
        assertTrue(viewModel.uiState.value.error != null)

        viewModel.onApiKeyChange("sk-1")

        assertNull(viewModel.uiState.value.error)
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
}
