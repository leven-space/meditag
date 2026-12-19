package com.meditag.domain.usecase

import com.meditag.domain.model.AiRecognizeMode
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class RecognizeMedicineTest {

    private val candidate = MedicineCandidate(
        name = "阿莫西林胶囊",
        nameConfidence = 0.9f,
        source = MedicineCandidate.SOURCE_VISION_CANDIDATE,
    )

    @Test
    fun `扫码按label模式请求云端候选`() = runBlocking {
        val repo = FakeMedicineRepository(candidateResult = Result.success(candidate))

        val result = RecognizeMedicine(repo).byCode(" 6901234567890 ")

        assertEquals("6901234567890", repo.recognizedCode)
        assertEquals(AiRecognizeMode.LABEL, repo.recognizedMode)
        assertEquals("阿莫西林胶囊", result.name)
        assertEquals(90, result.nameConfidencePercent())
    }

    @Test
    fun `空码不请求云端直接提示重扫`() = runBlocking {
        val repo = FakeMedicineRepository(candidateResult = Result.success(candidate))

        try {
            RecognizeMedicine(repo).byCode("   ")
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals(FailureKind.NOT_FOUND, e.kind)
            assertNull(repo.recognizedCode)
        }
    }

    @Test
    fun `拍照按vision模式请求视觉候选`() = runBlocking {
        val repo = FakeMedicineRepository(candidateResult = Result.success(candidate))

        val result = RecognizeMedicine(repo).byPhoto(byteArrayOf(1, 2, 3))

        assertEquals(3, repo.recognizedPhotoSize)
        assertEquals(AiRecognizeMode.VISION, repo.recognizedMode)
        assertEquals(true, result.fromVision)
    }

    @Test
    fun `空照片不请求云端直接提示重拍`() = runBlocking {
        val repo = FakeMedicineRepository(candidateResult = Result.success(candidate))

        try {
            RecognizeMedicine(repo).byPhoto(ByteArray(0))
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals(FailureKind.NOT_FOUND, e.kind)
            assertNull(repo.recognizedPhotoSize)
        }
    }

    @Test
    fun `视觉通道未开放原样透传NOT_IMPLEMENTED供页面降级提示`() = runBlocking {
        val failure = MedicineRepositoryException("视觉识别暂未开放", null, FailureKind.NOT_IMPLEMENTED)
        val useCase = RecognizeMedicine(FakeMedicineRepository(candidateResult = Result.failure(failure)))

        try {
            useCase.byPhoto(byteArrayOf(9))
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertSame(failure, e)
        }
    }
}
