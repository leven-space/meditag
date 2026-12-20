package com.meditag.presentation

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.AiRecognitionRepository
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.RecognizeMedicine
import com.meditag.domain.usecase.RegisterMedicine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 返回主页时的状态清理守门测试。
 *
 * 用户从录入页点「返回主页」时，必须取消等待写标签状态——否则返回后碰一下 NFC，
 * MainActivity 仍会走写标签分支，把标签写坏。这是导航改动引入的真实风险点。
 */
class EntryViewModelTest {

    @Test
    fun `cancelTagWrite clears awaiting state so returning home cannot miswrite a tag`() {
        val fakeRepository = object : MedicineRepository {
            override suspend fun resolveByTagUid(uid: String): Medicine? = null
            override suspend fun register(medicine: Medicine): RegisteredMedicine = error("不应触发")
            override suspend fun bindTag(uid: String, packId: String) = error("不应触发")
        }
        val fakeAiRepository = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(images: List<ByteArray>) = error("不应触发")
            override suspend fun recognizeByCode(code: String) = error("不应触发")
        }
        val viewModel = EntryViewModel(
            registerMedicine = RegisterMedicine(fakeRepository),
            bindTag = BindTag(fakeRepository),
            recognizeMedicine = RecognizeMedicine(fakeAiRepository),
        )
        check(viewModel.uiState.value.awaitingTagWrite.not()) { "前置条件：初始不应等待写标签" }
        viewModel.startTagWrite()
        check(viewModel.uiState.value.awaitingTagWrite) { "前置条件：应进入等待写标签状态" }

        viewModel.cancelTagWrite()

        assertFalse("返回主页后不得继续等待写标签", viewModel.uiState.value.awaitingTagWrite)
        assertFalse("返回主页后不得处于绑定中", viewModel.uiState.value.bindingTag)
        assertNull("返回主页后应清除写标签提示", viewModel.uiState.value.tagWriteMessage)
        assertNull("返回主页后应清除写标签错误", viewModel.uiState.value.tagWriteError)
    }
}
