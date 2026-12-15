package com.mulddae.calendar.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mulddae.calendar.data.FishingPoint
import com.mulddae.calendar.data.PointCurrentPref
import com.mulddae.calendar.data.PointMulddaePref
import com.mulddae.calendar.domain.CoordParser
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.KmaGridConverter

@Composable
fun PointsScreen(
    uiState: MainUiState,
    onSelectPoint: (String) -> Unit,
    onMovePoint: (String, Int) -> Unit,
    onDeletePoint: (String) -> Unit,
    onSavePoint: (String?, String, Double, Double, String?, PointMulddaePref, PointCurrentPref) -> Unit,
    modifier: Modifier = Modifier,
    seaMapOn: Boolean = true,
    onToggleSeaMap: (Boolean) -> Unit = {}
) {
    var editingPoint by remember { mutableStateOf<FishingPoint?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showMapAdd by remember { mutableStateOf(false) }
    var pickedLatLon by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var deletingPoint by remember { mutableStateOf<FishingPoint?>(null) }

    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "포인트 추가")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = "낚시 포인트 관리",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Text(
                    text = "위젯에서 📍를 누르면 아래 순서대로 포인트가 전환됩니다. 위치를 정하면 가장 가까운 조석 관측소와 기상청 격자가 자동 연결됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { showMapAdd = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("🗺  지도에서 새 포인트 추가") }
            }

            itemsIndexed(uiState.points, key = { _, p -> p.id }) { idx, pt ->
                val isSelected = pt.id == uiState.selectedPoint.id
                val mode = pt.resolveMulddaeMode(uiState.settings.globalMulddaePref)
                Card(
                    onClick = { onSelectPoint(pt.id) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSelected) "📍 ${pt.name} (선택됨)" else pt.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "좌표 ${String.format("%.4f, %.4f", pt.lat, pt.lon)} · 격자(${pt.nx}, ${pt.ny})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val curStr = pt.resolveCurrentStrength(if (isSelected) uiState.marine else null)
                            val curTag = if (pt.currentPref == PointCurrentPref.AUTO) "자동(${curStr.label})" else pt.currentPref.label
                            Text(
                                text = "조석: ${pt.stationName}(${pt.stationCode}) · ${mode.label} · 조류 $curTag",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        IconButton(onClick = { onMovePoint(pt.id, -1) }, enabled = idx > 0) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "위로")
                        }
                        IconButton(onClick = { onMovePoint(pt.id, 1) }, enabled = idx < uiState.points.lastIndex) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "아래로")
                        }
                        IconButton(onClick = { editingPoint = pt }) {
                            Icon(Icons.Default.Edit, contentDescription = "수정")
                        }
                        IconButton(
                            onClick = { deletingPoint = pt },
                            enabled = uiState.points.size > 1
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "삭제")
                        }
                    }
                }
            }
        }
    }

    if (showMapAdd) {
        val center = uiState.selectedPoint
        MapPickerDialog(
            initialLat = center.lat,
            initialLon = center.lon,
            existingPoints = uiState.points,
            seaMapOn = seaMapOn,
            onToggleSeaMap = onToggleSeaMap,
            onDismiss = { showMapAdd = false },
            onPick = { la, lo ->
                pickedLatLon = la to lo
                showMapAdd = false
                showAddDialog = true
            }
        )
    }

    if (showAddDialog) {
        PointEditDialog(
            initial = null,
            initialLatLon = pickedLatLon,
            allPoints = uiState.points,
            seaMapOn = seaMapOn,
            onToggleSeaMap = onToggleSeaMap,
            onDismiss = {
                showAddDialog = false
                pickedLatLon = null
            },
            onConfirm = { name, lat, lon, stationCode, pref, curPref ->
                onSavePoint(null, name, lat, lon, stationCode, pref, curPref)
                showAddDialog = false
                pickedLatLon = null
            }
        )
    }

    deletingPoint?.let { pt ->
        AlertDialog(
            onDismissRequest = { deletingPoint = null },
            title = { Text("포인트 삭제") },
            text = { Text("'${pt.name}' 포인트를 삭제할까요? 저장된 조석 데이터는 같은 관측소를 쓰는 다른 포인트에서 계속 사용됩니다.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeletePoint(pt.id)
                    deletingPoint = null
                }) { Text("삭제", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingPoint = null }) { Text("취소") }
            }
        )
    }

    editingPoint?.let { pt ->
        PointEditDialog(
            initial = pt,
            allPoints = uiState.points,
            seaMapOn = seaMapOn,
            onToggleSeaMap = onToggleSeaMap,
            onDismiss = { editingPoint = null },
            onConfirm = { name, lat, lon, stationCode, pref, curPref ->
                onSavePoint(pt.id, name, lat, lon, stationCode, pref, curPref)
                editingPoint = null
            }
        )
    }
}

