package com.meditag.data.repository

import com.meditag.data.local.LocalMedicineStore
import com.meditag.domain.model.Medicine
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
    fun `listMedicines returns all locally stored medicines`() = runBlocking {
        val repository = LocalMedicineRepository(LocalMedicineStore(temp.newFolder("meditag")))
        repository.register(Medicine(id = "m1", name = "阿托伐他汀钙片", expiryDate = "2027-03"))
        repository.register(Medicine(id = "m2", name = "布洛芬缓释胶囊", expiryDate = "2026-12"))

        val listed = repository.listMedicines()

        assertEquals(setOf("m1", "m2"), listed.map { it.id }.toSet())
        assertEquals(setOf("阿托伐他汀钙片", "布洛芬缓释胶囊"), listed.map { it.name }.toSet())
    }

    @Test
    fun `corrupted archive is wrapped into readable repository exception`() = runBlocking {
        val root = temp.newFolder("broken")
        File(root, "medicines.json").writeText("{ 不是合法 JSON")
        val repository = LocalMedicineRepository(LocalMedicineStore(root))

        try {
            repository.listMedicines()
            fail("索引损坏应报错")
        } catch (e: MedicineRepositoryException) {
            assertEquals("药箱读取失败，请重试", e.message)
            assertTrue(e.cause != null)
        }
    }
}
