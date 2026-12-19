package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePack
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.PackStatus
import com.meditag.domain.model.ResolvedTag
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class ResolveByUidTest {

    private val today = LocalDate.of(2026, 12, 16)

    private fun resolved(expiry: String?) = ResolvedTag(
        tag = NfcTag(uid = "04A1B2C3", packId = "p2"),
        pack = MedicinePack(
            id = "p2",
            medicineId = "m-1",
            packIndex = 2,
            status = PackStatus.SEALED,
        ),
        medicine = Medicine(id = "m-1", name = "阿莫西林胶囊", expiryDate = expiry),
        packCount = 3,
    )

    @Test
    fun `反查到标签时返回药名、板序号、板数与过期状态`() = runBlocking {
        val repo = FakeMedicineRepository(resolveResult = Result.success(resolved("2027-03")))

        val result = ResolveByUid(repo)("04A1B2C3", today)

        assertEquals("04A1B2C3", repo.resolvedUid)
        assertEquals("阿莫西林胶囊", result.medicine.name)
        assertEquals(2, result.packIndex)
        assertEquals(3, result.packCount)
        assertEquals(ExpiryStatus.VALID, result.status)
    }

    @Test
    fun `UID先归一化再请求云端，冒号小写也能反查`() = runBlocking {
        val repo = FakeMedicineRepository(resolveResult = Result.success(resolved("2027-03")))

        ResolveByUid(repo)("04:a1:b2:c3", today)

        assertEquals("04A1B2C3", repo.resolvedUid)
    }

    @Test
    fun `标签未建档抛NOT_FOUND供页面转建档分流`() = runBlocking {
        val repo = FakeMedicineRepository(resolveResult = Result.success(null))

        try {
            ResolveByUid(repo)("04A1B2C3", today)
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals(FailureKind.NOT_FOUND, e.kind)
        }
    }

    @Test
    fun `空UID不请求云端直接提示重贴`() = runBlocking {
        val repo = FakeMedicineRepository(resolveResult = Result.success(resolved("2027-03")))

        try {
            ResolveByUid(repo)("   ", today)
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals(FailureKind.NOT_FOUND, e.kind)
            assertNull(repo.resolvedUid)
        }
    }

    @Test
    fun `云端网络异常原样透传给上层提示重试`() = runBlocking {
        val failure = MedicineRepositoryException("网络异常，请重试", null, FailureKind.NETWORK)
        val useCase = ResolveByUid(FakeMedicineRepository(resolveResult = Result.failure(failure)))

        try {
            useCase("04A1B2C3", today)
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertSame(failure, e)
        }
    }

    @Test
    fun `效期解析失败时状态为UNKNOWN绝不放行`() = runBlocking {
        val repo = FakeMedicineRepository(resolveResult = Result.success(resolved("not-a-date")))

        val result = ResolveByUid(repo)("04A1B2C3", today)

        assertEquals(ExpiryStatus.UNKNOWN, result.status)
    }
}
