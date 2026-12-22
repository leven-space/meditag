package com.meditag.domain.repository

/**
 * 本地过期提醒调度端口（领域层不依赖 Android AlarmManager）：
 * app 层提供实现，设置变更/开机/每日触发后据此重建闹钟。
 */
interface ReminderScheduler {

    /**
     * 按当前通用设置重建每日闹钟：
     * 提醒开启时排到下一个设定时刻（当天已过则明天），关闭时取消已排闹钟。
     */
    fun reschedule()

    /**
     * 立即执行一次过期/临期检查，有风险药品时发送通知。
     * 供提醒接收器与设置页「立即检查/测试通知」复用；返回是否真的发出了通知。
     */
    suspend fun runExpiryCheckAndNotify(): Boolean
}
