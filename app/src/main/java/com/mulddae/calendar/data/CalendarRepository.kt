package com.mulddae.calendar.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.mulddae.calendar.domain.EventDays
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class DeviceCalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String = "",
    val writable: Boolean = false
) {
    /** 삼성 계정 캘린더 여부 (삼성 캘린더 앱의 기본 저장소) */
    val isSamsung: Boolean get() = accountType == SAMSUNG_ACCOUNT_TYPE

    companion object {
        const val SAMSUNG_ACCOUNT_TYPE = "com.osp.app.signin"
    }
}

/** 출조 일정 저장용 입력값 */
data class TripEventDraft(
    val eventId: Long?, // null이면 새 일정
    val title: String,
    val description: String?,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val location: String? = null
)

class CalendarRepository(private val context: Context) {

    private val seoulZone = ZoneId.of("Asia/Seoul")

    fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** 저장할 캘린더 결정: 설정값 → 삼성 계정 → 로컬 → 첫 번째 쓰기 가능 캘린더 */
    fun resolveWriteCalendar(preferredId: Long): DeviceCalendarInfo? {
        val writable = getDeviceCalendars().filter { it.writable }
        return writable.firstOrNull { it.id == preferredId }
            ?: writable.firstOrNull { it.isSamsung }
            ?: writable.firstOrNull { it.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL }
            ?: writable.firstOrNull()
    }

    /** 새 일정이면 생성, eventId가 있으면 수정. 성공 시 이벤트 ID 반환 */
    fun saveEvent(calendarId: Long, draft: TripEventDraft): Long? {
        if (!hasWritePermission()) return null
        val values = ContentValues().apply {
            put(CalendarContract.Events.TITLE, draft.title)
            draft.description?.let { put(CalendarContract.Events.DESCRIPTION, it) }
            draft.location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
            put(CalendarContract.Events.DTSTART, draft.startMillis)
            put(CalendarContract.Events.DTEND, draft.endMillis)
            put(CalendarContract.Events.ALL_DAY, if (draft.allDay) 1 else 0)
            // 종일 일정은 UTC 자정 기준으로 저장해야 날짜가 밀리지 않음
            put(CalendarContract.Events.EVENT_TIMEZONE, if (draft.allDay) "UTC" else "Asia/Seoul")
        }
        return runCatching {
            if (draft.eventId == null) {
                values.put(CalendarContract.Events.CALENDAR_ID, calendarId)
                val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                uri?.let { ContentUris.parseId(it) }
            } else {
                val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, draft.eventId)
                val rows = context.contentResolver.update(uri, values, null, null)
                if (rows > 0) draft.eventId else null
            }
        }.getOrNull()
    }

    fun deleteEvent(eventId: Long): Boolean {
        if (!hasWritePermission()) return false
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    /** 일정 메모·장소 조회 — 수정 화면 초기값용 (메모, 장소) */
    fun getEventDetails(eventId: Long): Pair<String?, String?> {
        if (!hasReadPermission()) return null to null
        return runCatching {
            context.contentResolver.query(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                arrayOf(CalendarContract.Events.DESCRIPTION, CalendarContract.Events.EVENT_LOCATION),
                null,
                null,
                null
            )?.use { c -> if (c.moveToNext()) c.getString(0) to c.getString(1) else null }
        }.getOrNull() ?: (null to null)
    }

    fun getDeviceCalendars(): List<DeviceCalendarInfo> {
        if (!hasReadPermission()) return emptyList()
        val result = mutableListOf<DeviceCalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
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
                val typeIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                val levelIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
                while (cursor.moveToNext()) {
                    result += DeviceCalendarInfo(
                        id = cursor.getLong(idIdx),
                        displayName = cursor.getString(nameIdx) ?: "캘린더",
                        accountName = cursor.getString(accIdx) ?: "",
                        accountType = cursor.getString(typeIdx) ?: "",
                        writable = cursor.getInt(levelIdx) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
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
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.RRULE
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
                val rruleIdx = cursor.getColumnIndex(CalendarContract.Instances.RRULE)

                while (cursor.moveToNext()) {
                    val calId = cursor.getLong(calIdIdx)
                    if (selectedCalendarIds.isNotEmpty() && calId !in selectedCalendarIds) continue
                    val title = cursor.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: "(제목 없음)"
                    val begin = cursor.getLong(beginIdx)
                    val end = cursor.getLong(endIdx)
                    val allDay = cursor.getInt(allDayIdx) == 1
                    val item = CalendarEventItem(
                        id = cursor.getLong(evIdIdx),
                        calendarId = calId,
                        title = title,
                        startMillis = begin,
                        endMillis = end,
                        allDay = allDay,
                        isRecurring = rruleIdx >= 0 && !cursor.getString(rruleIdx).isNullOrBlank()
                    )
                    // 여러 날에 걸친 일정(2박3일 출조 등)은 걸친 모든 날짜에 표시
                    EventDays.datesFor(begin, end, allDay, seoulZone, startDate, endDate).forEach { d ->
                        map.getOrPut(d) { mutableListOf() }.add(item)
                    }
                }
            }
        }
        return map
    }
}
