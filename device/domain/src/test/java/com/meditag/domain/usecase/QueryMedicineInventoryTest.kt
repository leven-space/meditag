package com.meditag.domain.usecase

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.Pack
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
    fun `groups packs by drug and sorts by most urgent pack status`() = runBlocking {
        val library = MedicineLibrary(
            drugs = listOf(
                drug("d-valid", "维生素C"),
                drug("d-unknown", "日期不明药"),
                drug("d-expiring-late", "晚临期药"),
                drug("d-expired", "过期药"),
                drug("d-expiring-soon", "早临期药"),
            ),
            packs = listOf(
                pack("p1", "d-valid", "2027-06"),
                pack("p2", "d-unknown", null),
                pack("p3", "d-expiring-late", "2027-02"),
                pack("p4", "d-expired", "2026-11"),
                pack("p5", "d-expiring-soon", "2026-12"),
            ),
        )

        val inventory = QueryMedicineInventory(FakeRepository(library))(today)

        assertEquals(
            listOf("d-expired", "d-expiring-soon", "d-expiring-late", "d-valid", "d-unknown"),
            inventory.items.map { it.drug.id },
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
    fun `multi pack group counts as one drug with most urgent pack first`() = runBlocking {
        val library = MedicineLibrary(
            drugs = listOf(drug("d1", "布洛芬缓释胶囊")),
            packs = listOf(
                pack(
                    id = "p-valid",
                    drugId = "d1",
                    expiryDate = "2028-06",
                    boards = listOf(Board("b1", 1, "UID1")),
                    createdAtEpochMs = 100,
                ),
                pack(
                    id = "p-expired",
                    drugId = "d1",
                    expiryDate = "2026-11",
                    boards = listOf(Board("b2", 1, "UID2"), Board("b3", 2, null)),
                    createdAtEpochMs = 200,
                ),
                pack(
                    id = "p-expiring",
                    drugId = "d1",
                    expiryDate = "2026-12",
                    boards = listOf(Board("b4", 1, null)),
                    createdAtEpochMs = 300,
                ),
            ),
        )

        val inventory = QueryMedicineInventory(FakeRepository(library))(today)
        val group = inventory.items.single()

        assertEquals("d1", group.drug.id)
        assertEquals(3, group.packCount)
        assertEquals(ExpiryStatus.EXPIRED, group.status)
        assertEquals("2026-11", group.mostUrgentExpiryDate)
        assertEquals(listOf("p-expired", "p-expiring", "p-valid"), group.packs.map { it.pack.id })
        assertEquals(4, group.boardCount)
        assertEquals(2, group.boundBoardCount)
        assertEquals(
            "药组状态按最紧急一盒计数，多盒不重复计种数",
            InventorySummary(total = 1, expired = 1),
            inventory.summary,
        )
    }

    @Test
    fun `filter keeps sorted order and returns only requested status`() = runBlocking {
        val library = MedicineLibrary(
            drugs = listOf(
                drug("d-valid", "维生素C"),
                drug("d-expiring-late", "晚临期药"),
                drug("d-expiring-soon", "早临期药"),
            ),
            packs = listOf(
                pack("p1", "d-valid", "2027-06"),
                pack("p2", "d-expiring-late", "2027-02"),
                pack("p3", "d-expiring-soon", "2026-12"),
            ),
        )
        val inventory = QueryMedicineInventory(FakeRepository(library))(today)

        assertEquals(
            listOf("d-expiring-soon", "d-expiring-late"),
            inventory.filter(ExpiryStatus.EXPIRING).map { it.drug.id },
        )
        assertEquals(3, inventory.filter(null).size)
        assertTrue(inventory.filter(ExpiryStatus.EXPIRED).isEmpty())
    }

    @Test
    fun `empty archive returns zero summary`() = runBlocking {
        val inventory = QueryMedicineInventory(FakeRepository(MedicineLibrary()))(today)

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

    private fun drug(id: String, name: String) = Drug(id = id, name = name)

    private fun pack(
        id: String,
        drugId: String,
        expiryDate: String?,
        boards: List<Board> = emptyList(),
        createdAtEpochMs: Long = 0L,
    ) = Pack(
        id = id,
        drugId = drugId,
        expiryDate = expiryDate,
        boards = boards,
        createdAtEpochMs = createdAtEpochMs,
    )

    private class FakeRepository(
        private val library: MedicineLibrary = MedicineLibrary(),
        private val failWith: Exception? = null,
    ) : MedicineRepository {
        override suspend fun loadLibrary(): MedicineLibrary {
            failWith?.let { throw it }
            return library
        }

        override suspend fun registerPack(input: com.meditag.domain.model.PackInput, photos: List<com.meditag.domain.model.MedicinePhoto>) =
            error("不应触发")

        override suspend fun resolveByTagUid(uid: String) = error("不应触发")
    }
}
