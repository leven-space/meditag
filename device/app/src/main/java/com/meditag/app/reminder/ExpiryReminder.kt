package com.meditag.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.meditag.app.MainActivity
import com.meditag.app.R
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.usecase.BuildExpiryReminderNotice
import com.meditag.domain.usecase.QueryMedicineInventory
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

/** 临期/过期本地提醒：每天上午 9 点检查一次，有风险药品才发通知（点开直达「我的药箱」）。 */
object ExpiryReminderScheduler {

    private const val REMINDER_REQUEST_CODE = 4201
    private const val REMINDER_HOUR = 9

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ExpiryReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REMINDER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val triggerAt = nextReminderTime()
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
    }

    private fun nextReminderTime(): Long {
        val now = Calendar.getInstance()
        val target = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, REMINDER_HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (!target.after(now)) target.add(Calendar.DAY_OF_YEAR, 1)
        return target.timeInMillis
    }
}

@AndroidEntryPoint
class ExpiryReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var medicineRepository: MedicineRepository

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val inventory = QueryMedicineInventory(medicineRepository)()
                val text = BuildExpiryReminderNotice()(inventory.summary)
                if (text != null) {
                    ReminderNotifications.notifyExpiry(context.applicationContext, text)
                }
            } catch (_: Exception) {
                // 读取失败不打扰用户；下一天的闹钟继续调度
            } finally {
                ExpiryReminderScheduler.schedule(context.applicationContext)
                pendingResult.finish()
            }
        }
    }
}

/** 开机后重建每日提醒闹钟（AlarmManager 闹钟在重启后会被清空）。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ExpiryReminderScheduler.schedule(context.applicationContext)
        }
    }
}

object ReminderNotifications {

    const val EXTRA_OPEN_INVENTORY = "meditag_open_inventory"
    private const val CHANNEL_ID = "expiry_reminder"
    private const val NOTIFICATION_ID = 4201

    fun notifyExpiry(context: Context, text: String) {
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_OPEN_INVENTORY, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("药箱提醒")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "药品过期提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "药箱里有药品已过期或快到期时提醒"
        }
        manager.createNotificationChannel(channel)
    }
}
