package com.meditag.presentation

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 录入页状态机守门测试（纯 JVM，不触发协程）：
 * 1. 返回主页时清理等待写标签状态（防 NFC 误写）；
 * 2. 六面拍照采集：最多 6 张、空照片拒绝、清空/取消复位、未拍照片不可识别。
 */
class EntryViewModelTest {

    @Test
    fun `cancelTagWrite clears awaiting state so returning home cannot miswrite a tag`() {
        val viewModel = createViewModel()
        viewModel.startTagWrite()
        check(viewModel.uiState.value.awaitingTagWrite) { "前置条件：应进入等待写标签状态" }

        viewModel.cancelTagWrite()

        assertFalse("返回主页后不得继续等待写标签", viewModel.uiState.value.awaitingTagWrite)
        assertFalse("返回主页后不得处于绑定中", viewModel.uiState.value.bindingTag)
        assertNull("返回主页后应清除写标签提示", viewModel.uiState.value.tagWriteMessage)
        assertNull("返回主页后应清除写标签错误", viewModel.uiState.value.tagWriteError)
    }

    @Test
    fun `capture collects up to six faces and ignores empty photos`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        assertTrue("点 AI 识别后应进入采集态", viewModel.uiState.value.captureMode)

        viewModel.addCapturedImage(ByteArray(0))
        assertEquals("空照片不能计数", 0, viewModel.uiState.value.capturedImages.size)

        repeat(6) { viewModel.addCapturedImage(byteArrayOf(it.toByte())) }
        viewModel.addCapturedImage(byteArrayOf(99))
        assertEquals("最多保留 6 面照片", 6, viewModel.uiState.value.capturedImages.size)
        assertEquals("已拍满 6 面", "已拍 6 / 6 面，可以开始识别", viewModel.uiState.value.captureHint)
    }

    @Test
    fun `clearCapturedImages resets count while staying in capture mode`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.addCapturedImage(byteArrayOf(1))

        viewModel.clearCapturedImages()

        assertTrue("清空重拍后仍处于采集态", viewModel.uiState.value.captureMode)
        assertEquals(0, viewModel.uiState.value.capturedImages.size)
        assertEquals("清空后提示从第 1 面重新拍", "请重新拍药盒的第 1 面（共 6 面）", viewModel.uiState.value.captureHint)
    }

    @Test
    fun `cancelCapture exits capture mode and clears photos`() {
        val viewModel = createViewModel()
        viewModel.startCapture()
        viewModel.addCapturedImage(byteArrayOf(1))

        viewModel.cancelCapture()

        assertFalse("取消后退出采集态", viewModel.uiState.value.captureMode)
        assertEquals(0, viewModel.uiState.value.capturedImages.size)
    }

    @Test
    fun `recognizeCaptured without photos sets an error instead of calling cloud`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.recognizeCaptured()

        assertEquals("请先拍至少 1 面照片", viewModel.uiState.value.error)
        assertFalse("没有照片时不得发起识别", viewModel.uiState.value.recognizing)
    }

    @Test
    fun `camera permission denial surfaces a readable error`() {
        val viewModel = createViewModel()
        viewModel.startCapture()

        viewModel.onCameraPermissionDenied()

        assertTrue(
            "权限被拒要有大字提示",
            viewModel.uiState.value.error?.contains("相机权限") == true,
        )
    }

    private fun createViewModel(): EntryViewModel {
        val fakeMedicineRepository = object : MedicineRepository {
            override suspend fun resolveByTagUid(uid: String): Medicine? = null
            override suspend fun register(medicine: Medicine): RegisteredMedicine = error("不应触发")
            override suspend fun bindTag(uid: String, packId: String) = error("不应触发")
        }
        val fakeAiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(images: List<ByteArray>): MedicineCandidate =
                error("不应触发")
            override suspend fun recognizeByCode(code: String): MedicineCandidate = error("不应触发")
        }
        return EntryViewModel(
            registerMedicine = RegisterMedicine(fakeMedicineRepository),
            bindTag = BindTag(fakeMedicineRepository),
            recognizeMedicine = RecognizeMedicine(fakeAiRepository),
        )
    }
}
