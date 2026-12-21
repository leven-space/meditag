package com.meditag.domain.usecase

import com.meditag.domain.model.Board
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
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class BindTagTest {

    private class FakeRepo(private val failWith: Exception? = null) : MedicineRepository {
        var bound: Triple<String, String, String>? = null

        override suspend fun loadLibrary(): MedicineLibrary = MedicineLibrary()

        override suspend fun registerPack(input: PackInput, photos: List<MedicinePhoto>): RegisteredPack =
            error("不应触发")

        override suspend fun bindBoardTag(packId: String, boardId: String, uid: String): Pack {
            if (failWith != null) throw failWith
            bound = Triple(packId, boardId, uid)
            return Pack(
                id = packId,
                drugId = "drug-1",
                boards = listOf(Board(id = boardId, index = 1, nfcUid = uid)),
            )
        }

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? = null
    }

    @Test
    fun `写入成功后把UID绑定到指定药板`() = runBlocking {
        val repo = FakeRepo()

        val pack = BindTag(repo)(" 04A1B2C3 ", "pack-1", "board-1")

        assertEquals(Triple("pack-1", "board-1", "04A1B2C3"), repo.bound)
        assertEquals("04A1B2C3", pack.boards.single().nfcUid)
    }

    @Test
    fun `UID或药板信息为空时直接报错不再请求仓储`() = runBlocking {
        val repo = FakeRepo()

        try {
            BindTag(repo)("  ", "pack-1", "board-1")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("标签或药板信息缺失，请重新写入", e.message)
        }
        try {
            BindTag(repo)("UID", "pack-1", " ")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("标签或药板信息缺失，请重新写入", e.message)
        }
        assertNull(repo.bound)
    }

    @Test
    fun `本地保存失败时透传给上层提示重试`() = runBlocking {
        val failure = MedicineRepositoryException("本机保存失败，请重试")

        try {
            BindTag(FakeRepo(failure))("04A1B2C3", "pack-1", "board-1")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("本机保存失败，请重试", e.message)
        }
    }
}
