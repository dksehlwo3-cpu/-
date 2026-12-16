package com.mulddae.calendar.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mulddae.calendar.data.CatchItem
import com.mulddae.calendar.data.CatchLog
import com.mulddae.calendar.data.ConditionSnapshot
import com.mulddae.calendar.data.DeeperScan
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.domain.CatchAnalysis
import com.mulddae.calendar.domain.DepthAnalysis
import com.mulddae.calendar.domain.FishingStyle
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.TidePhase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.cos

private val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")

private val COMMON_SPECIES = listOf(
    "감성돔", "참돔", "볼락", "우럭", "열기", "농어", "벵에돔", "부시리", "방어",
    "갈치", "대구", "학공치", "쥐노래미", "도다리", "무늬오징어", "갑오징어", "호래기", "주꾸미", "문어", "한치"
)

/** 조과 기록 시트 요청 (log가 있으면 수정, 스캔 정보가 있으면 위치·시각·수심 미리 채움) */
data class CatchEditorRequest(
    val log: CatchLog? = null,
    val fromScan: DeeperScan? = null
)

@Composable
fun CatchScreen(
    uiState: MainUiState,
    snapshotProvider: (Long, FishingPoint?) -> ConditionSnapshot,
    onSaveCatch: (CatchLog) -> Unit,
    onDeleteCatch: (String) -> Unit,
    onImportDeeper: (Uri) -> Unit,
    onDeleteScan: (String) -> Unit,
    onAddPointFromScan: (DeeperScan, String) -> Unit,
    onConsumeNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pane by remember { mutableIntStateOf(0) }
    var editor by remember { mutableStateOf<CatchEditorRequest?>(null) }
    var openScanId by remember { mutableStateOf<String?>(null) }

    // 공유받기로 가져온 스캔은 바로 열기
    LaunchedEffect(uiState.pendingScanId) {
        val id = uiState.pendingScanId
        if (id != null) {
            pane = 1
            openScanId = id
            onConsumeNavigation()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("조과", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                SegmentedToggle(
                    options = listOf("📒 조과 일지 ${uiState.catchLogs.size}", "📡 디퍼 스캔 ${uiState.deeperScans.size}"),
                    selectedIndex = pane,
                    onSelect = { pane = it }
                )
            }
            if (pane == 0) {
                LogsPane(uiState = uiState, onOpen = { editor = CatchEditorRequest(log = it) })
            } else {
                ScansPane(uiState = uiState, onImport = onImportDeeper, onOpen = { openScanId = it.id })
            }
        }
        if (pane == 0) {
            ExtendedFloatingActionButton(
                onClick = { editor = CatchEditorRequest() },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("조과 기록") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )
        }
    }

    editor?.let { req ->
        CatchEditorSheet(
            request = req,
            uiState = uiState,
            snapshotProvider = snapshotProvider,
            onSave = {
                onSaveCatch(it)
                editor = null
                pane = 0
            },
            onDelete = {
                onDeleteCatch(it)
                editor = null
            },
            onDismiss = { editor = null }
        )
    }

    openScanId?.let { id ->
        val scan = uiState.deeperScans.firstOrNull { it.id == id }
        if (scan == null) {
            openScanId = null
        } else {
            ScanDetailSheet(
                scan = scan,
                uiState = uiState,
                snapshotProvider = snapshotProvider,
                onAddPoint = { name -> onAddPointFromScan(scan, name) },
                onLogCatch = {
                    openScanId = null
                    pane = 0
                    editor = CatchEditorRequest(fromScan = scan)
                },
                onDelete = {
                    onDeleteScan(scan.id)
                    openScanId = null
                },
                onDismiss = { openScanId = null }
            )
        }
    }
}

// ------------------------------------------------------------------ 조과 일지

