package com.meditag.domain.usecase

import com.meditag.domain.model.Board
import com.meditag.domain.model.Drug
import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.MedicineLibrary
import com.meditag.domain.model.Pack
import com.meditag.domain.model.TaggedMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.MedicineRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class ReadTaggedMedicineTest {

    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `self contained payload is shown without touching local archive`() = runBlocking {
        val repository = FakeRepository()
        val useCase = ReadTaggedMedicine(repository)

        val result = useCase(PAYLOAD, today = today)

        assertEquals("阿托伐他汀钙片", result.drugName)
        assertEquals("20mg", result.spec)
        assertEquals("辉瑞制药", result.producer)
        assertEquals("2027-03", result.expiryDate)
        assertEquals("1/3", result.boardLabel)
        assertEquals(ExpiryStatus.VALID, result.status)
        assertFalse(result.matchedLocal)
        assertEquals("未提供标签 UID 时不应查本地档案", 0, repository.resolveCalls)
    }

    @Test
    fun `expired payload is reported as expired`() = runBlocking {
        val expired = NfcMedicinePayload(name = "布洛芬", expiryDate = "2025-01").encode()

        val result = ReadTaggedMedicine(FakeRepository())(expired, today = today)

        assertEquals(ExpiryStatus.EXPIRED, result.status)
    }

    @Test
    fun `payload without expiry yields unknown and never passes`() = runBlocking {
        val noExpiry = NfcMedicinePayload(name = "布洛芬").encode()

        val result = ReadTaggedMedicine(FakeRepository())(noExpiry, today = today)

        assertEquals(ExpiryStatus.UNKNOWN, result.status)
    }

    @Test
    fun `tag uid locates board pack and drug and reports same drug other packs and boards`() = runBlocking {
        val drug = Drug(id = "d1", name = "阿托伐他汀钙片", spec = "20mg", producer = "辉瑞制药")
        val currentPack = Pack(
            id = "p1",
            drugId = "d1",
            productionDate = "2025-03",
            expiryDate = "2027-03",
            traceCode = "6901234567890",
            boards = listOf(Board("b1", 1, "04A1B2C3"), Board("b2", 2, null), Board("b3", 3, null)),
        )
        val otherPack = Pack(
            id = "p2",
            drugId = "d1",
            expiryDate = "2027-09",
            boards = listOf(Board("b4", 1, "UID4")),
        )
        val repository = FakeRepository(
            byUid = mapOf("04A1B2C3" to TaggedMedicine(drug, currentPack, currentPack.boards.first())),
            library = MedicineLibrary(drugs = listOf(drug), packs = listOf(currentPack, otherPack)),
        )

        val result = ReadTaggedMedicine(repository)(PAYLOAD, tagUid = "04A1B2C3", today = today)

        assertTrue(result.matchedLocal)
        assertEquals("d1", result.matchedDrugId)
        assertEquals("p1", result.matchedPackId)
        assertEquals("b1", result.matchedBoardId)
        assertEquals(1, result.otherPackCount)
        assertEquals(4, result.totalBoardCount)
        assertEquals(2, result.boundBoardCount)
        assertFalse(result.archiveMismatch)
        assertEquals(1, repository.resolveCalls)
    }

    @Test
    fun `archive mismatch is reported when local record differs from tag payload`() = runBlocking {
        val drug = Drug(id = "d1", name = "阿托伐他汀钙片", spec = "20mg", producer = "辉瑞制药")
        val changedPack = Pack(
            id = "p1",
            drugId = "d1",
            productionDate = "2025-03",
            expiryDate = "2026-01",
            traceCode = "6901234567890",
            boards = listOf(Board("b1", 1, "04A1B2C3")),
        )
        val repository = FakeRepository(
            byUid = mapOf("04A1B2C3" to TaggedMedicine(drug, changedPack, changedPack.boards.first())),
            library = MedicineLibrary(drugs = listOf(drug), packs = listOf(changedPack)),
        )

        val result = ReadTaggedMedicine(repository)(PAYLOAD, tagUid = "04A1B2C3", today = today)

        assertTrue(result.matchedLocal)
        assertTrue("本地效期与标签不一致应提示重写", result.archiveMismatch)
    }

    @Test
    fun `unknown tag uid still shows payload with matched local false`() = runBlocking {
        val result = ReadTaggedMedicine(FakeRepository())(PAYLOAD, tagUid = "DEADBEEF", today = today)

        assertFalse(result.matchedLocal)
        assertEquals("阿托伐他汀钙片", result.drugName)
    }

    @Test
    fun `blank tag content gives explicit empty tag issue`() = runBlocking {
        try {
            ReadTaggedMedicine(FakeRepository())("   ", today = today)
            fail("空标签应报错")
        } catch (e: TagContentException) {
            assertEquals(TagTapIssue.EMPTY, e.issue)
            assertEquals(ReadTaggedMedicine.EMPTY_TAG_MESSAGE, e.message)
        }
    }

    @Test
    fun `legacy uid text is rejected as unsupported tag without uid lookup`() = runBlocking {
        val repository = FakeRepository()

        try {
            ReadTaggedMedicine(repository)("04A1B2C3", tagUid = "04A1B2C3", today = today)
            fail("旧版纯 UID 标签应被拒绝")
        } catch (e: TagContentException) {
            assertEquals(TagTapIssue.UNSUPPORTED, e.issue)
            assertEquals(ReadTaggedMedicine.NOT_MEDI_TAG_MESSAGE, e.message)
        }
        assertEquals("不再做 UID 反查兜底", 0, repository.resolveCalls)
    }

    private class FakeRepository(
        private val byUid: Map<String, TaggedMedicine> = emptyMap(),
        private val library: MedicineLibrary = MedicineLibrary(),
    ) : MedicineRepository {
        var resolveCalls = 0

        override suspend fun resolveByTagUid(uid: String): TaggedMedicine? {
            resolveCalls += 1
            return byUid[uid]
        }

        override suspend fun loadLibrary(): MedicineLibrary = library

        override suspend fun registerPack(
            input: com.meditag.domain.model.PackInput,
            photos: List<com.meditag.domain.model.MedicinePhoto>,
        ) = error("不应触发")
    }

    private companion object {
        val PAYLOAD = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            spec = "20mg",
            producer = "辉瑞制药",
            productionDate = "2025-03",
            expiryDate = "2027-03",
            traceCode = "6901234567890",
            boardLabel = "1/3",
        ).encode()
    }
}
