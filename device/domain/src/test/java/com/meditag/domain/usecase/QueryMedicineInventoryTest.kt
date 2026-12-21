package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class QueryMedicineInventoryTest {

    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun `expired and expiring medicines are sorted first with summary counts`() = runBlocking {
        val repository = FakeRepository(
            listOf(
                medicine("valid", "维生素C", "2027-06"),
                medicine("unknown", "日期不明药", null),
                medicine("expiring-late", "晚临期药", "2027-02"),
                medicine("expired", "过期药", "2026-11"),
                medicine("expiring-soon", "早临期药", "2026-12"),
            ),
        )

        val inventory = QueryMedicineInventory(repository)(today)

        assertEquals(
            listOf("expired", "expiring-soon", "expiring-late", "valid", "unknown"),
            inventory.items.map { it.medicine.id },
        )
        assertEquals(
            listOf(
                ExpiryStatus.EXPIRED,
                ExpiryStatus.EXPIRING,
                ExpiryStatus.EXPIRING,
                ExpiryStatus.VALID,
                ExpiryStatus.UNKNOWN,
            ),
            inventory.items.map { it.status },
        )
        assertEquals(
            InventorySummary(total = 5, expired = 1, expiring = 2, valid = 1, unknown = 1),
            inventory.summary,
        )
    }

    @Test
    fun `filter keeps sorted order and returns only requested status`() = runBlocking {
        val inventory = QueryMedicineInventory(
            FakeRepository(
                listOf(
                    medicine("valid", "维生素C", "2027-06"),
                    medicine("expiring-late", "晚临期药", "2027-02"),
                    medicine("expiring-soon", "早临期药", "2026-12"),
                ),
            ),
        )(today)

        assertEquals(
            listOf("expiring-soon", "expiring-late"),
            inventory.filter(ExpiryStatus.EXPIRING).map { it.medicine.id },
        )
        assertEquals(3, inventory.filter(null).size)
        assertTrue(inventory.filter(ExpiryStatus.EXPIRED).isEmpty())
    }

    @Test
    fun `empty archive returns zero summary`() = runBlocking {
        val inventory = QueryMedicineInventory(FakeRepository(emptyList()))(today)

        assertTrue(inventory.items.isEmpty())
        assertEquals(InventorySummary(), inventory.summary)
    }

    @Test
    fun `repository failure propagates readable exception`() = runBlocking {
        val repository = FakeRepository(failWith = MedicineRepositoryException("药箱读取失败，请重试"))

        try {
            QueryMedicineInventory(repository)(today)
            fail("读取失败应抛错")
        } catch (e: MedicineRepositoryException) {
            assertEquals("药箱读取失败，请重试", e.message)
        }
    }

    private fun medicine(id: String, name: String, expiryDate: String?) = Medicine(
        id = id,
        name = name,
        expiryDate = expiryDate,
    )

    private class FakeRepository(
        private val medicines: List<Medicine> = emptyList(),
        private val failWith: Exception? = null,
    ) : MedicineRepository {
        override suspend fun listMedicines(): List<Medicine> {
            failWith?.let { throw it }
            return medicines
        }

        override suspend fun resolveByTagUid(uid: String): Medicine? = error("不应触发")

        override suspend fun register(
            medicine: Medicine,
            photos: List<MedicinePhoto>,
        ): RegisteredMedicine = error("不应触发")

        override suspend fun bindTag(uid: String, packId: String) = error("不应触发")
    }
}
