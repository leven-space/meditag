package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class GetMedicineForRecognitionTest {

    private val today = LocalDate.of(2026, 12, 16)

    private fun medicine(expiry: String?) = Medicine(
        id = "med-1",
        name = "阿莫西林胶囊",
        expiryDate = expiry,
    )

    /** 模拟仓库：可配置返回药/异常，验证 UseCase 不依赖真实网络。 */
    private class FakeRepo(
        val result: Result<Medicine?>,
    ) : MedicineRepository {
        var queriedUid: String? = null

        override suspend fun resolveByTagUid(uid: String): Medicine? {
            queriedUid = uid
            return result.getOrThrow()
        }

        override suspend fun register(
            medicine: Medicine,
            photos: List<MedicinePhoto>,
        ): RegisteredMedicine = RegisteredMedicine(medicine, "pack-1")

        override suspend fun bindTag(uid: String, packId: String) = Unit
    }

    @Test
    fun `按标签UID查到药品时返回药名与正确的过期状态`() = runBlocking {
        val repo = FakeRepo(Result.success(medicine("2027-03")))
        val useCase = GetMedicineForRecognition(repo)

        val result = useCase("04A1B2C3", today)

        assertEquals("04A1B2C3", repo.queriedUid)
        assertEquals("阿莫西林胶囊", result.medicine.name)
        assertEquals(ExpiryStatus.VALID, result.status)
    }

    @Test
    fun `标签未绑定药品时抛出领域异常`() = runBlocking {
        val useCase = GetMedicineForRecognition(FakeRepo(Result.success(null)))

        try {
            useCase("FFFFFFFF", today)
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("未找到该标签绑定的药品，请先录入并写入标签", e.message)
        }
    }

    @Test
    fun `云端异常时透传给上层以便提示重试`() = runBlocking {
        val failure = MedicineRepositoryException("网络异常，请重试")
        val useCase = GetMedicineForRecognition(FakeRepo(Result.failure(failure)))

        try {
            useCase("04A1B2C3", today)
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertSame(failure, e)
        }
    }

    @Test
    fun `有效期解析失败时状态为UNKNOWN绝不放行`() = runBlocking {
        val repo = FakeRepo(Result.success(medicine("not-a-date")))
        val result = GetMedicineForRecognition(repo)("04A1B2C3", today)

        assertEquals(ExpiryStatus.UNKNOWN, result.status)
    }
}
