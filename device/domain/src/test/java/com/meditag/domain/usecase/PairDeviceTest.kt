package com.meditag.domain.usecase

import com.meditag.domain.model.PairedDevice
import com.meditag.domain.repository.DeviceAuthRepository
import com.meditag.domain.repository.DeviceNotBoundException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class PairDeviceTest {

    private class FakeRepository : DeviceAuthRepository {
        var paired: PairedDevice? = null
        var lastCode: String? = null
        override fun isPaired(): Boolean = paired != null
        override suspend fun pair(code: String, deviceName: String, model: String): PairedDevice {
            lastCode = code
            return PairedDevice("d1", "fam-1", deviceName).also { paired = it }
        }
        override fun clear() {
            paired = null
        }
    }

    @Test
    fun rejects_non_six_digit_code_without_calling_repository() = runBlocking {
        val repo = FakeRepository()
        try {
            PairDevice(repo)("12ab", "手机", "Note")
            fail("应当提示配对码格式错误")
        } catch (e: DeviceNotBoundException) {
            assertEquals("请输入家人给您的 6 位数字", e.message)
        }
        assertEquals(null, repo.lastCode)
    }

    @Test
    fun trims_code_and_uses_default_name() = runBlocking {
        val repo = FakeRepository()
        val result = PairDevice(repo)(" 482913 ", "  ", " Redmi ")

        assertEquals("482913", repo.lastCode)
        assertEquals("安心药盒", result.name)
        assertEquals("fam-1", result.familyId)
    }
}
