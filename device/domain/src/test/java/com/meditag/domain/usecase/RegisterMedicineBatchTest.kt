package com.meditag.domain.usecase

import com.meditag.domain.model.IdentitySource
import com.meditag.domain.model.MedicineCandidate
import com.meditag.domain.model.NfcTag
import com.meditag.domain.model.TagWriteStatus
import com.meditag.domain.repository.FailureKind
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RegisterMedicineBatchTest {

    private val candidate = MedicineCandidate(
        name = "AI药名（候选）",
        nameConfidence = 0.9f,
        expiryDate = "2027-05",
        expiryDateConfidence = 0.6f,
    )

    @Test
    fun `确认后一次上报 1 批次 + N 板 + N 标签`() = runBlocking {
        val repo = FakeMedicineRepository()

        val batch = RegisterMedicineBatch(repo)(
            candidate = candidate,
            confirmedName = "阿莫西林胶囊",
            confirmedExpiryDate = "2027-03",
            tagUids = listOf("04A1B2C3", "04B2C4D5", "04C3D5E6"),
        )

        assertEquals("阿莫西林胶囊", repo.registeredMedicine?.name)
        assertEquals(3, repo.registeredPacks.size)
        assertEquals(listOf(1, 2, 3), repo.registeredPacks.map { it.packIndex })
        assertEquals(3, repo.registeredTags.size)
        assertEquals(3, batch.packs.size)
        assertEquals("manual", repo.registeredMedicine?.source)
        assertFalse(repo.registeredMedicine?.needsTag ?: true)
    }

    @Test
    fun `每块板的标签都挂到自己的 packId 上`() = runBlocking {
        val repo = FakeMedicineRepository()

        RegisterMedicineBatch(repo)(
            confirmedName = "布洛芬缓释胶囊",
            tagUids = listOf("04a1b2c3", "04:b2:c4:d5"),
        )

        val packs = repo.registeredPacks
        assertEquals(listOf("04A1B2C3", "04B2C4D5"), repo.registeredTags.map { it.uid })
        assertEquals(packs[0].id, repo.registeredTags[0].packId)
        assertEquals(packs[1].id, repo.registeredTags[1].packId)
        assertEquals(TagWriteStatus.OK, repo.registeredTags[0].writeStatus)
        assertEquals(packs[0].medicineId, repo.registeredMedicine?.id)
    }

    @Test
    fun `暂未贴标签时 needsTag 为 true 供网页提示待补标签`() = runBlocking {
        val repo = FakeMedicineRepository()

        RegisterMedicineBatch(repo)(
            confirmedName = "维生素C片",
            identitySource = IdentitySource.VISION_CANDIDATE,
            tagUids = listOf("04A1B2C3", null),
        )

        assertTrue(repo.registeredMedicine?.needsTag ?: false)
        assertEquals(2, repo.registeredPacks.size)
        assertEquals(1, repo.registeredTags.size)
    }

    @Test
    fun `完全没写标签时只建批次与空板并标记待补标签`() = runBlocking {
        val repo = FakeMedicineRepository()

        val batch = RegisterMedicineBatch(repo)(
            confirmedName = "氨氯地平片",
            identitySource = IdentitySource.VISION_CANDIDATE,
            tagUids = emptyList(),
        )

        assertTrue(repo.registeredMedicine?.needsTag ?: false)
        assertTrue(repo.registeredPacks.isEmpty())
        assertTrue(repo.registeredTags.isEmpty())
        assertNull(batch.tagUidOf(1))
    }

    @Test
    fun `记下建档来源便于区分视觉冷启动`() = runBlocking {
        val repo = FakeMedicineRepository()

        RegisterMedicineBatch(repo)(
            confirmedName = "头孢克肟片",
            identitySource = IdentitySource.NFC,
            tagUids = listOf("04A1B2C3"),
        )

        assertEquals(IdentitySource.NFC, repo.registeredMedicine?.identitySource)
    }

    @Test
    fun `两块板贴同一张标签直接拒绝，不发请求`() = runBlocking {
        val repo = FakeMedicineRepository()

        try {
            RegisterMedicineBatch(repo)(
                confirmedName = "药名",
                tagUids = listOf("04A1B2C3", "04a1:b2:c3"),
            )
            fail("应拒绝重复标签")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("同一张标签"))
        }
        assertNull(repo.registeredMedicine)
    }

    @Test
    fun `标签编号非法时拒绝建档`() = runBlocking {
        val repo = FakeMedicineRepository()

        try {
            RegisterMedicineBatch(repo)(
                confirmedName = "药名",
                tagUids = listOf("XYZ"),
            )
            fail("应拒绝非法标签")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("标签编号异常"))
        }
    }

    @Test
    fun `药名为空时拒绝落库`() = runBlocking {
        val repo = FakeMedicineRepository()

        try {
            RegisterMedicineBatch(repo)(confirmedName = "  ", tagUids = listOf("04A1B2C3"))
            fail("应拒绝空药名")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("不能为空"))
        }
        assertNull(repo.registeredMedicine)
    }

    @Test
    fun `云端失败抛异常供页面大字提示重试`() = runBlocking {
        val failure = MedicineRepositoryException("网络异常，请重试", null, FailureKind.NETWORK)
        val repo = FakeMedicineRepository(registerResult = Result.failure(failure))

        try {
            RegisterMedicineBatch(repo)(confirmedName = "药名", tagUids = listOf("04A1B2C3"))
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals(FailureKind.NETWORK, e.kind)
        }
    }

    @Test
    fun `批次号重复时异常分类为DUPLICATE_BATCH供提示追加板`() = runBlocking {
        val failure = MedicineRepositoryException(
            "同批号已建档",
            null,
            FailureKind.DUPLICATE_BATCH,
        )
        val repo = FakeMedicineRepository(registerResult = Result.failure(failure))

        try {
            RegisterMedicineBatch(repo)(
                confirmedName = "药名",
                confirmedBatchNo = "B2403",
                tagUids = listOf("04A1B2C3"),
            )
            fail("应抛异常")
        } catch (e: MedicineRepositoryException) {
            assertEquals(FailureKind.DUPLICATE_BATCH, e.kind)
        }
    }
}
