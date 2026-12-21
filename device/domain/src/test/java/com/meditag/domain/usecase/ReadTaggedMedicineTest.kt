package com.meditag.domain.usecase

import com.meditag.domain.model.ExpiryStatus
import com.meditag.domain.model.Medicine
import com.meditag.domain.model.MedicinePhoto
import com.meditag.domain.model.RegisteredMedicine
import com.meditag.domain.nfc.NfcMedicinePayload
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class ReadTaggedMedicineTest {

    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun `self contained payload is resolved without touching local store`() = runBlocking {
        val repository = FakeRepository()
        val useCase = ReadTaggedMedicine(repository)

        val result = useCase(PAYLOAD, today)

        assertEquals("阿托伐他汀钙片", result.medicine.name)
        assertEquals("2027-03", result.medicine.expiryDate)
        assertEquals(ExpiryStatus.VALID, result.status)
        assertEquals("载荷优先时不应查本地档案", 0, repository.resolveCalls)
    }

    @Test
    fun `expired payload is reported as expired`() = runBlocking {
        val expired = NfcMedicinePayload(name = "布洛芬", expiryDate = "2025-01").encode()

        val result = ReadTaggedMedicine(FakeRepository())(expired, today)

        assertEquals(ExpiryStatus.EXPIRED, result.status)
    }

    @Test
    fun `payload without expiry yields unknown and never passes`() = runBlocking {
        val noExpiry = NfcMedicinePayload(name = "布洛芬").encode()

        val result = ReadTaggedMedicine(FakeRepository())(noExpiry, today)

        assertEquals(ExpiryStatus.UNKNOWN, result.status)
    }

    @Test
    fun `legacy uid falls back to local repository lookup`() = runBlocking {
        val repository = FakeRepository(
            byUid = mapOf(
                "04A1B2C3" to Medicine(
                    id = "m1",
                    name = "阿莫西林胶囊",
                    expiryDate = "2026-12",
                    nfcUid = "04A1B2C3",
                ),
            ),
        )

        val result = ReadTaggedMedicine(repository)(" 04A1B2C3 ", today)

        assertEquals("阿莫西林胶囊", result.medicine.name)
        assertEquals(ExpiryStatus.EXPIRING, result.status)
        assertEquals(1, repository.resolveCalls)
    }

    @Test
    fun `blank tag content gives explicit empty tag message`() = runBlocking {
        try {
            ReadTaggedMedicine(FakeRepository())("   ", today)
            fail("空标签应报错")
        } catch (e: MedicineRepositoryException) {
            assertEquals(ReadTaggedMedicine.EMPTY_TAG_MESSAGE, e.message)
        }
    }

    @Test
    fun `unknown legacy uid gives readable error`() = runBlocking {
        try {
            ReadTaggedMedicine(FakeRepository())("FFFFFFFF", today)
            fail("未绑定 UID 应报错")
        } catch (e: MedicineRepositoryException) {
            assertTrue(e.message!!.contains("未找到该标签绑定的药品"))
        }
    }

    private class FakeRepository(
        private val byUid: Map<String, Medicine> = emptyMap(),
    ) : MedicineRepository {
        var resolveCalls = 0

        override suspend fun resolveByTagUid(uid: String): Medicine? {
            resolveCalls += 1
            return byUid[uid]
        }

        override suspend fun register(
            medicine: Medicine,
            photos: List<MedicinePhoto>,
        ): RegisteredMedicine = error("不应触发")

        override suspend fun bindTag(uid: String, packId: String) = error("不应触发")

        override suspend fun listMedicines(): List<Medicine> = error("不应触发")
    }

    private companion object {
        val PAYLOAD = NfcMedicinePayload(
            name = "阿托伐他汀钙片",
            productionDate = "2025-03",
            expiryDate = "2027-03",
        ).encode()
    }
}
