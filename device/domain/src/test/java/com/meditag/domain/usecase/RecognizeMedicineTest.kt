package com.meditag.domain.usecase

import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.repository.AiRecognitionException
import com.meditag.domain.repository.AiRecognitionRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 识别用例守门测试（纯 JVM）。
 *
 * 视觉红线：AI 候选只预填、不落库；置信度 <0.5 的字段认不准就明说（不预填）。
 * 这些规则必须在 domain 层用测试锁死，不能靠 UI 层自觉。
 */
class RecognizeMedicineTest {

    private val threshold = 0.5f

    @Test
    fun `recognizeByImage prefills high confidence fields only`() = runBlocking {
        val repo = fakeRepository(
            imageCandidate = MedicineCandidate(
                name = "阿莫西林胶囊",
                nameConfidence = 0.9f,
                productionDate = "2025-03",
                productionDateConfidence = 0.8f,
                expiryDate = "2027-03",
                expiryDateConfidence = 0.88f,
                traceCode = "6901234567890",
            ),
        )
        val useCase = RecognizeMedicine(repo, minConfidence = threshold)

        val result = useCase.recognizeByImage(listOf(photo(1)))

        assertEquals("阿莫西林胶囊", result.name)
        assertEquals("2025-03", result.productionDate)
        assertEquals("2027-03", result.expiryDate)
        assertEquals("6901234567890", result.traceCode)
    }

    @Test
    fun `low confidence fields are dropped instead of prefilled`() = runBlocking {
        val repo = fakeRepository(
            imageCandidate = MedicineCandidate(
                name = "可能是阿莫西林",
                nameConfidence = 0.3f,
                productionDate = "2025",
                productionDateConfidence = 0.4f,
                expiryDate = "2027-03",
                expiryDateConfidence = 0.9f,
                traceCode = "6901234567890",
                traceCodeConfidence = 0.4f,
                nameFrame = 2,
                productionDateFrame = 2,
                expiryDateFrame = 3,
                traceCodeFrame = 4,
            ),
        )
        val useCase = RecognizeMedicine(repo, minConfidence = threshold)

        val result = useCase.recognizeByImage(listOf(photo(1)))

        assertNull("低置信度药名不得预填（认不准就明说）", result.name)
        assertNull("低置信度生产日期不得预填", result.productionDate)
        assertEquals("2027-03", result.expiryDate)
        assertNull("模型读出的低置信度追溯码同样不得预填", result.traceCode)
        assertNull("被丢弃字段的证据帧一并清空", result.nameFrame)
        assertNull("被丢弃字段的证据帧一并清空", result.productionDateFrame)
        assertEquals("保留字段的证据帧保留", 3, result.expiryDateFrame)
        assertNull("被丢弃字段的证据帧一并清空", result.traceCodeFrame)
    }

    @Test
    fun `recognizeByCode maps code candidate`() = runBlocking {
        val repo = fakeRepository(
            codeCandidate = MedicineCandidate(
                name = "布洛芬缓释胶囊",
                nameConfidence = 0.95f,
                traceCode = "6901112223334",
            ),
        )
        val useCase = RecognizeMedicine(repo, minConfidence = threshold)

        val result = useCase.recognizeByCode("6901112223334")

        assertEquals("布洛芬缓释胶囊", result.name)
        assertEquals("6901112223334", result.traceCode)
    }

    @Test
    fun `upstream failure surfaces as domain exception`() = runBlocking {
        val repo = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate =
                throw AiRecognitionException("识别服务暂不可用")
            override suspend fun recognizeByCode(code: String): MedicineCandidate =
                throw AiRecognitionException("识别服务暂不可用")
        }
        val useCase = RecognizeMedicine(repo, minConfidence = threshold)

        try {
            useCase.recognizeByImage(listOf(photo(1)))
            org.junit.Assert.fail("应抛出领域异常")
        } catch (e: AiRecognitionException) {
            assertEquals("识别服务暂不可用", e.message)
        }
    }

    @Test
    fun `empty candidate yields empty fields`() = runBlocking {
        val repo = fakeRepository(imageCandidate = MedicineCandidate())
        val useCase = RecognizeMedicine(repo, minConfidence = threshold)

        val result = useCase.recognizeByImage(listOf(photo(1)))

        assertNull(result.name)
        assertNull(result.productionDate)
        assertNull(result.expiryDate)
    }

    @Test
    fun `recognizeByImage forwards all six face photos with their labels to repository`() = runBlocking {
        var received: List<MedicinePhoto> = emptyList()
        val repo = object : AiRecognitionRepository {
            override suspend fun recognizeByImage(photos: List<MedicinePhoto>): MedicineCandidate {
                received = photos
                return MedicineCandidate(name = "阿莫西林胶囊", nameConfidence = 0.9f)
            }

            override suspend fun recognizeByCode(code: String): MedicineCandidate = MedicineCandidate()
        }
        val useCase = RecognizeMedicine(repo, minConfidence = threshold)

        val result = useCase.recognizeByImage(MedicineFace.GUIDED_FACES.map { MedicinePhoto(it, byteArrayOf(it.ordinal.toByte())) })

        assertEquals("六面照片应全部交给仓储一次性上传", 6, received.size)
        assertEquals(MedicineFace.GUIDED_FACES, received.map { it.face })
        assertTrue(received.first().bytes.isNotEmpty())
        assertEquals("阿莫西林胶囊", result.name)
    }

    private fun photo(index: Int) = MedicinePhoto(MedicineFace.FRONT, byteArrayOf(index.toByte()))

    private fun fakeRepository(
        imageCandidate: MedicineCandidate = MedicineCandidate(),
        codeCandidate: MedicineCandidate = MedicineCandidate(),
    ) = object : AiRecognitionRepository {
        override suspend fun recognizeByImage(photos: List<MedicinePhoto>) = imageCandidate
        override suspend fun recognizeByCode(code: String) = codeCandidate
    }
}
