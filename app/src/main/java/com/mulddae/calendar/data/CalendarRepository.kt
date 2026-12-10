package com.mulddae.calendar.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class DeviceCalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String
)

class CalendarRepository(private val context: Context) {

    private val seoulZone = ZoneId.of("Asia/Seoul")

    fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun getDeviceCalendars(): List<DeviceCalendarInfo> {
        if (!hasReadPermission()) return emptyList()
        val result = mutableListOf<DeviceCalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME
        )
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                while (cursor.moveToNext()) {
                    result += DeviceCalendarInfo(
                        id = cursor.getLong(idIdx),
                        displayName = cursor.getString(nameIdx) ?: "캘린더",
                        accountName = cursor.getString(accIdx) ?: ""
                    )
                }
            }
        }
        return result
    }

    /**
     * 지정된 월의 일정을 날짜별로 묶어 반환합니다.
     * 권한이 없거나 오류 시 빈 맵을 반환하며 앱은 정상 동작합니다.
     */
    fun getEventsForMonth(
        month: YearMonth,
        selectedCalendarIds: Set<Long>
    ): Map<LocalDate, List<CalendarEventItem>> {
        if (!hasReadPermission()) return emptyMap()
        val startDate = month.atDay(1).minusDays(7)
        val endDate = month.atEndOfMonth().plusDays(7)
        val startMs = startDate.atStartOfDay(seoulZone).toInstant().toEpochMilli()
        val endMs = endDate.plusDays(1).atStartOfDay(seoulZone).toInstant().toEpochMilli()

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, startMs)
        ContentUris.appendId(uriBuilder, endMs)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY
        )

        val map = mutableMapOf<LocalDate, MutableList<CalendarEventItem>>()
        runCatching {
            context.contentResolver.query(
                uriBuilder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val evIdIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
                val calIdIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
                val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)

                while (cursor.moveToNext()) {
                    val calId = cursor.getLong(calIdIdx)
                    if (selectedCalendarIds.isNotEmpty() && calId !in selectedCalendarIds) continue
                    val title = cursor.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: "(제목 없음)"
                    val begin = cursor.getLong(beginIdx)
                    val end = cursor.getLong(endIdx)
                    val allDay = cursor.getInt(allDayIdx) == 1
                    val eventDate = if (allDay) {
                        Instant.ofEpochMilli(begin).atZone(ZoneId.of("UTC")).toLocalDate()
                    } else {
                        Instant.ofEpochMilli(begin).atZone(seoulZone).toLocalDate()
                    }
                    map.getOrPut(eventDate) { mutableListOf() }.add(
                        CalendarEventItem(
                            id = cursor.getLong(evIdIdx),
                            calendarId = calId,
                            title = title,
                            startMillis = begin,
                            endMillis = end,
                            allDay = allDay
                        )
                    )
                }
            }
        }
        return map
    }
}
