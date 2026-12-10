package com.mulddae.calendar.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import com.mulddae.calendar.domain.KhoaStations
import com.mulddae.calendar.domain.KmaGridConverter

@Composable
fun PointsScreen(
    uiState: MainUiState,
    onSelectPoint: (String) -> Unit,
    onMovePoint: (String, Int) -> Unit,
    onDeletePoint: (String) -> Unit,
    onSavePoint: (String?, String, Double, Double, String?, PointMulddaePref, PointCurrentPref) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingPoint by remember { mutableStateOf<FishingPoint?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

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
                    text = "위젯에서 📍를 누르면 아래 순서대로 포인트가 전환됩니다. 좌표를 입력하면 가장 가까운 조석 관측소와 기상청 격자가 자동 연결됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                            onClick = { onDeletePoint(pt.id) },
                            enabled = uiState.points.size > 1
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "삭제")
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        PointEditDialog(
            initial = null,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, lat, lon, stationCode, pref, curPref ->
                onSavePoint(null, name, lat, lon, stationCode, pref, curPref)
                showAddDialog = false
            }
        )
    }

    editingPoint?.let { pt ->
        PointEditDialog(
            initial = pt,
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
    onConfirm: (String, Double, Double, String?, PointMulddaePref, PointCurrentPref) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var latText by remember { mutableStateOf(initial?.lat?.toString() ?: "34.8350") }
    var lonText by remember { mutableStateOf(initial?.lon?.toString() ?: "128.1980") }
    var stationOverride by remember { mutableStateOf<String?>(initial?.stationCode) }
    var mulddaePref by remember { mutableStateOf(initial?.mulddaePref ?: PointMulddaePref.AUTO) }
    var currentPref by remember { mutableStateOf(initial?.currentPref ?: PointCurrentPref.AUTO) }
    var stationMenuOpen by remember { mutableStateOf(false) }

    val parsedLat = latText.toDoubleOrNull()
    val parsedLon = lonText.toDoubleOrNull()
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("포인트 이름 (예: 사량도)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("위도") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("경도") },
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
}
