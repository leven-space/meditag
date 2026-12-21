package com.meditag.domain.usecase

import com.meditag.domain.model.Drug
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class RegisterMedicineTest {

    private class FakeRepo(private val failWith: Exception? = null) : MedicineRepository {
        var savedInput: PackInput? = null
        var savedPhotos: List<MedicinePhoto> = emptyList()

        override suspend fun loadLibrary(): MedicineLibrary = MedicineLibrary()

        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack {
            if (failWith != null) throw failWith
            savedInput = input
            savedPhotos = photos
            val drug = Drug(id = "drug-1", name = input.name, spec = input.spec, producer = input.producer)
            val pack = Pack(
                id = "pack-1",
                drugId = drug.id,
                productionDate = input.productionDate,
                expiryDate = input.expiryDate,
                traceCode = input.traceCode,
                source = input.source,
            )
            return RegisteredPack(drug = drug, pack = pack)
        }

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? = null
    }

    @Test
    fun `确认候选后建档并返回药组与一盒`() = runBlocking {
        val repo = FakeRepo()
        val useCase = RegisterMedicine(repo)
        val candidate = MedicineCandidate(name = "AI药名", expiryDate = "2027-05")

        val result = useCase(candidate, confirmedName = "人工确认药名")

        assertEquals("人工确认药名", result.drug.name)
        assertEquals("pack-1", result.pack.id)
        assertEquals("人工确认药名", repo.savedInput?.name)
        assertEquals("ai_candidate", result.pack.source)
    }

    @Test
    fun `空候选建档标记manual`() = runBlocking {
        val repo = FakeRepo()
        val useCase = RegisterMedicine(repo)

        val result = useCase(MedicineCandidate(), confirmedName = "手工药名")

        assertEquals("manual", result.pack.source)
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
    fun `本地保存失败时抛异常供页面提示重试`() = runBlocking {
        val repo = FakeRepo(MedicineRepositoryException("本机保存失败，请检查存储空间后重试"))
        val useCase = RegisterMedicine(repo)

        try {
            useCase(MedicineCandidate(), confirmedName = "药名")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("本机保存失败，请检查存储空间后重试", e.message)
        }
    }
}