@Composable
private fun LogsPane(uiState: MainUiState, onOpen: (CatchLog) -> Unit) {
    val logs = uiState.catchLogs
    val patterns = remember(logs) { CatchAnalysis.patterns(logs) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (logs.isEmpty()) {
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("🎣 첫 조과를 기록해 보세요", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "어종·마릿수만 넣으면 그 시각의 물때(몇물)·들물/날물 국면·수온·파고·바람이 자동으로 함께 저장됩니다. " +
                                "기록이 쌓이면 '내가 잘 잡은 조건'을 분석해 출조 추천 순위에도 반영해 드려요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                val totalFish = logs.sumOf { it.totalCount }
                val topSpecies = logs.flatMap { it.items }
                    .groupBy { it.species }
                    .mapValues { (_, list) -> list.sumOf { it.count } }
                    .maxByOrNull { it.value }
                val topPlace = logs.map { it.placeName.trim() }
                    .filter { it.isNotEmpty() }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("내 조과 요약", trailing = "출조 ${logs.size}회")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                    .padding(10.dp)
                            ) {
                                Text("누적 조과", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${totalFish}마리", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                    .padding(10.dp)
                            ) {
                                Text("최다 어종", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = topSpecies?.let { "${it.key} ${it.value}마리" } ?: "-",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                    .padding(10.dp)
                            ) {
                                Text("단골 포인트", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = topPlace?.key ?: "-",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle("내 조과 패턴", trailing = "기록 ${logs.size}건")
                        if (logs.size < 3) {
                            Text(
                                "기록이 3건 이상 쌓이면 패턴이 더 정확해져요.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        patterns.take(4).forEach { p ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "🐟 ${p.species} · ${p.total}마리 (${p.trips}회)" + (p.bestSizeCm?.let { " · 최대 ${it.toInt()}cm" } ?: ""),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                val parts = listOfNotNull(
                                    p.topPhases.takeIf { it.isNotEmpty() }?.joinToString(", ") { "${it.first} ${it.second}회" },
                                    p.mulddaeRange?.let { "물때 $it" },
                                    p.bestHours,
                                    p.tempRange?.let { "수온 $it" },
                                    p.topPlaces.firstOrNull()?.first?.let { "주로 $it" }
                                )
                                Text(
                                    text = parts.joinToString(" · "),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            items(logs, key = { it.id }) { log -> LogCard(log = log, onClick = { onOpen(log) }) }
        }
    }
}

@Composable
private fun LogCard(log: CatchLog, onClick: () -> Unit) {
    val dt = Instant.ofEpochMilli(log.epochMs).atZone(SEOUL)
    val snap = log.snapshot
    val styleColor = if (log.style == FishingStyle.ROCK_BREAKWATER.name) OceanColors.Rock else OceanColors.Boat
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${dt.monthValue}/${dt.dayOfMonth}(${weekdayKo(dt.dayOfWeek.value)}) ${String.format("%02d:%02d", dt.hour, dt.minute)}",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (log.style == FishingStyle.ROCK_BREAKWATER.name) "갯바위" else "선상",
                    fontSize = 11.sp,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(styleColor)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
                Spacer(Modifier.weight(1f))
                Text("📍 ${log.placeName}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (log.items.isEmpty() || log.totalCount == 0) {
                Text("꽝 (기록만)", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    text = log.items.filter { it.count > 0 }.joinToString("  ") { item ->
                        "${item.species} ${item.count}" + (item.maxSizeCm?.let { "(${it.toInt()}cm)" } ?: "")
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = snapshotLine(snap),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (log.photoUris.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    log.photoUris.take(4).forEach { u ->
                        AsyncImage(
                            model = Uri.parse(u),
                            contentDescription = "조과 사진",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                }
            }
            if (log.bait.isNotBlank() || log.memo.isNotBlank()) {
                Text(
                    text = listOf(log.bait.takeIf { it.isNotBlank() }?.let { "채비·미끼: $it" }, log.memo.takeIf { it.isNotBlank() })
                        .filterNotNull().joinToString("\n"),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            log.depthNote?.let { Text("📡 $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private fun snapshotLine(s: ConditionSnapshot): String = listOfNotNull(
    s.mulddaeName.takeIf { it.isNotBlank() }?.let { "${s.moonEmoji} $it" },
    TidePhase.of(s.tidePhase).takeIf { it != TidePhase.UNKNOWN }?.label,
    s.nearestExtreme?.let { ex ->
        val m = s.minutesFromExtreme ?: 0
        if (m < 0) "$ex ${-m}분 전" else "$ex ${m}분 후"
    },
    s.waterTempC?.let { String.format("수온 %.1f°", it) },
    s.waveM?.let { String.format("파고 %.1fm", it) },
    s.windMs?.let { "${s.windDir ?: ""} ${it.toInt()}m/s".trim() },
    s.pressureHpa?.let { "${it.toInt()}hPa" },
    s.sky
).joinToString(" · ").ifBlank { "조건 정보 없음 (해당 시각 예보·조석 캐시 없음)" }

// ------------------------------------------------------------------ 조과 기록 시트

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatchEditorSheet(
    request: CatchEditorRequest,
    uiState: MainUiState,
    snapshotProvider: (Long, FishingPoint?) -> ConditionSnapshot,
    onSave: (CatchLog) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val existing = request.log
    val scan = request.fromScan
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialPoint = remember(request) {
        when {
            existing != null -> uiState.points.firstOrNull { it.id == existing.pointId }
            scan != null -> uiState.points.minByOrNull { KhoaStations.haversineKm(it.lat, it.lon, scan.centerLat, scan.centerLon) }
                ?.takeIf { KhoaStations.haversineKm(it.lat, it.lon, scan.centerLat, scan.centerLon) < 3.0 }
            else -> uiState.selectedPoint
        }
    }
    var epochMs by remember(request) {
        mutableLongStateOf(existing?.epochMs ?: scan?.startEpochMs ?: System.currentTimeMillis())
    }
    var point by remember(request) { mutableStateOf(initialPoint) }
    var customPlace by remember(request) {
        mutableStateOf(if (initialPoint == null) existing?.placeName ?: scan?.name ?: "" else "")
    }
    var style by remember(request) {
        mutableStateOf(
            existing?.style?.let { s -> FishingStyle.entries.firstOrNull { it.name == s } } ?: uiState.fishingStyle
        )
    }
    val items = remember(request) { mutableStateListOf<CatchItem>().apply { existing?.items?.let { addAll(it) } } }
    var newSpecies by remember(request) { mutableStateOf("") }
    var bait by remember(request) { mutableStateOf(existing?.bait ?: "") }
    var memo by remember(request) { mutableStateOf(existing?.memo ?: "") }
    val photos = remember(request) { mutableStateListOf<String>().apply { existing?.photoUris?.let { addAll(it) } } }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val snapshot = remember(epochMs, point?.id) {
        // 수정 중 시각·장소를 안 바꿨으면 기록 당시 조건을 그대로 유지 (지금 캐시엔 그때 예보가 없을 수 있음)
        if (existing != null && existing.epochMs == epochMs && existing.pointId == point?.id) existing.snapshot
        else snapshotProvider(epochMs, point)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val s = uri.toString()
            if (s !in photos && photos.size < 8) photos.add(s)
        }
    }

    fun upsertSpecies(name: String) {
        val idx = items.indexOfFirst { it.species == name }
        if (idx >= 0) items.removeAt(idx) else items.add(CatchItem(name, 1))
    }

    val dt = Instant.ofEpochMilli(epochMs).atZone(SEOUL)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (existing != null) "조과 수정" else "조과 기록", style = MaterialTheme.typography.titleLarge)

            // 시각
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1f)) {
                    Text("${dt.monthValue}월 ${dt.dayOfMonth}일 (${weekdayKo(dt.dayOfWeek.value)})")
                }
                OutlinedButton(onClick = { showTime = true }, modifier = Modifier.weight(1f)) {
                    Text(String.format("%02d:%02d", dt.hour, dt.minute), fontWeight = FontWeight.Bold)
                }
            }

            // 장소
            Text("장소", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = point == null, onClick = { point = null }, label = { Text("직접 입력") })
                uiState.points.forEach { p ->
                    FilterChip(selected = point?.id == p.id, onClick = { point = p }, label = { Text(p.name, maxLines = 1) })
                }
            }
            if (point == null) {
                OutlinedTextField(
                    value = customPlace,
                    onValueChange = { customPlace = it },
                    placeholder = { Text("예: 통영 척포 갯바위") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SegmentedToggle(
                options = listOf("🚤 선상·좌대", "🪨 갯바위·방파제"),
                selectedIndex = if (style == FishingStyle.BOAT_RAFT) 0 else 1,
                onSelect = { style = if (it == 0) FishingStyle.BOAT_RAFT else FishingStyle.ROCK_BREAKWATER },
                accent = if (style == FishingStyle.BOAT_RAFT) OceanColors.Boat else OceanColors.Rock
            )

            // 어종
            Text("어종 (눌러서 추가/빼기)", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                COMMON_SPECIES.forEach { sp ->
                    FilterChip(
                        selected = items.any { it.species == sp },
                        onClick = { upsertSpecies(sp) },
                        label = { Text(sp) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newSpecies,
                    onValueChange = { newSpecies = it },
                    placeholder = { Text("다른 어종 입력") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                TextButton(
                    onClick = {
                        val n = newSpecies.trim()
                        if (n.isNotEmpty() && items.none { it.species == n }) items.add(CatchItem(n, 1))
                        newSpecies = ""
                    }
                ) { Text("추가") }
            }
            items.forEachIndexed { idx, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(item.species, fontWeight = FontWeight.Bold, modifier = Modifier.width(76.dp), maxLines = 1)
                    TextButton(onClick = { items[idx] = item.copy(count = (item.count - 1).coerceAtLeast(0)) }) { Text("−", fontSize = 18.sp) }
                    Text("${item.count}마리", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { items[idx] = item.copy(count = item.count + 1) }) { Text("+", fontSize = 18.sp) }
                    OutlinedTextField(
                        value = item.maxSizeCm?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: "",
                        onValueChange = { v -> items[idx] = item.copy(maxSizeCm = v.replace(',', '.').toDoubleOrNull()) },
                        placeholder = { Text("cm") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (items.isEmpty()) {
                Text("어종을 안 고르면 '꽝'으로 기록돼요 (조건 기록용으로도 의미 있어요).", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            OutlinedTextField(
                value = bait,
                onValueChange = { bait = it },
                label = { Text("채비·미끼 (선택)") },
                placeholder = { Text("예: 1호 막대찌, 크릴") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = memo,
                onValueChange = { memo = it },
                label = { Text("메모 (선택)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            // 사진
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("📷 사진 추가") }
                Spacer(Modifier.width(8.dp))
                Text("${photos.size}장", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (photos.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    photos.toList().forEach { u ->
                        Box {
                            AsyncImage(
                                model = Uri.parse(u),
                                contentDescription = "조과 사진",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                            Text(
                                text = "✕",
                                color = Color.White,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable { photos.remove(u) }
                                    .padding(horizontal = 5.dp)
                            )
                        }
                    }
                }
            }

            // 자동 기록 조건 미리보기
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("자동으로 함께 저장되는 조건", style = MaterialTheme.typography.labelLarge)
                Text(snapshotLine(snapshot), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (point == null) {
                    Text(
                        "직접 입력 장소는 현재 선택된 포인트(${uiState.selectedPoint.name})의 조석 관측소 기준입니다.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                scan?.let {
                    Text("📡 디퍼 스캔 '${it.name}' 수심 ${it.minDepth}~${it.maxDepth}m 연결", fontSize = 11.sp)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (existing != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("취소") }
                Spacer(Modifier.width(6.dp))
                Button(onClick = {
                    val p = point
                    onSave(
                        CatchLog(
                            id = existing?.id ?: "log_${System.currentTimeMillis()}",
                            epochMs = epochMs,
                            pointId = p?.id,
                            placeName = p?.name ?: customPlace.trim().ifBlank { "기록" },
                            lat = p?.lat ?: scan?.centerLat ?: existing?.lat,
                            lon = p?.lon ?: scan?.centerLon ?: existing?.lon,
                            style = style.name,
                            items = items.filter { it.species.isNotBlank() }.toList(),
                            bait = bait.trim(),
                            memo = memo.trim(),
                            photoUris = photos.toList(),
                            snapshot = snapshot,
                            deeperScanId = scan?.id ?: existing?.deeperScanId,
                            depthNote = scan?.let { "수심 ${it.minDepth}~${it.maxDepth}m (평균 ${it.avgDepth}m)" } ?: existing?.depthNote
                        )
                    )
                }) { Text("저장") }
            }
        }
    }

    if (showDate) {
        val dps = rememberDatePickerState(
            initialSelectedDateMillis = dt.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    dps.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        epochMs = d.atTime(dt.hour, dt.minute).atZone(SEOUL).toInstant().toEpochMilli()
                    }
                    showDate = false
                }) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("취소") } }
        ) { DatePicker(state = dps) }
    }
    if (showTime) {
        TimePickDialog(
            initialMin = dt.hour * 60 + dt.minute,
            onDismiss = { showTime = false },
            onConfirm = { m ->
                epochMs = dt.toLocalDate().atTime(m / 60, m % 60).atZone(SEOUL).toInstant().toEpochMilli()
                showTime = false
            }
        )
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("조과 기록 삭제") },
            text = { Text("이 기록을 삭제할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(existing.id)
                }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } }
        )
    }
}

// ------------------------------------------------------------------ 디퍼 스캔

@Composable
private fun ScansPane(uiState: MainUiState, onImport: (Uri) -> Unit, onOpen: (DeeperScan) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("디퍼 어탐기 스캔 가져오기", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "① Fish Deeper 앱에서 스캔 기록 옆 ⋮ → 'Export scan data as CSV'\n" +
                            "② 공유 대상에서 '물때 달력' 선택 (또는 저장 후 아래 버튼으로 파일 열기)\n" +
                            "※ 보트·연안 GPS 모드로 기록한 스캔만 위치·수심이 들어 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            picker.launch(
                                arrayOf(
                                    "text/csv", "text/comma-separated-values", "text/plain",
                                    "application/csv", "application/vnd.ms-excel", "application/octet-stream"
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("📂 CSV 파일 열기") }
                }
            }
        }
        if (uiState.deeperScans.isEmpty()) {
            item {
                Text(
                    "가져온 스캔이 없습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
        items(uiState.deeperScans, key = { it.id }) { scan ->
            val start = (scan.startEpochMs ?: scan.importedAtEpochMs).let { Instant.ofEpochMilli(it).atZone(SEOUL) }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(scan) },
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    DepthMiniPreview(scan = scan, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(scan.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${start.monthValue}/${start.dayOfMonth} ${String.format("%02d:%02d", start.hour, start.minute)} · 측정점 ${scan.totalPoints}개",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "수심 ${scan.minDepth}~${scan.maxDepth}m · 평균 ${scan.avgDepth}m" + (scan.avgTempC?.let { " · 수온 ${it}°" } ?: ""),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

/** 얕음(밝은 청록) → 깊음(짙은 남색) */
private fun depthColor(depth: Double, min: Double, max: Double): Color {
    val f = if (max - min < 0.1) 0.5f else ((depth - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    return lerp(Color(0xFF9BE7F5), Color(0xFF0B2F6B), f)
}

@Composable
private fun DepthMiniPreview(scan: DeeperScan, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        DepthCanvas(scan = scan, dropOffs = emptyList(), dotRadius = 2f, modifier = Modifier.fillMaxSize().padding(4.dp))
    }
}

@Composable
private fun DepthCanvas(
    scan: DeeperScan,
    dropOffs: List<DepthAnalysis.DropOff>,
    dotRadius: Float,
    modifier: Modifier = Modifier
) {
    val samples = scan.samples
    val markColor = OceanColors.Poor
    Canvas(modifier = modifier) {
        if (samples.isEmpty()) return@Canvas
        val lat0 = samples.map { it.lat }.average()
        val kx = cos(Math.toRadians(lat0))
        val minX = samples.minOf { it.lon } * kx
        val maxX = samples.maxOf { it.lon } * kx
        val minY = samples.minOf { it.lat }
        val maxY = samples.maxOf { it.lat }
        val spanX = (maxX - minX).coerceAtLeast(1e-6)
        val spanY = (maxY - minY).coerceAtLeast(1e-6)
        val scale = minOf(size.width / spanX, size.height / spanY)
        val offX = (size.width - spanX * scale) / 2
        val offY = (size.height - spanY * scale) / 2
        fun px(lon: Double) = (offX + (lon * kx - minX) * scale).toFloat()
        fun py(lat: Double) = (size.height - offY - (lat - minY) * scale).toFloat()
        // 얕은 곳을 나중에 그려 위에 보이도록 깊은 순으로 정렬
        samples.sortedByDescending { it.depth }.forEach { s ->
            drawCircle(
                color = depthColor(s.depth, scan.minDepth, scan.maxDepth),
                radius = dotRadius,
                center = Offset(px(s.lon), py(s.lat))
            )
        }
        dropOffs.forEach { d ->
            val c = Offset(px(d.lon), py(d.lat))
            drawCircle(color = markColor, radius = dotRadius * 5f, center = c, style = Stroke(width = 4f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanDetailSheet(
    scan: DeeperScan,
    uiState: MainUiState,
    snapshotProvider: (Long, FishingPoint?) -> ConditionSnapshot,
    onAddPoint: (String) -> Unit,
    onLogCatch: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dropOffs = remember(scan.id) { DepthAnalysis.dropOffs(scan.samples) }
    val nearestPoint = remember(scan.id, uiState.points) {
        uiState.points.minByOrNull { KhoaStations.haversineKm(it.lat, it.lon, scan.centerLat, scan.centerLon) }
    }
    val snap = remember(scan.id) { scan.startEpochMs?.let { snapshotProvider(it, nearestPoint) } }
    val station = KhoaStations.findNearest(scan.centerLat, scan.centerLon)
    var askName by remember { mutableStateOf(false) }
    var pointName by remember { mutableStateOf(scan.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    val start = scan.startEpochMs?.let { Instant.ofEpochMilli(it).atZone(SEOUL) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(scan.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = (start?.let { "${it.year}.${it.monthValue}.${it.dayOfMonth} ${String.format("%02d:%02d", it.hour, it.minute)} · " } ?: "") +
                    String.format("%.5f, %.5f", scan.centerLat, scan.centerLon) +
                    " · ${station.name} 관측소 ${String.format("%.1f", KhoaStations.haversineKm(scan.centerLat, scan.centerLon, station.lat, station.lon))}km",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                DepthCanvas(scan = scan, dropOffs = dropOffs, dotRadius = 4f, modifier = Modifier.fillMaxSize().padding(10.dp))
                Text("N ↑", fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
            // 범례
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${scan.minDepth}m", fontSize = 11.sp)
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF9BE7F5), Color(0xFF0B2F6B))))
                )
                Spacer(Modifier.width(6.dp))
                Text("${scan.maxDepth}m", fontSize = 11.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatBox("최저", "${scan.minDepth}m", Modifier.weight(1f))
                StatBox("최고", "${scan.maxDepth}m", Modifier.weight(1f))
                StatBox("평균", "${scan.avgDepth}m", Modifier.weight(1f))
                StatBox("수온", scan.avgTempC?.let { "${it}°" } ?: "-", Modifier.weight(1f))
            }

            if (dropOffs.isNotEmpty()) {
                Text("🟠 급경사(드롭오프) — 고기가 붙기 쉬운 곳", style = MaterialTheme.typography.titleSmall)
                dropOffs.forEachIndexed { i, d ->
                    Text(
                        text = "${i + 1}. 수심 ${String.format("%.1f", d.shallow)} → ${String.format("%.1f", d.deep)}m " +
                            "(약 ${d.distanceM.toInt()}m 사이 ${String.format("%.1f", d.diff)}m 차이, 경사 ${d.slopePct}%) · " +
                            String.format("%.5f, %.5f", d.lat, d.lon),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text("뚜렷한 급경사는 찾지 못했습니다 (평탄한 바닥이거나 측정점이 적음).", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            snap?.let {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                        .padding(12.dp)
                ) {
                    Text("스캔 당시 조건", style = MaterialTheme.typography.labelLarge)
                    Text(snapshotLine(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { askName = true }, modifier = Modifier.weight(1f)) { Text("📍 포인트로 등록") }
                Button(onClick = onLogCatch, modifier = Modifier.weight(1f)) { Text("🎣 조과 기록") }
            }
            TextButton(onClick = { confirmDelete = true }) { Text("스캔 삭제", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (askName) {
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("포인트 이름") },
            text = {
                OutlinedTextField(value = pointName, onValueChange = { pointName = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    onAddPoint(pointName.trim())
                    askName = false
                }) { Text("등록") }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text("취소") } }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("스캔 삭제") },
            text = { Text("'${scan.name}' 스캔을 삭제할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } }
        )
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** 날짜 상세 화면용: 그 날짜의 조과 요약 */
fun catchesOn(logs: List<CatchLog>, date: LocalDate): List<CatchLog> =
    logs.filter { Instant.ofEpochMilli(it.epochMs).atZone(SEOUL).toLocalDate() == date }

fun catchSummary(log: CatchLog): String {
    val t = Instant.ofEpochMilli(log.epochMs).atZone(SEOUL).format(DateTimeFormatter.ofPattern("HH:mm"))
    val what = if (log.totalCount == 0) "꽝" else log.items.filter { it.count > 0 }.joinToString(", ") { "${it.species} ${it.count}" }
    return "$t ${log.placeName} · $what"
}
