package com.meditag.data.local

import com.meditag.domain.model.DrugInstruction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalInstructionCacheTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `put then get returns cached instruction and survives new instance`() = runBlocking {
        val root = temp.newFolder("meditag")
        val cache = LocalInstructionCache(root)
        val instruction = DrugInstruction(name = "阿托伐他汀钙片", usage = "每日一次", confidence = 0.9f)
        val key = LocalInstructionCache.keyOf(name = "阿托伐他汀钙片", code = null)!!

        cache.put(key, instruction, nowMs = 1_000L)

        val hit = LocalInstructionCache(root).get(key, nowMs = 2_000L)
        assertEquals(instruction, hit)
    }

    @Test
    fun `expired entry is ignored`() = runBlocking {
        val root = temp.newFolder("meditag")
        val cache = LocalInstructionCache(root)
        val key = "name:布洛芬"
        cache.put(key, DrugInstruction(name = "布洛芬"), nowMs = 1_000L)

        assertNull(cache.get(key, nowMs = 1_000L + LocalInstructionCache.TTL_MS + 1))
    }

    @Test
    fun `key prefers trace code then normalized name`() {
        assertEquals("code:690123", LocalInstructionCache.keyOf(" 阿托伐他汀 ", " 690123 "))
        assertEquals("name:阿托伐他汀", LocalInstructionCache.keyOf(" 阿托伐他汀 ", "  "))
        assertNull(LocalInstructionCache.keyOf("  ", null))
    }

    @Test
    fun `put keeps at most max entries`() = runBlocking {
        val root = temp.newFolder("meditag")
        val cache = LocalInstructionCache(root)
        repeat(LocalInstructionCache.MAX_ENTRIES + 5) { index ->
            cache.put("name:药$index", DrugInstruction(name = "药$index"), nowMs = index.toLong())
        }
        assertNull(cache.get("name:药0", nowMs = 10_000L))
        assertEquals("药104", cache.get("name:药104", nowMs = 10_000L)?.name)
    }
}
