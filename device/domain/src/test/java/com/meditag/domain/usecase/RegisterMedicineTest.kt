package com.meditag.domain.usecase

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class RegisterMedicineTest {

    private class FakeRepo(private val failWith: Exception? = null) : MedicineRepository {
        var saved: Medicine? = null
        override suspend fun getById(id: String): Medicine? = null
        override suspend fun upsert(medicine: Medicine): Medicine {
            if (failWith != null) throw failWith
            saved = medicine
            return medicine
        }
    }

    @Test
    fun `确认候选后上报云端并返回已落库药品`() = runBlocking {
        val repo = FakeRepo()
        val useCase = RegisterMedicine(repo)
        val candidate = MedicineCandidate(name = "AI药名", expiryDate = "2027-05")

        val result = useCase(candidate, confirmedName = "人工确认药名")

        assertEquals("人工确认药名", result.name)
        assertEquals("人工确认药名", repo.saved?.name)
        assertEquals("manual", result.source)
    }

    @Test
    fun `云端失败时抛异常供页面提示重试`() = runBlocking {
        val repo = FakeRepo(MedicineRepositoryException("网络异常，请重试"))
        val useCase = RegisterMedicine(repo)

        try {
            useCase(MedicineCandidate(), confirmedName = "药名")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("网络异常，请重试", e.message)
        }
    }
}
