package com.mulddae.calendar.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mulddae.calendar.data.AppSettings
import com.mulddae.calendar.data.GlobalMulddaePref

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onSaveApiKeys: (String, String, String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSyncNow: () -> Unit,
    onPermissionResult: () -> Unit,
    modifier: Modifier = Modifier
) {
    var khoaKey by remember(uiState.khoaKey) { mutableStateOf(uiState.khoaKey) }
    var weatherKey by remember(uiState.kmaWeatherKey) { mutableStateOf(uiState.kmaWeatherKey) }
    var warningKey by remember(uiState.kmaWarningKey) { mutableStateOf(uiState.kmaWarningKey) }
    var showKeys by remember { mutableStateOf(false) }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onPermissionResult()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "설정",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        // API Keys Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("공공데이터포털 API 키", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showKeys = !showKeys }) {
                        Text(if (showKeys) "숨기기" else "표시")
                    }
                }
                Text(
                    text = "키는 기기 내 암호화 저장소(EncryptedSharedPreferences)에만 저장됩니다. 같은 data.go.kr 일반 인증키로 3개 서비스를 모두 신청했다면 하나만 입력 후 아래 '공통 키 적용'을 누르세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val vis = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
                OutlinedTextField(
                    value = khoaKey,
                    onValueChange = { khoaKey = it },
                    label = { Text("국립해양조사원 조석예보(고,저조) 키") },
                    visualTransformation = vis,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = weatherKey,
                    onValueChange = { weatherKey = it },
                    label = { Text("기상청 단기예보 조회서비스 2.0 키") },
                    visualTransformation = vis,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = warningKey,
                    onValueChange = { warningKey = it },
                    label = { Text("기상청 기상특보 조회서비스 키") },
                    visualTransformation = vis,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val base = khoaKey.ifBlank { weatherKey }.ifBlank { warningKey }
                            if (base.isNotBlank()) {
                                khoaKey = base
                                weatherKey = base
                                warningKey = base
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("공통 키 적용")
                    }
                    Button(
                        onClick = { onSaveApiKeys(khoaKey, weatherKey, warningKey) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("키 저장 및 갱신")
                    }
                }
            }
        }

        // Calendar & Display Settings
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("달력 · 물때 표시", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Text("물때 기준", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        GlobalMulddaePref.POINT_AUTO to "포인트별 자동",
                        GlobalMulddaePref.FORCE_WEST_7 to "서해 7물때식",
                        GlobalMulddaePref.FORCE_SOUTH_EAST_8 to "남·동해 8물때식"
                    ).forEach { (pref, lbl) ->
                        FilterChip(
                            selected = uiState.settings.globalMulddaePref == pref,
                            onClick = { onUpdateSettings { it.copy(globalMulddaePref = pref) } },
                            label = { Text(lbl) }
                        )
                    }
                }

                Text("주 시작 요일", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.settings.weekStartSunday,
                        onClick = { onUpdateSettings { it.copy(weekStartSunday = true) } },
                        label = { Text("일요일 시작") }
                    )
                    FilterChip(
                        selected = !uiState.settings.weekStartSunday,
                        onClick = { onUpdateSettings { it.copy(weekStartSunday = false) } },
                        label = { Text("월요일 시작") }
                    )
                }

                Text("자동 갱신 주기", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3).forEach { hr ->
                        FilterChip(
                            selected = uiState.settings.refreshIntervalHours == hr,
                            onClick = { onUpdateSettings { it.copy(refreshIntervalHours = hr) } },
                            label = { Text("${hr}시간") }
                        )
                    }
                }

                OutlinedButton(
                    onClick = onSyncNow,
                    enabled = !uiState.isSyncing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (uiState.isSyncing) "갱신 중..." else "지금 데이터 새로고침")
                }
            }
        }

        // Device Calendar Integration
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("삼성·구글 캘린더 연동 (읽기 전용)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (!uiState.hasCalendarPermission) {
                    Text(
                        text = "일정 표시를 위해 캘린더 읽기 권한이 필요합니다. 거부해도 물때·조석·날씨 기능은 정상 작동합니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR) }) {
                        Text("캘린더 권한 허용")
                    }
                } else if (uiState.deviceCalendars.isEmpty()) {
                    Text(
                        text = "기기에 표시 가능한 캘린더 계정이 없습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "표시할 캘린더 선택 (미선택 시 전체 표시)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    uiState.deviceCalendars.forEach { cal ->
                        val checked = uiState.settings.selectedCalendarIds.isEmpty() ||
                            cal.id in uiState.settings.selectedCalendarIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    onUpdateSettings { st ->
                                        val allIds = uiState.deviceCalendars.map { it.id }.toSet()
                                        val base = if (st.selectedCalendarIds.isEmpty()) allIds else st.selectedCalendarIds
                                        val next = if (isChecked) base + cal.id else base - cal.id
                                        st.copy(selectedCalendarIds = next)
                                    }
                                }
                            )
                            Column {
                                Text(cal.displayName, style = MaterialTheme.typography.bodyMedium)
                                if (cal.accountName.isNotBlank()) {
                                    Text(
                                        cal.accountName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
