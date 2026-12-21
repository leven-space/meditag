package com.meditag.domain.usecase

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class RegisterMedicineTest {

    private class FakeRepo(private val failWith: Exception? = null) : MedicineRepository {
        var saved: Medicine? = null
        var savedPhotos: List<MedicinePhoto> = emptyList()

        override suspend fun resolveByTagUid(uid: String): Medicine? = null

        override suspend fun register(
            medicine: Medicine,
            photos: List<MedicinePhoto>,
        ): RegisteredMedicine {
            if (failWith != null) throw failWith
            saved = medicine
            savedPhotos = photos
            return RegisteredMedicine(medicine, "pack-1")
        }

        override suspend fun bindTag(uid: String, packId: String) = Unit

        override suspend fun listMedicines(): List<Medicine> = emptyList()
    }

    @Test
    fun `确认候选后建档并返回药品与实物板id`() = runBlocking {
        val repo = FakeRepo()
        val useCase = RegisterMedicine(repo)
        val candidate = MedicineCandidate(name = "AI药名", expiryDate = "2027-05")

        val result = useCase(candidate, confirmedName = "人工确认药名")

        assertEquals("人工确认药名", result.medicine.name)
        assertEquals("pack-1", result.packId)
        assertEquals("人工确认药名", repo.saved?.name)
        assertEquals("ai_candidate", result.medicine.source)
    }

    @Test
    fun `空候选建档标记manual`() = runBlocking {
        val repo = FakeRepo()
        val useCase = RegisterMedicine(repo)

        val result = useCase(MedicineCandidate(), confirmedName = "手工药名")

        assertEquals("manual", result.medicine.source)
    }

    @Test
    fun `确认入库时把识别照片一并交给仓储`() = runBlocking {
        val repo = FakeRepo()
        val useCase = RegisterMedicine(repo)
        val photos = listOf(
            MedicinePhoto(MedicineFace.FRONT, byteArrayOf(1, 2, 3)),
            MedicinePhoto(MedicineFace.BACK, byteArrayOf(4, 5)),
        )

        useCase(MedicineCandidate(), confirmedName = "药名", photos = photos)

        assertEquals(listOf(MedicineFace.FRONT, MedicineFace.BACK), repo.savedPhotos.map { it.face })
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
