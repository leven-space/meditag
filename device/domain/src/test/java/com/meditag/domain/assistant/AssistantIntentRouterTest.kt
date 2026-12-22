package com.meditag.domain.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantIntentRouterTest {

    @Test
    fun `routes explicit home commands`() {
        assertEquals(AssistantDestination.HOME, AssistantIntentRouter.route("回到首页"))
        assertEquals(AssistantDestination.HOME, AssistantIntentRouter.route("返回主页"))
        assertEquals(AssistantDestination.HOME, AssistantIntentRouter.route("请帮我切到桌面"))
    }

    @Test
    fun `routes entry commands`() {
        assertEquals(AssistantDestination.ENTRY, AssistantIntentRouter.route("去录入药品"))
        assertEquals(AssistantDestination.ENTRY, AssistantIntentRouter.route("我要登记一盒新药"))
        assertEquals(AssistantDestination.ENTRY, AssistantIntentRouter.route("打开拍照录药"))
    }

    @Test
    fun `routes recognition commands including standalone tap phrases`() {
        assertEquals(AssistantDestination.RECOGNITION, AssistantIntentRouter.route("碰一碰识别"))
        assertEquals(AssistantDestination.RECOGNITION, AssistantIntentRouter.route("碰一下这个药"))
        assertEquals(AssistantDestination.RECOGNITION, AssistantIntentRouter.route("扫一扫"))
        assertEquals(AssistantDestination.RECOGNITION, AssistantIntentRouter.route("扫个码"))
        assertEquals(AssistantDestination.RECOGNITION, AssistantIntentRouter.route("打开识别药品"))
    }

    @Test
    fun `routes colloquial home command`() {
        assertEquals(AssistantDestination.HOME, AssistantIntentRouter.route("回家"))
    }

    @Test
    fun `routes inventory commands with colloquial verbs`() {
        assertEquals(AssistantDestination.INVENTORY, AssistantIntentRouter.route("打开药箱"))
        assertEquals(AssistantDestination.INVENTORY, AssistantIntentRouter.route("去看看我的药箱"))
        assertEquals(AssistantDestination.INVENTORY, AssistantIntentRouter.route("我要查库存"))
        assertEquals(AssistantDestination.INVENTORY, AssistantIntentRouter.route("查看家里的药"))
    }

    @Test
    fun `medicine questions are not mistaken for navigation`() {
        // 疑问标记句一律不跳转
        assertNull(AssistantIntentRouter.route("药箱里有过期药吗"))
        assertNull(AssistantIntentRouter.route("布洛芬可以和感冒药一起吃吗"))
        assertNull(AssistantIntentRouter.route("这个药怎么吃"))
        assertNull(AssistantIntentRouter.route("怎么录入药品"))
        assertNull(AssistantIntentRouter.route("碰一碰识别怎么用"))
        assertNull(AssistantIntentRouter.route("库存里哪些药快到期了"))
        // 无疑问标记但没有导航结构的用药闲聊
        assertNull(AssistantIntentRouter.route("感冒药饭前吃还是饭后吃"))
        assertNull(AssistantIntentRouter.route("布洛芬一次吃几粒"))
        assertNull(AssistantIntentRouter.route("这个药的禁忌是什么"))
    }

    @Test
    fun `blank and unrelated utterances return null`() {
        assertNull(AssistantIntentRouter.route(""))
        assertNull(AssistantIntentRouter.route("   "))
        assertNull(AssistantIntentRouter.route(null))
        assertNull(AssistantIntentRouter.route("今天天气怎么样"))
    }
}
