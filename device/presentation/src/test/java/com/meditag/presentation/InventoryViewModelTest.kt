package com.meditag.presentation

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineFace
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.MedicinePhotoRef
import com.meditag.domain.model.Pack
import com.meditag.domain.model.PackInput
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import com.meditag.domain.usecase.BindTag
import com.meditag.domain.usecase.CalculateExpiryStatus
import com.meditag.domain.usecase.DeletePack
import com.meditag.domain.usecase.QueryMedicineInventory
import com.meditag.domain.usecase.UpdateMedicine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * 药箱库存页状态机守门测试（纯 JVM）：
 * 1. 进入页面即读取本地档案，按药组聚合「×N 盒 + 最紧急效期」并带汇总数量；
 * 2. 筛选胶囊只切换可见列表，不重新读盘；搜索覆盖药名/规格/厂家/追溯码；
 * 3. 详情按批次列照片、编辑药组+批次字段、删某一盒；
 * 4. 写标签前填板数生成槽位、单板补写/重写并绑定 UID；
 * 5. 读取失败给出可读错误，刷新后恢复。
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
    fun `loads inventory grouped by drug sorted with expired and expiring first`() {
        val repository = FakeRepository(
            drugs = listOf(
                drug("valid", "维生素C"),
                drug("expired", "过期药"),
                drug("expiring", "临期药"),
                drug("unknown", "日期不明药"),
            ),
            packs = listOf(
                pack("p1", "valid", "2027-06"),
                pack("p2", "expired", "2026-11"),
                pack("p3", "expiring", "2026-12"),
                pack("p4", "unknown", null),
            ),
        )

        val viewModel = createViewModel(repository)
        val state = viewModel.uiState.value

        assertEquals(
            listOf("expired", "expiring", "valid", "unknown"),
            state.visibleItems.map { it.drug.id },
        )
        assertEquals(4, state.summary.total)
        assertEquals(1, state.summary.expired)
        assertEquals(1, state.summary.expiring)
        assertEquals(1, state.summary.valid)
        assertEquals(1, state.summary.unknown)
        assertNull(state.error)
    }

    @Test
    fun `multi pack group card shows pack count and most urgent expiry`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "布洛芬缓释胶囊")),
            packs = listOf(
                pack("p-valid", "d1", "2028-06"),
                pack("p-expired", "d1", "2026-11"),
                pack("p-expiring", "d1", "2026-12"),
            ),
        )

        val viewModel = createViewModel(repository)
        val group = viewModel.uiState.value.visibleItems.single()

        assertEquals(3, group.packCount)
        assertEquals("2026-11", group.mostUrgentExpiryDate)
        assertEquals(ExpiryStatus.EXPIRED, group.status)
        assertEquals("多盒只按药组计 1 种", 1, viewModel.uiState.value.summary.total)
    }

    @Test
    fun `setFilter narrows visible items without reloading repository`() {
        val repository = FakeRepository(
            drugs = listOf(drug("valid", "维生素C"), drug("expired", "过期药"), drug("expiring", "临期药")),
            packs = listOf(
                pack("p1", "valid", "2027-06"),
                pack("p2", "expired", "2026-11"),
                pack("p3", "expiring", "2026-12"),
            ),
        )
        val viewModel = createViewModel(repository)
        val loadsAfterInit = repository.loadCalls

        viewModel.setFilter(ExpiryStatus.EXPIRED)

        assertEquals(listOf("expired"), viewModel.uiState.value.visibleItems.map { it.drug.id })
        assertEquals(loadsAfterInit, repository.loadCalls)

        viewModel.setFilter(ExpiryStatus.EXPIRING)
        assertEquals(listOf("expiring"), viewModel.uiState.value.visibleItems.map { it.drug.id })

        viewModel.setFilter(null)
        assertEquals(3, viewModel.uiState.value.visibleItems.size)
    }

    @Test
    fun `repository failure shows readable error and refresh recovers`() {
        val repository = FakeRepository(
            drugs = listOf(drug("valid", "维生素C")),
            packs = listOf(pack("p1", "valid", "2027-06")),
            failWith = MedicineRepositoryException("药箱读取失败，请重试"),
        )
        val viewModel = createViewModel(repository)

        assertEquals("药箱读取失败，请重试", viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.allItems.isEmpty())

        repository.failWith = null
        viewModel.refresh()

        assertNull(viewModel.uiState.value.error)
        assertEquals(listOf("valid"), viewModel.uiState.value.visibleItems.map { it.drug.id })
    }

    @Test
    fun `search filters by name producer or trace code and combines with status filter`() {
        val repository = FakeRepository(
            drugs = listOf(
                Drug(id = "a", name = "阿托伐他汀", producer = "辉瑞"),
                Drug(id = "b", name = "布洛芬", producer = "芬必得"),
            ),
            packs = listOf(
                pack("p1", "a", "2027-06"),
                pack("p2", "b", "2026-11", traceCode = "81234567890123456789"),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.setQuery("阿托")
        assertEquals(listOf("a"), viewModel.uiState.value.visibleItems.map { it.drug.id })

        viewModel.setQuery("芬必得")
        assertEquals(listOf("b"), viewModel.uiState.value.visibleItems.map { it.drug.id })

        viewModel.setQuery("81234567")
        assertEquals(listOf("b"), viewModel.uiState.value.visibleItems.map { it.drug.id })

        viewModel.setQuery("")
        viewModel.setFilter(ExpiryStatus.EXPIRED)
        assertEquals(listOf("b"), viewModel.uiState.value.visibleItems.map { it.drug.id })
    }

    @Test
    fun `open detail loads photos per pack and edit saves validated changes`() {
        val repository = FakeRepository(
            drugs = listOf(Drug(id = "d1", name = "旧药名")),
            packs = listOf(
                pack(
                    id = "p1",
                    drugId = "d1",
                    expiryDate = "2027-06",
                    photos = listOf(
                        MedicinePhotoRef(
                            id = "photo-1",
                            face = MedicineFace.FRONT,
                            relativePath = "media/medicines/p1/front_photo-1.jpg",
                        ),
                    ),
                ),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.openDetail("d1")
        assertEquals("d1", viewModel.uiState.value.selected?.drug?.id)
        assertEquals(
            listOf(
                InventoryPhoto(
                    relativePath = "media/medicines/p1/front_photo-1.jpg",
                    absolutePath = "/tmp/media/medicines/p1/front_photo-1.jpg",
                ),
            ),
            viewModel.uiState.value.photosByPackId["p1"],
        )

        viewModel.startEdit("p1")
        viewModel.updateDraft(
            viewModel.uiState.value.draft.copy(
                name = "新药名",
                spec = "20mg",
                producer = "辉瑞",
                expiryDate = "2028-01",
                traceCode = "690123",
            ),
        )
        viewModel.saveEdit()

        val selected = viewModel.uiState.value.selected
        assertEquals("新药名", selected?.drug?.name)
        assertEquals("20mg", selected?.drug?.spec)
        assertEquals("2028-01", selected?.packs?.single()?.pack?.expiryDate)
        assertEquals("690123", selected?.packs?.single()?.pack?.traceCode)
        assertEquals("已保存修改", viewModel.uiState.value.detailMessage)
        assertEquals("新药名", repository.drugItems.single().name)
        assertEquals("2028-01", repository.packItems.single().expiryDate)
    }

    @Test
    fun `edit with invalid date shows error and does not persist`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "药")),
            packs = listOf(pack("p1", "d1", "2027-06")),
        )
        val viewModel = createViewModel(repository)

        viewModel.openDetail("d1")
        viewModel.startEdit("p1")
        viewModel.updateDraft(viewModel.uiState.value.draft.copy(expiryDate = "2027/06"))
        viewModel.saveEdit()

        assertTrue(viewModel.uiState.value.editing)
        assertTrue(viewModel.uiState.value.detailError.orEmpty().contains("有效期格式"))
        assertEquals("2027-06", repository.packItems.single().expiryDate)
    }

    @Test
    fun `delete only pack removes pack and closes detail with list message`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "待删药")),
            packs = listOf(pack("p1", "d1", "2027-06")),
        )
        val viewModel = createViewModel(repository)

        viewModel.openDetail("d1")
        viewModel.requestDelete("p1")
        assertEquals("p1", viewModel.uiState.value.confirmDeletePackId)
        viewModel.confirmDelete()

        assertNull(viewModel.uiState.value.selected)
        assertEquals(listOf("p1"), repository.deleted)
        assertTrue(viewModel.uiState.value.allItems.isEmpty())
        assertTrue(viewModel.uiState.value.listMessage.orEmpty().contains("待删药"))
    }

    @Test
    fun `delete one of two packs keeps group detail open with remaining pack`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "多盒药")),
            packs = listOf(
                pack("p1", "d1", "2027-03"),
                pack("p2", "d1", "2028-03"),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.openDetail("d1")
        viewModel.requestDelete("p1")
        viewModel.confirmDelete()

        val selected = viewModel.uiState.value.selected
        assertEquals("d1", selected?.drug?.id)
        assertEquals(listOf("p2"), selected?.packs?.map { it.pack.id })
        assertEquals("已删除「多盒药」的一盒", viewModel.uiState.value.detailMessage)
    }

    @Test
    fun `pack tag write prompts board count then binds first board and supports rewrite`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "标签药")),
            packs = listOf(pack("p1", "d1", "2027-06")),
        )
        val viewModel = createViewModel(repository)

        viewModel.openDetail("d1")
        viewModel.requestPackTagWrite("p1")
        assertEquals("p1", viewModel.uiState.value.askingBoardCountPackId)
        assertEquals(1, viewModel.uiState.value.boardCountInput)

        viewModel.adjustBoardCountInput(1)
        assertEquals(2, viewModel.uiState.value.boardCountInput)
        viewModel.confirmBoardCountAndWrite()

        var state = viewModel.uiState.value
        assertTrue(state.awaitingTagWrite)
        assertEquals("p1", state.writingPackId)
        assertEquals(2, state.selected?.packs?.single()?.pack?.boards?.size)
        assertEquals("标签药", viewModel.buildTagPayload()?.name)
        assertEquals("1/2", viewModel.buildTagPayload()?.boardLabel)

        val firstBoardId = state.writingBoardId!!
        viewModel.onTagWritten(tagUid = "UID-1", written = true)

        state = viewModel.uiState.value
        assertFalse(state.awaitingTagWrite)
        assertEquals(Triple("p1", firstBoardId, "UID-1"), repository.bound.single())
        assertEquals(1, state.selected?.packs?.single()?.pack?.boundBoardCount)
        assertTrue(state.tagWriteMessage.orEmpty().contains("写入成功"))
        assertTrue(state.tagWriteMessage.orEmpty().contains("1/2"))

        // 重写第 1 板：同一药板替换旧 UID
        viewModel.startBoardTagWrite("p1", firstBoardId)
        assertTrue(viewModel.uiState.value.awaitingTagWrite)
        viewModel.onTagWritten(tagUid = "UID-NEW", written = true)

        state = viewModel.uiState.value
        assertEquals("UID-NEW", state.selected?.packs?.single()?.pack?.boards?.first { it.id == firstBoardId }?.nfcUid)
        assertEquals(2, repository.bound.size)
    }

    @Test
    fun `quick edit from card opens most urgent pack in edit mode`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "多盒药")),
            packs = listOf(
                pack("p1", "d1", "2028-06"),
                pack("p2", "d1", "2026-11"),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.quickEdit("d1")

        val state = viewModel.uiState.value
        assertEquals("d1", state.selected?.drug?.id)
        assertEquals("p2", state.selectedPackId)
        assertEquals("p2", state.editingPackId)
    }

    @Test
    fun `expiry edit with bound boards prompts and rewrite queue advances board by board`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "标签药")),
            packs = listOf(
                pack("p1", "d1", "2027-06").copy(
                    boards = listOf(
                        Board(id = "b1", index = 1, nfcUid = "UID-1"),
                        Board(id = "b2", index = 2, nfcUid = "UID-2"),
                    ),
                ),
            ),
        )
        val viewModel = createViewModel(repository)
        viewModel.openDetail("d1")

        viewModel.startEdit("p1")
        viewModel.updateDraft(viewModel.uiState.value.draft.copy(expiryDate = "2028-12"))
        viewModel.saveEdit()

        var state = viewModel.uiState.value
        assertEquals("p1", state.rewritePromptPackId)
        assertTrue(state.detailMessage.orEmpty().contains("标签"))

        viewModel.startRewriteQueue("p1")
        state = viewModel.uiState.value
        assertTrue(state.awaitingTagWrite)
        assertEquals("b1", state.writingBoardId)

        viewModel.onTagWritten(tagUid = "UID-1", written = true)
        state = viewModel.uiState.value
        assertTrue("第一块成功后自动进入第二块", state.awaitingTagWrite)
        assertEquals("b2", state.writingBoardId)

        viewModel.onTagWritten(tagUid = "UID-2-NEW", written = true)
        state = viewModel.uiState.value
        assertFalse("全部重写后结束等待", state.awaitingTagWrite)
        assertNull(state.rewriteQueuePackId)
        assertNull(state.rewritePromptPackId)
        assertTrue(state.tagWriteMessage.orEmpty().contains("全部"))
        assertEquals(2, repository.bound.size)
    }

    @Test
    fun `tag write failure surfaces reason and stops awaiting`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "标签药")),
            packs = listOf(pack("p1", "d1", "2027-06")),
        )
        val viewModel = createViewModel(repository)
        viewModel.openDetail("d1")
        viewModel.requestPackTagWrite("p1")
        viewModel.confirmBoardCountAndWrite()

        viewModel.onTagWritten(tagUid = "UID-1", written = false, failureReason = "标签容量不够，请换大容量标签（NTAG215/216）")

        val state = viewModel.uiState.value
        assertFalse(state.awaitingTagWrite)
        assertEquals("标签容量不够，请换大容量标签（NTAG215/216）", state.tagWriteError)
        assertTrue(repository.bound.isEmpty())
    }

    @Test
    fun `external board write opens detail selects pack and arms exact board`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "标签药")),
            packs = listOf(
                pack("p1", "d1", "2027-06").copy(
                    boards = listOf(Board("b1", 1, "UID-1"), Board("b2", 2, null)),
                ),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.startExternalBoardWrite("d1", "p1", "b2")

        val state = viewModel.uiState.value
        assertEquals("d1", state.selected?.drug?.id)
        assertEquals("p1", state.selectedPackId)
        assertTrue(state.awaitingTagWrite)
        assertEquals("p1", state.writingPackId)
        assertEquals("b2", state.writingBoardId)
    }

    @Test
    fun `external write to missing board is ignored without arming`() {
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "标签药")),
            packs = listOf(
                pack("p1", "d1", "2027-06").copy(boards = listOf(Board("b1", 1, "UID-1"))),
            ),
        )
        val viewModel = createViewModel(repository)

        viewModel.startExternalBoardWrite("d1", "p1", "b-missing")

        val state = viewModel.uiState.value
        assertNull(state.selected)
        assertFalse(state.awaitingTagWrite)
        assertNull(state.writingBoardId)
    }

    @Test
    fun `photo viewer delete removes photo via repository closes viewer and reloads`() {
        val firstPath = "media/medicines/p1/front_photo-1.jpg"
        val secondPath = "media/medicines/p1/back_photo-2.jpg"
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "照片药")),
            packs = listOf(
                pack(
                    id = "p1",
                    drugId = "d1",
                    expiryDate = "2027-06",
                    photos = listOf(
                        MedicinePhotoRef(id = "photo-1", face = MedicineFace.FRONT, relativePath = firstPath),
                        MedicinePhotoRef(id = "photo-2", face = MedicineFace.BACK, relativePath = secondPath),
                    ),
                ),
            ),
        )
        val viewModel = createViewModel(repository)
        viewModel.openDetail("d1")
        viewModel.openPhotoViewer("p1", firstPath)
        assertEquals("p1", viewModel.uiState.value.photoViewerPackId)

        viewModel.deleteViewedPhoto()

        assertEquals(listOf("p1" to firstPath), repository.deletedPhotos)
        val state = viewModel.uiState.value
        assertNull(state.photoViewerPackId)
        assertNull(state.photoViewerPath)
        assertFalse(state.photoBusy)
        assertEquals("照片已删除", state.detailMessage)
        assertEquals(
            listOf(secondPath),
            state.photosByPackId["p1"]?.map { it.relativePath },
        )
    }

    @Test
    fun `set cover reorders viewed photo to first and keeps viewer open`() {
        val firstPath = "media/medicines/p1/front_photo-1.jpg"
        val secondPath = "media/medicines/p1/back_photo-2.jpg"
        val repository = FakeRepository(
            drugs = listOf(drug("d1", "封面药")),
            packs = listOf(
                pack(
                    id = "p1",
                    drugId = "d1",
                    expiryDate = "2027-06",
                    photos = listOf(
                        MedicinePhotoRef(id = "photo-1", face = MedicineFace.FRONT, relativePath = firstPath),
                        MedicinePhotoRef(id = "photo-2", face = MedicineFace.BACK, relativePath = secondPath),
                    ),
                ),
            ),
        )
        val viewModel = createViewModel(repository)
        viewModel.openDetail("d1")
        viewModel.openPhotoViewer("p1", secondPath)

        viewModel.setViewedPhotoCover()

        assertEquals(listOf("p1" to secondPath), repository.coverRequests)
        val state = viewModel.uiState.value
        assertEquals(secondPath, state.photosByPackId["p1"]?.first()?.relativePath)
        assertEquals("查看器保持打开", secondPath, state.photoViewerPath)
        assertFalse(state.photoBusy)
        assertEquals("已设为封面", state.detailMessage)
    }

    private fun createViewModel(repository: MedicineRepository) = InventoryViewModel(
        queryInventory = QueryMedicineInventory(repository, CalculateExpiryStatus()) { today },
        medicineRepository = repository,
        updateMedicine = UpdateMedicine(repository),
        deletePack = DeletePack(repository),
        bindTag = BindTag(repository),
    )

    private fun drug(id: String, name: String) = Drug(id = id, name = name)

    private fun pack(
        id: String,
        drugId: String,
        expiryDate: String?,
        traceCode: String? = null,
        photos: List<MedicinePhotoRef> = emptyList(),
    ) = Pack(
        id = id,
        drugId = drugId,
        expiryDate = expiryDate,
        traceCode = traceCode,
        photos = photos,
    )

    private class FakeRepository(
        drugs: List<Drug> = emptyList(),
        packs: List<Pack> = emptyList(),
        var failWith: Exception? = null,
    ) : MedicineRepository {
        val drugItems = drugs.toMutableList()
        val packItems = packs.toMutableList()
        val deleted = mutableListOf<String>()
        val bound = mutableListOf<Triple<String, String, String>>()
        val deletedPhotos = mutableListOf<Pair<String, String>>()
        val coverRequests = mutableListOf<Pair<String, String>>()
        var loadCalls = 0

        override suspend fun loadLibrary(): MedicineLibrary {
            loadCalls += 1
            failWith?.let { throw it }
            return MedicineLibrary(drugItems.toList(), packItems.toList())
        }

        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack =
            error("不应触发")

        override suspend fun updatePack(drug: Drug, pack: Pack): RegisteredPack {
            drugItems.replaceAll { if (it.id == drug.id) drug else it }
            packItems.replaceAll { if (it.id == pack.id) pack else it }
            return RegisteredPack(drug, packItems.first { it.id == pack.id })
        }

        override suspend fun deletePack(packId: String) {
            deleted += packId
            val removed = packItems.firstOrNull { it.id == packId } ?: return
            packItems.removeAll { it.id == packId }
            if (packItems.none { it.drugId == removed.drugId }) {
                drugItems.removeAll { it.id == removed.drugId }
            }
        }

        override suspend fun setBoardCount(packId: String, count: Int): Pack {
            val existing = packItems.first { it.id == packId }
            val kept = existing.boards.filter { it.index <= count }.toMutableList()
            val existingIndexes = kept.map { it.index }.toSet()
            for (index in 1..count) {
                if (index !in existingIndexes) {
                    kept += Board(id = "board-$packId-$index", index = index)
                }
            }
            val updated = existing.copy(boards = kept.sortedBy { it.index })
            packItems.replaceAll { if (it.id == packId) updated else it }
            return updated
        }

        override suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack {
            bound += Triple(packId, boardId, uid)
            val existing = packItems.first { it.id == packId }
            val updated = existing.copy(
                boards = existing.boards.map { board ->
                    when {
                        board.id == boardId -> board.copy(nfcUid = uid)
                        board.nfcUid.equals(uid, ignoreCase = true) -> board.copy(nfcUid = null)
                        else -> board
                    }
                },
            )
            packItems.replaceAll { if (it.id == packId) updated else it }
            return updated
        }

        override suspend fun resolvePhotoPath(relativePath: String): String? = "/tmp/$relativePath"

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? = error("不应触发")

        override suspend fun deletePackPhoto(packId: String, relativePath: String) {
            deletedPhotos += packId to relativePath
            check(packItems.any { it.id == packId }) { "pack 不存在: $packId" }
            packItems.replaceAll {
                if (it.id == packId) {
                    it.copy(photos = it.photos.filterNot { photo -> photo.relativePath == relativePath })
                } else {
                    it
                }
            }
        }

        override suspend fun setPackPhotoCover(packId: String, relativePath: String): Pack {
            coverRequests += packId to relativePath
            val existing = packItems.first { it.id == packId }
            val target = existing.photos.first { it.relativePath == relativePath }
            val reordered = listOf(target) +
                existing.photos.filterNot { it.relativePath == relativePath }
            val updated = existing.copy(photos = reordered)
            packItems.replaceAll { if (it.id == packId) updated else it }
            return updated
        }
    }
}
