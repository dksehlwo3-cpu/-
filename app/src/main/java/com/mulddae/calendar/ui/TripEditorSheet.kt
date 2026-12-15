package com.mulddae.calendar.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mulddae.calendar.data.CalendarEventItem
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.TripTemplates
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** 일정 편집 요청: event가 null이면 새 일정 */
data class TripEditorRequest(val date: LocalDate, val event: CalendarEventItem? = null)

/**
 * 평범한 일정 입력 시트: 제목 · 날짜 · 시간 · 장소.
 * 장소로 낚시 포인트를 고르면 제목 자동 제안 + 물때·간만조·추천 시간대 메모를 붙일 수 있습니다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripEditorSheet(
    request: TripEditorRequest,
    uiState: MainUiState,
    infoProvider: (LocalDate, FishingPoint) -> TripInfo,
    detailsProvider: (Long) -> Pair<String?, String?>,
    onSave: (eventId: Long?, date: LocalDate, title: String, description: String?, location: String?, startMin: Int, endMin: Int, allDay: Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onPermissionResult: () -> Unit,
    onDismiss: () -> Unit
) {
    val seoul = ZoneId.of("Asia/Seoul")
    val event = request.event
    val isEdit = event != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initDate = remember(request) {
        when {
            event == null -> request.date
            event.allDay -> Instant.ofEpochMilli(event.startMillis).atZone(ZoneOffset.UTC).toLocalDate()
            else -> Instant.ofEpochMilli(event.startMillis).atZone(seoul).toLocalDate()
        }
    }
    val details = remember(request) { event?.let { detailsProvider(it.id) } ?: (null to null) }

    var date by remember(request) { mutableStateOf(initDate) }
    var allDay by remember(request) { mutableStateOf(event?.allDay ?: false) }
    var startMin by remember(request) {
        mutableIntStateOf(
            if (event == null || event.allDay) 6 * 60
            else Instant.ofEpochMilli(event.startMillis).atZone(seoul).let { it.hour * 60 + it.minute }
        )
    }
    var endMin by remember(request) {
        mutableIntStateOf(
            if (event == null || event.allDay) 12 * 60
            else ChronoUnit.MINUTES.between(initDate.atStartOfDay(seoul), Instant.ofEpochMilli(event.endMillis).atZone(seoul)).toInt()
        )
    }
    var title by remember(request) { mutableStateOf(event?.title ?: "") }
    var titleTouched by remember(request) { mutableStateOf(isEdit) }
    var point by remember(request) {
        mutableStateOf(details.second?.let { loc -> uiState.points.firstOrNull { it.name == loc } })
    }
    var customPlace by remember(request) {
        mutableStateOf(details.second?.takeIf { loc -> uiState.points.none { it.name == loc } } ?: "")
    }
    var includeTideMemo by remember(request) { mutableStateOf(!isEdit) }
    var showDatePicker by remember { mutableStateOf(false) }
    var timePickFor by remember { mutableStateOf<String?>(null) } // "start" | "end"
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf(false) }

    // 포인트(없으면 현재 선택 포인트) 기준 일출·일몰·물때 정보
    val info = remember(date, point?.id, uiState.selectedPoint.id, uiState.timeWindow) {
        infoProvider(date, point ?: uiState.selectedPoint)
    }

    fun choosePoint(p: FishingPoint?) {
        point = p
        if (p != null) {
            customPlace = ""
            if (!titleTouched) title = infoProvider(date, p).title
        }
    }

    fun doSave() {
        val desc = if (point != null && includeTideMemo) info.description else null
        val loc = point?.name ?: customPlace.takeIf { it.isNotBlank() }
        val finalTitle = title.ifBlank { loc?.let { "$it 일정" } ?: "일정" }
        onSave(event?.id, date, finalTitle, desc, loc, startMin, endMin, allDay)
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        onPermissionResult()
        if (pendingSave && result[Manifest.permission.WRITE_CALENDAR] == true) doSave()
        pendingSave = false
    }

    val lunar = MulddaeCalculator.toLunar(date)
    val mode = (point ?: uiState.selectedPoint).resolveMulddaeMode(uiState.settings.globalMulddaePref)
    val mulddae = MulddaeCalculator.mulddae(lunar.day, mode)
    val readOnly = event?.isRecurring == true
    val today = LocalDate.now(seoul)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (isEdit) "일정 수정" else "일정 추가", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    titleTouched = true
                },
                label = { Text("제목") },
                placeholder = { Text("예: 사량도 출조, 장비 점검") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // 날짜
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("날짜", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { date = date.minusDays(1) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "전날")
                    }
                    OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${date.monthValue}월 ${date.dayOfMonth}일 (${weekdayKo(date.dayOfWeek.value)}) · ${mulddae.name} ${MulddaeCalculator.moonPhaseEmoji(lunar.day)}",
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { date = date.plusDays(1) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "다음날")
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
                    val sun = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                    listOf("오늘" to today, "내일" to today.plusDays(1), "토요일" to sat, "일요일" to sun).forEach { (lbl, d) ->
                        FilterChip(selected = date == d, onClick = { date = d }, label = { Text(lbl) })
                    }
                }
            }

            // 시간
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("시간", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Text("종일", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = allDay, onCheckedChange = { allDay = it })
                }
                if (!allDay) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { timePickFor = "start" }, modifier = Modifier.weight(1f)) {
                            Text(TripTemplates.formatMin(startMin), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("  →  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { timePickFor = "end" }, modifier = Modifier.weight(1f)) {
                            Text(TripTemplates.formatMin(endMin), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        fun setStart(m: Int) {
                            val dur = (endMin - startMin).coerceAtLeast(60)
                            startMin = m.coerceIn(0, 1410)
                            endMin = startMin + dur
                        }
                        AssistChip(onClick = { setStart(floor30(info.sunriseMin - 60)) }, label = { Text("일출 1시간 전 ${TripTemplates.formatMin(floor30(info.sunriseMin - 60))}") })
                        AssistChip(onClick = { setStart(floor30(info.sunriseMin)) }, label = { Text("일출 ${TripTemplates.formatMin(info.sunriseMin)}") })
                        info.bestWindow?.let { w ->
                            AssistChip(
                                onClick = {
                                    startMin = w.startHour * 60
                                    endMin = w.endHour * 60
                                },
                                label = { Text("⭐ 추천 ${w.label()}") }
                            )
                        }
                        AssistChip(onClick = { endMin = startMin + 4 * 60 }, label = { Text("+4시간") })
                        AssistChip(onClick = { endMin = startMin + 8 * 60 }, label = { Text("+8시간") })
                        AssistChip(
                            onClick = { endMin = maxOf(startMin + 30, ceil30(info.sunsetMin)) },
                            label = { Text("일몰까지 ${TripTemplates.formatMin(info.sunsetMin)}") }
                        )
                    }
                }
            }

            // 장소
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("장소", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = point == null, onClick = { choosePoint(null) }, label = { Text("직접 입력") })
                    uiState.points.forEach { p ->
                        FilterChip(
                            selected = point?.id == p.id,
                            onClick = { choosePoint(p) },
                            label = { Text("📍 ${p.name}", maxLines = 1) }
                        )
                    }
                }
                if (point == null) {
                    OutlinedTextField(
                        value = customPlace,
                        onValueChange = { customPlace = it },
                        placeholder = { Text("예: 통영 척포항, 낚시점") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 낚시 포인트를 골랐을 때만: 물때 메모
            if (point != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isEdit) "물때 정보로 메모 바꾸기" else "물때 정보 메모에 넣기",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = includeTideMemo, onCheckedChange = { includeTideMemo = it })
                    }
                    if (includeTideMemo) {
                        Text(
                            text = info.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 8
                        )
                    }
                }
            } else if (isEdit && !details.first.isNullOrBlank()) {
                Text(
                    text = details.first ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 6
                )
            }

            Text(
                text = "저장 위치: ${uiState.writeCalendar?.displayName ?: "삼성 캘린더(자동)"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (readOnly) {
                Text(
                    text = "반복 일정은 전체 반복이 바뀔 수 있어 여기서는 수정·삭제하지 않습니다. 삼성 캘린더에서 수정하세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isEdit) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !readOnly) {
                        Text("삭제", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("취소") }
                Spacer(Modifier.width(6.dp))
                Button(
                    enabled = !readOnly,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    onClick = {
                        if (uiState.hasCalendarWritePermission) {
                            doSave()
                        } else {
                            pendingSave = true
                            permLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                        }
                    }
                ) { Text("저장") }
            }
        }
    }

    if (showDatePicker) {
        val dps = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dps.selectedDateMillis?.let { ms ->
                        date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("취소") } }
        ) {
            DatePicker(state = dps)
        }
    }

    timePickFor?.let { which ->
        val initial = if (which == "start") startMin else endMin
        TimePickDialog(
            initialMin = initial,
            onDismiss = { timePickFor = null },
            onConfirm = { picked ->
                if (which == "start") {
                    val dur = (endMin - startMin).coerceAtLeast(60)
                    startMin = picked
                    endMin = picked + dur
                } else {
                    // 시작보다 이르면 다음날로 간주 (야간 출조)
                    endMin = if (picked <= startMin) picked + 1440 else picked
                }
                timePickFor = null
            }
        )
    }

    if (confirmDelete && event != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("일정 삭제") },
            text = { Text("'${event.title}' 일정을 캘린더에서 삭제할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(event.id)
                }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePickDialog(initialMin: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val norm = ((initialMin % 1440) + 1440) % 1440
    val state = rememberTimePickerState(initialHour = norm / 60, initialMinute = norm % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("확인") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
        text = { TimePicker(state = state) }
    )
}

private fun floor30(m: Int) = Math.floorDiv(m, 30) * 30
private fun ceil30(m: Int) = -Math.floorDiv(-m, 30) * 30
