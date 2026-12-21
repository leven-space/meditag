package com.meditag.domain.usecase

import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class BindTagTest {

    private class FakeRepo(private val failWith: Exception? = null) : MedicineRepository {
        var bound: Pair<String, String>? = null

        override suspend fun resolveByTagUid(uid: String): Medicine? = null

        override suspend fun register(
            medicine: Medicine,
            photos: List<MedicinePhoto>,
        ): RegisteredMedicine = RegisteredMedicine(medicine, "pack-1")

        override suspend fun bindTag(uid: String, packId: String) {
            if (failWith != null) throw failWith
            bound = uid to packId
        }

        override suspend fun listMedicines(): List<Medicine> = emptyList()
    }

    @Test
    fun `写入成功后把UID绑定到实物板`() = runBlocking {
        val repo = FakeRepo()

        BindTag(repo)("04A1B2C3", "pack-1")

        assertEquals("04A1B2C3" to "pack-1", repo.bound)
    }

    @Test
    fun `UID为空时直接报错不再请求云端`() = runBlocking {
        val repo = FakeRepo()

        try {
            BindTag(repo)("  ", "pack-1")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("标签或药板信息缺失，请重新写入", e.message)
        }
        assertNull(repo.bound)
    }

    @Test
    fun `云端失败时透传给上层提示重试`() = runBlocking {
        val failure = MedicineRepositoryException("网络异常，请重试")

        try {
            BindTag(FakeRepo(failure))("04A1B2C3", "pack-1")
            fail("应抛出异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals("网络异常，请重试", e.message)
        }
    }
}
