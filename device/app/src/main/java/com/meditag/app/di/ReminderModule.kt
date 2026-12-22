package com.meditag.app.di

import com.meditag.app.reminder.AndroidReminderScheduler
import com.meditag.domain.repository.ReminderScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 本地过期提醒调度端口装配：domain 只认接口，AlarmManager/通知实现留在 app 层。 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ReminderModule {

    @Binds
    @Singleton
    abstract fun bindReminderScheduler(impl: AndroidReminderScheduler): ReminderScheduler
}
