package com.meditag.presentation

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.CalculateExpiryStatus
import com.meditag.domain.usecase.QueryMedicineInventory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * 药箱库存页状态机守门测试（纯 JVM）：
 * 1. 进入页面即读取本地档案，过期/临期置顶并带汇总数量；
 * 2. 筛选胶囊只切换可见列表，不重新读盘；
 * 3. 读取失败给出可读错误，刷新后恢复。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {

    private val today = LocalDate.of(2026, 12, 21)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads inventory sorted with expired and expiring first`() {
        val repository = FakeRepository(
            listOf(
                Medicine(id = "valid", name = "维生素C", expiryDate = "2027-06"),
                Medicine(id = "expired", name = "过期药", expiryDate = "2026-11"),
                Medicine(id = "expiring", name = "临期药", expiryDate = "2026-12"),
                Medicine(id = "unknown", name = "日期不明药"),
            ),
        )

        val viewModel = createViewModel(repository)
        val state = viewModel.uiState.value

        assertEquals(
            listOf("expired", "expiring", "valid", "unknown"),
            state.visibleItems.map { it.medicine.id },
        )
        assertEquals(4, state.summary.total)
        assertEquals(1, state.summary.expired)
        assertEquals(1, state.summary.expiring)
        assertEquals(1, state.summary.valid)
        assertEquals(1, state.summary.unknown)
        assertNull(state.error)
    }

    @Test
    fun `setFilter narrows visible items without reloading repository`() {
        val repository = FakeRepository(
            listOf(
                Medicine(id = "valid", name = "维生素C", expiryDate = "2027-06"),
                Medicine(id = "expired", name = "过期药", expiryDate = "2026-11"),
                Medicine(id = "expiring", name = "临期药", expiryDate = "2026-12"),
            ),
        )
        val viewModel = createViewModel(repository)
        val loadsAfterInit = repository.listCalls

        viewModel.setFilter(ExpiryStatus.EXPIRED)

        assertEquals(listOf("expired"), viewModel.uiState.value.visibleItems.map { it.medicine.id })
        assertEquals(loadsAfterInit, repository.listCalls)

        viewModel.setFilter(ExpiryStatus.EXPIRING)
        assertEquals(listOf("expiring"), viewModel.uiState.value.visibleItems.map { it.medicine.id })

        viewModel.setFilter(null)
        assertEquals(3, viewModel.uiState.value.visibleItems.size)
    }

    @Test
    fun `repository failure shows readable error and refresh recovers`() {
        val repository = FakeRepository(
            listOf(Medicine(id = "valid", name = "维生素C", expiryDate = "2027-06")),
            failWith = MedicineRepositoryException("药箱读取失败，请重试"),
        )
        val viewModel = createViewModel(repository)

        assertEquals("药箱读取失败，请重试", viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.allItems.isEmpty())

        repository.failWith = null
        viewModel.refresh()

        assertNull(viewModel.uiState.value.error)
        assertEquals(listOf("valid"), viewModel.uiState.value.visibleItems.map { it.medicine.id })
    }

    private fun createViewModel(repository: MedicineRepository) = InventoryViewModel(
        queryInventory = QueryMedicineInventory(repository, CalculateExpiryStatus()) { today },
    )

    private class FakeRepository(
        private val medicines: List<Medicine> = emptyList(),
        var failWith: Exception? = null,
    ) : MedicineRepository {
        var listCalls = 0

        override suspend fun listMedicines(): List<Medicine> {
            listCalls += 1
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
