package com.mulddae.calendar.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.mulddae.calendar.MainActivity
import com.mulddae.calendar.R
import com.mulddae.calendar.domain.FeedingTimePlanner
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.SunMoonCalculator
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class FeedingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "🎣 피딩타임 알림"
        val body = intent.getStringExtra("body") ?: "곧 피딩타임입니다!"
        val dateStr = intent.getStringExtra("date")
        val key = intent.getStringExtra("key")

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "출조 피딩타임 알림",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(ch)
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            if (dateStr != null) putExtra("extra_date", dateStr)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            (key ?: dateStr).hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tide)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching { nm.notify((key ?: dateStr ?: title).hashCode(), notif) }
    }

    companion object {
        const val CHANNEL_ID = "mulddae_feeding_alarm"
    }
}

/**
 * 재부팅·앱 업데이트·시간 변경 시 예약된 피딩 알림을 다시 등록합니다.
 * (AlarmManager 예약은 재부팅되면 모두 사라지기 때문)
 */
class FeedingAlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                runCatching { FeedingAlarmScheduler.rescheduleAll(context, AppStorage(context)) }
            }
        }
    }
}

sealed class FeedingToggleResult {
    data class Scheduled(val entry: FeedingAlarmEntry) : FeedingToggleResult()
    object Cancelled : FeedingToggleResult()
    data class AlreadyPassed(val timeLabel: String) : FeedingToggleResult()
}

object FeedingAlarmScheduler {

    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    fun toggleAlarm(
        context: Context,
        storage: AppStorage,
        date: LocalDate,
        point: FishingPoint,
        isMorning: Boolean
    ): FeedingToggleResult {
        val key = "${date}_${isMorning}"
        val current = storage.getFeedingAlarms().toMutableList()
        if (current.any { it.key == key }) {
            cancelPendingIntent(context, key)
            current.removeAll { it.key == key }
            storage.saveFeedingAlarms(current)
            return FeedingToggleResult.Cancelled
        }

        val lunarDay = MulddaeCalculator.toLunar(date).day
        val sun = SunMoonCalculator.calculate(date, point.lat, point.lon, lunarDay)
        val tideExtremes = storage.getTideDay(point.stationCode, date)?.extremes.orEmpty()
        val plan = FeedingTimePlanner.plan(tideExtremes, sun.sunrise, sun.sunset, isMorning)

        val triggerMs = ZonedDateTime.of(date, plan.time, seoul).toInstant().toEpochMilli()
        val hhmm = String.format("%02d:%02d", plan.time.hour, plan.time.minute)
        if (triggerMs <= System.currentTimeMillis()) {
            return FeedingToggleResult.AlreadyPassed("${date.monthValue}/${date.dayOfMonth} $hhmm")
        }

        val entry = FeedingAlarmEntry(
            key = key,
            date = date.toString(),
            pointName = point.name,
            isMorning = isMorning,
            triggerAtEpochMs = triggerMs,
            message = "${point.name} ${plan.reasonLabel} ($hhmm) 알림",
            title = if (isMorning) "🌅 ${plan.reasonLabel}" else "🌙 ${plan.reasonLabel}"
        )
        current.add(entry)
        storage.saveFeedingAlarms(current)
        schedule(context, entry)
        return FeedingToggleResult.Scheduled(entry)
    }

    /** 지난 알림은 정리하고, 남은 알림은 다시 예약합니다. */
    fun rescheduleAll(context: Context, storage: AppStorage) {
        val now = System.currentTimeMillis()
        val all = storage.getFeedingAlarms()
        val upcoming = all.filter { it.triggerAtEpochMs > now }
        if (upcoming.size != all.size) storage.saveFeedingAlarms(upcoming)
        upcoming.forEach { schedule(context, it) }
    }

    private fun schedule(context: Context, entry: FeedingAlarmEntry) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPendingIntent(context, entry)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAtEpochMs, pi) }
    }

    private fun buildPendingIntent(context: Context, entry: FeedingAlarmEntry): PendingIntent {
        val title = entry.title.ifBlank { if (entry.isMorning) "🌅 피딩타임 알림" else "🌙 피딩타임 알림" }
        val intent = Intent(context, FeedingAlarmReceiver::class.java).apply {
            putExtra("title", title)
            putExtra("body", "${entry.pointName} 피딩타임 30분 전입니다!")
            putExtra("date", entry.date)
            putExtra("key", entry.key)
        }
        return PendingIntent.getBroadcast(
            context,
            entry.key.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelPendingIntent(context: Context, key: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context,
            key.hashCode(),
            Intent(context, FeedingAlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
        pi.cancel()
    }
}
