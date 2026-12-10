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
import com.mulddae.calendar.domain.SunMoonCalculator
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class FeedingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "🎣 피딩타임 알림"
        val body = intent.getStringExtra("body") ?: "곧 피딩타임입니다!"
        val dateStr = intent.getStringExtra("date")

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
        }
        val pi = PendingIntent.getActivity(
            context,
            dateStr.hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify((dateStr ?: title).hashCode(), notif)
    }

    companion object {
        const val CHANNEL_ID = "mulddae_feeding_alarm"
    }
}

object FeedingAlarmScheduler {

    fun toggleAlarm(
        context: Context,
        storage: AppStorage,
        date: LocalDate,
        point: FishingPoint,
        isMorning: Boolean
    ): FeedingAlarmEntry? {
        val key = "${date}_${isMorning}"
        val current = storage.getFeedingAlarms().toMutableList()
        val existing = current.find { it.key == key }
        if (existing != null) {
            cancelPendingIntent(context, key)
            current.removeAll { it.key == key }
            storage.saveFeedingAlarms(current)
            return null
        }

        val seoul = ZoneId.of("Asia/Seoul")
        val sun = SunMoonCalculator.calculate(date, point.lat, point.lon, 1)
        val tideExtremes = storage.getTideDay(point.stationCode, date)?.extremes.orEmpty()

        val (targetTime, reasonLabel) = if (isMorning) {
            val morningExtremes = tideExtremes.mapNotNull { ex ->
                parseLocalTime(ex.time)?.let { t -> ex to t }
            }.filter { (_, t) -> !t.isBefore(LocalTime.of(5, 0)) && !t.isAfter(LocalTime.of(11, 30)) }

            val chosen = morningExtremes.minByOrNull { (_, t) ->
                abs(t.toSecondOfDay() - sun.sunrise.toSecondOfDay())
            }
            if (chosen != null) {
                val (ex, t) = chosen
                val kind = if (ex.isHigh) "만조" else "간조"
                t.minusMinutes(30) to "오전 $kind 물돌이 피딩"
            } else {
                sun.sunrise.minusMinutes(30) to "새벽 일출 피딩"
            }
        } else {
            val eveningExtremes = tideExtremes.mapNotNull { ex ->
                parseLocalTime(ex.time)?.let { t -> ex to t }
            }.filter { (_, t) -> !t.isBefore(LocalTime.of(14, 0)) && !t.isAfter(LocalTime.of(20, 30)) }

            val chosen = eveningExtremes.minByOrNull { (_, t) ->
                abs(t.toSecondOfDay() - sun.sunset.toSecondOfDay())
            }
            if (chosen != null) {
                val (ex, t) = chosen
                val kind = if (ex.isHigh) "만조" else "간조"
                t.minusMinutes(30) to "오후 $kind 물돌이 피딩"
            } else {
                sun.sunset.minusMinutes(30) to "일몰 피딩"
            }
        }

        val triggerZdt = ZonedDateTime.of(date, targetTime, seoul)
        val triggerMs = triggerZdt.toInstant().toEpochMilli()
        val hhmm = String.format("%02d:%02d", targetTime.hour, targetTime.minute)
        val msg = "${point.name} $reasonLabel ($hhmm) 알림"

        val entry = FeedingAlarmEntry(
            key = key,
            date = date.toString(),
            pointName = point.name,
            isMorning = isMorning,
            triggerAtEpochMs = triggerMs,
            message = msg
        )
        current.add(entry)
        storage.saveFeedingAlarms(current)

        if (triggerMs > System.currentTimeMillis()) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = buildPendingIntent(context, entry, reasonLabel)
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi) }
        }
        return entry
    }

    private fun parseLocalTime(hhmm: String): LocalTime? {
        val parts = hhmm.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return runCatching { LocalTime.of(h, m) }.getOrNull()
    }

    private fun buildPendingIntent(context: Context, entry: FeedingAlarmEntry, reasonLabel: String): PendingIntent {
        val intent = Intent(context, FeedingAlarmReceiver::class.java).apply {
            putExtra("title", if (entry.isMorning) "🌅 $reasonLabel" else "🌙 $reasonLabel")
            putExtra("body", "${entry.pointName} 피딩타임 30분 전입니다!")
            putExtra("date", entry.date)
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
    }
}
