package com.meditag.domain.usecase

import com.meditag.domain.model.Drug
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
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateMedicineTest {

    @Test
    fun `update validates dates before calling repository`() = runBlocking {
        val repo = RecordingRepository()
        val useCase = UpdateMedicine(repo)

        val error = assertThrows(MedicineRepositoryException::class.java) {
            runBlocking {
                useCase(
                    Drug(id = "d1", name = "药"),
                    Pack(id = "p1", drugId = "d1", expiryDate = "2025/01"),
                )
            }
        }

        assertEquals("有效期格式应为 2027-03 或 2027-03-15", error.message)
        assertEquals(0, repo.updateCalls)
    }

    @Test
    fun `update trims drug name and delegates`() = runBlocking {
        val repo = RecordingRepository()
        val saved = UpdateMedicine(repo)(
            Drug(id = "d1", name = "  新药名 "),
            Pack(id = "p1", drugId = "d1", expiryDate = "2027-03"),
        )

        assertEquals("新药名", saved.drug.name)
        assertEquals(1, repo.updateCalls)
    }

    @Test
    fun `delete pack validates input and delegates`() {
        runBlocking {
            val repo = RecordingRepository()
            DeletePack(repo)("p1")

            assertEquals(listOf("p1"), repo.deleted)
            assertThrows(MedicineRepositoryException::class.java) {
                runBlocking { DeletePack(repo)("  ") }
            }
        }
    }

    private class RecordingRepository : MedicineRepository {
        var updateCalls = 0
        val deleted = mutableListOf<String>()

        override suspend fun loadLibrary(): MedicineLibrary = MedicineLibrary()
        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack =
            error("不应触发")

        override suspend fun updatePack(drug: Drug, pack: Pack): RegisteredPack {
            updateCalls += 1
            return RegisteredPack(drug, pack)
        }

        override suspend fun deletePack(packId: String) {
            deleted += packId
        }

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? = null
    }
}
