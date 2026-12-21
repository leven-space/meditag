package com.meditag.data.repository

import com.meditag.data.local.LocalMedicineStore
import com.meditag.domain.model.PackInput
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalMedicineRepositoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `loadLibrary returns registered drugs and packs`() = runBlocking {
        val repository = LocalMedicineRepository(LocalMedicineStore(temp.newFolder("meditag")))
        repository.registerPack(PackInput(name = "阿托伐他汀钙片", expiryDate = "2027-03"))
        repository.registerPack(PackInput(name = "布洛芬缓释胶囊", expiryDate = "2026-12"))

        val library = repository.loadLibrary()

        assertEquals(setOf("阿托伐他汀钙片", "布洛芬缓释胶囊"), library.drugs.map { it.name }.toSet())
        assertEquals(2, library.packs.size)
    }

    @Test
    fun `corrupted archive is wrapped into readable repository exception`() = runBlocking {
        val root = temp.newFolder("broken")
        File(root, "medicines.json").writeText("{ 不是合法 JSON")
        val repository = LocalMedicineRepository(LocalMedicineStore(root))

        try {
            repository.loadLibrary()
            fail("索引损坏应报错")
        } catch (e: MedicineRepositoryException) {
            assertEquals("药箱读取失败，请重试", e.message)
            assertTrue(e.cause != null)
        }
    }

    @Test
    fun `board count and tag binding keep readable validation errors`() = runBlocking {
        val repository = LocalMedicineRepository(LocalMedicineStore(temp.newFolder("boards")))
        val registered = repository.registerPack(PackInput(name = "多板药", expiryDate = "2027-03"))
        val pack = repository.setBoardCount(registered.pack.id, 2)
        assertEquals(2, pack.boards.size)

        val bound = repository.bindBoardTag(pack.id, pack.boards[1].id, "UID-2")
        assertEquals("UID-2", bound.boards[1].nfcUid)
        assertEquals(pack.id, repository.resolveByTagUid("uid-2")?.pack?.id)

        val error = assertThrows(MedicineRepositoryException::class.java) {
            runBlocking { repository.setBoardCount(pack.id, 1) }
        }
        assertTrue(error.message.orEmpty().contains("第 2 板已贴标签"))

        val invalid = assertThrows(MedicineRepositoryException::class.java) {
            runBlocking { repository.setBoardCount(pack.id, 0) }
        }
        assertTrue(invalid.message.orEmpty().contains("药板数量应在"))
    }
}