@Composable
private fun PointEditDialog(
    initial: FishingPoint?,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, Double, String?, PointMulddaePref, PointCurrentPref) -> Unit,
    initialLatLon: Pair<Double, Double>? = null,
    allPoints: List<FishingPoint> = emptyList(),
    seaMapOn: Boolean = true,
    onToggleSeaMap: (Boolean) -> Unit = {}
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var latText by remember {
        mutableStateOf(initial?.lat?.toString() ?: initialLatLon?.let { String.format("%.5f", it.first) } ?: "34.8350")
    }
    var lonText by remember {
        mutableStateOf(initial?.lon?.toString() ?: initialLatLon?.let { String.format("%.5f", it.second) } ?: "128.1980")
    }
    var showMap by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var pasteResult by remember { mutableStateOf<Boolean?>(null) }
    // 기존 관측소가 '가장 가까운 관측소'와 같으면 자동 선택으로 취급 → 좌표를 고치면 관측소도 따라 바뀜
    var stationOverride by remember {
        mutableStateOf<String?>(
            initial?.let { p -> p.stationCode.takeIf { it != KhoaStations.findNearest(p.lat, p.lon).code } }
        )
    }
    var mulddaePref by remember { mutableStateOf(initial?.mulddaePref ?: PointMulddaePref.AUTO) }
    var currentPref by remember { mutableStateOf(initial?.currentPref ?: PointCurrentPref.AUTO) }
    var stationMenuOpen by remember { mutableStateOf(false) }

    // 쉼표 소수점 입력 허용, 한반도 주변 해역 범위만 허용 (위도·경도를 바꿔 넣는 실수 방지)
    val parsedLat = latText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in LAT_RANGE }
    val parsedLon = lonText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in LON_RANGE }
    val latError = latText.isNotBlank() && parsedLat == null
    val lonError = lonText.isNotBlank() && parsedLon == null
    val autoStation = if (parsedLat != null && parsedLon != null) {
        KhoaStations.findNearest(parsedLat, parsedLon)
    } else null
    val selectedStation = stationOverride?.let { KhoaStations.findByCode(it) } ?: autoStation
    val grid = if (parsedLat != null && parsedLon != null) {
        KmaGridConverter.toGrid(parsedLat, parsedLon)
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "포인트 추가" else "포인트 수정") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("포인트 이름 (예: 사량도)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { showMap = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("🗺  지도에서 위치 고르기") }
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { v ->
                        pasteText = v
                        val parsed = CoordParser.parse(v)
                        if (parsed != null) {
                            latText = String.format("%.5f", parsed.first)
                            lonText = String.format("%.5f", parsed.second)
                        }
                        pasteResult = if (v.isBlank()) null else parsed != null
                    },
                    label = { Text("좌표·지도 링크 붙여넣기 (선택)") },
                    placeholder = { Text("34.819, 128.221") },
                    singleLine = true,
                    isError = pasteResult == false,
                    supportingText = when (pasteResult) {
                        true -> { { Text("✓ 좌표를 인식했습니다") } }
                        false -> { { Text("좌표를 찾지 못했어요 (한반도 해역만)") } }
                        null -> null
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("위도") },
                        isError = latError,
                        supportingText = if (latError) {
                            { Text("32.0~39.5") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("경도") },
                        isError = lonError,
                        supportingText = if (lonError) {
                            { Text("124.0~132.0") }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (grid != null) {
                    Text(
                        text = "기상청 격자 자동 계산: nx=${grid.nx}, ny=${grid.ny}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box {
                    OutlinedButton(
                        onClick = { stationMenuOpen = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (stationOverride == null) {
                                "조석 지점: 자동 (${selectedStation?.name ?: "-"})"
                            } else {
                                "조석 지점: ${selectedStation?.name} (${selectedStation?.code})"
                            }
                        )
                    }
                    DropdownMenu(
                        expanded = stationMenuOpen,
                        onDismissRequest = { stationMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("자동 선택 (가장 가까운 지점)") },
                            onClick = {
                                stationOverride = null
                                stationMenuOpen = false
                            }
                        )
                        KhoaStations.ALL.forEach { st ->
                            DropdownMenuItem(
                                text = { Text("${st.name} (${st.code} · ${st.seaRegion})") },
                                onClick = {
                                    stationOverride = st.code
                                    stationMenuOpen = false
                                }
                            )
                        }
                    }
                }

                Text("물때 방식", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        PointMulddaePref.AUTO to "자동",
                        PointMulddaePref.WEST_7 to "서해 7물",
                        PointMulddaePref.SOUTH_EAST_8 to "남·동해 8물"
                    ).forEach { (pref, lbl) ->
                        FilterChip(
                            selected = mulddaePref == pref,
                            onClick = { mulddaePref = pref },
                            label = { Text(lbl) }
                        )
                    }
                }

                Text("포인트 조류 성향", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PointCurrentPref.entries.forEach { cp ->
                        FilterChip(
                            selected = currentPref == cp,
                            onClick = { currentPref = cp },
                            label = { Text(cp.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = parsedLat ?: return@Button
                    val lon = parsedLon ?: return@Button
                    if (name.isBlank()) return@Button
                    onConfirm(name, lat, lon, stationOverride, mulddaePref, currentPref)
                },
                enabled = name.isNotBlank() && parsedLat != null && parsedLon != null
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )

    if (showMap) {
        MapPickerDialog(
            initialLat = parsedLat ?: initial?.lat ?: 34.835,
            initialLon = parsedLon ?: initial?.lon ?: 128.198,
            existingPoints = allPoints,
            seaMapOn = seaMapOn,
            onToggleSeaMap = onToggleSeaMap,
            onDismiss = { showMap = false },
            onPick = { la, lo ->
                latText = String.format("%.5f", la)
                lonText = String.format("%.5f", lo)
                showMap = false
            }
        )
    }
}

private val LAT_RANGE = 32.0..39.5
private val LON_RANGE = 124.0..132.0
