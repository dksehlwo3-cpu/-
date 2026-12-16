package com.mulddae.calendar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mulddae.calendar.ui.*
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val deepLinkDateState = mutableStateOf<LocalDate?>(null)
    private val quickAddDateState = mutableStateOf<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runCatching { handleIntent(intent) }

        val crashPrefs = getSharedPreferences(MulddaeApp.CRASH_PREFS, MODE_PRIVATE)
        val initialCrash = crashPrefs.getString(MulddaeApp.KEY_LAST_CRASH, null)

        setContent {
            MulddaeTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var currentTab by remember { mutableIntStateOf(0) }
                var detailDate by remember { mutableStateOf<LocalDate?>(null) }
                var tripEditor by remember { mutableStateOf<TripEditorRequest?>(null) }

                val deepLink = deepLinkDateState.value
                LaunchedEffect(deepLink) {
                    if (deepLink != null) {
                        currentTab = 0
                        viewModel.selectDate(deepLink)
                        detailDate = deepLink
                        deepLinkDateState.value = null
                    }
                }
                // 디퍼 CSV 공유받기 등 → 조과 탭으로
                LaunchedEffect(uiState.pendingTab) {
                    uiState.pendingTab?.let { currentTab = it }
                }
                // 위젯의 + 버튼 → 바로 출조 일정 추가 시트
                val quickAdd = quickAddDateState.value
                LaunchedEffect(quickAdd) {
                    if (quickAdd != null) {
                        currentTab = 0
                        detailDate = null
                        tripEditor = TripEditorRequest(date = quickAdd)
                        quickAddDateState.value = null
                    }
                }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = currentTab == 0,
                                onClick = { currentTab = 0 },
                                icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                                label = { Text("달력") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 1,
                                onClick = { currentTab = 1 },
                                icon = { Icon(Icons.Default.Book, contentDescription = null) },
                                label = { Text("조과") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 2,
                                onClick = { currentTab = 2 },
                                icon = { Icon(Icons.Default.Place, contentDescription = null) },
                                label = { Text("포인트") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 3,
                                onClick = { currentTab = 3 },
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                label = { Text("설정") }
                            )
                        }
                    }
                ) { innerPadding ->
                    when (currentTab) {
                        0 -> CalendarScreen(
                            uiState = uiState,
                            onSelectPoint = viewModel::selectPoint,
                            onSelectDate = viewModel::selectDate,
                            onMonthChanged = viewModel::setCurrentMonth,
                            onSyncNow = viewModel::syncCurrentPoint,
                            onSetTimeWindow = viewModel::setTimeWindow,
                            onSetFishingStyle = viewModel::setFishingStyle,
                            onSetTargetSpecies = viewModel::setTargetSpecies,
                            tideProvider = viewModel::getCachedTideDay,
                            onOpenDayDetail = { date ->
                                viewModel.selectDate(date)
                                detailDate = date
                            },
                            modifier = Modifier.padding(innerPadding),
                            onAddTrip = { date -> tripEditor = TripEditorRequest(date = date) }
                        )
                        1 -> CatchScreen(
                            uiState = uiState,
                            snapshotProvider = viewModel::snapshotFor,
                            onSaveCatch = viewModel::saveCatch,
                            onDeleteCatch = viewModel::deleteCatch,
                            onImportDeeper = viewModel::importDeeper,
                            onDeleteScan = viewModel::deleteScan,
                            onAddPointFromScan = viewModel::addPointFromScan,
                            onConsumeNavigation = viewModel::consumeNavigation,
                            modifier = Modifier.padding(innerPadding)
                        )
                        2 -> PointsScreen(
                            uiState = uiState,
                            onSelectPoint = viewModel::selectPoint,
                            onMovePoint = viewModel::movePoint,
                            onDeletePoint = viewModel::deletePoint,
                            onSavePoint = viewModel::addOrUpdatePoint,
                            modifier = Modifier.padding(innerPadding),
                            seaMapOn = uiState.settings.seaMapOverlay,
                            onToggleSeaMap = { on -> viewModel.updateSettings { it.copy(seaMapOverlay = on) } }
                        )
                        else -> SettingsScreen(
                            uiState = uiState,
                            onSaveApiKeys = viewModel::saveApiKeys,
                            onUpdateSettings = viewModel::updateSettings,
                            onSyncNow = viewModel::syncCurrentPoint,
                            onPermissionResult = viewModel::reloadAll,
                            modifier = Modifier.padding(innerPadding),
                            onExportBackup = viewModel::exportBackup,
                            onImportBackup = viewModel::importBackup
                        )
                    }

                    detailDate?.let { date ->
                        DayDetailSheet(
                            date = date,
                            uiState = uiState,
                            onSelectDate = { newDate ->
                                viewModel.selectDate(newDate)
                                detailDate = newDate
                            },
                            onToggleFeedingAlarm = { targetDate, isMorning ->
                                viewModel.toggleFeedingAlarm(targetDate, isMorning)
                            },
                            onDismiss = { detailDate = null },
                            onAddTrip = { d ->
                                detailDate = null
                                tripEditor = TripEditorRequest(date = d)
                            },
                            onEditEvent = { ev ->
                                detailDate = null
                                tripEditor = TripEditorRequest(date = date, event = ev)
                            }
                        )
                    }

                    var lastCrashTrace by remember { mutableStateOf(initialCrash) }
                    lastCrashTrace?.let { trace ->
                        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                        AlertDialog(
                            onDismissRequest = {
                                crashPrefs.edit().remove(MulddaeApp.KEY_LAST_CRASH).apply()
                                lastCrashTrace = null
                            },
                            title = { Text("직전 실행 오류 기록") },
                            text = {
                                Text(
                                    text = trace.take(1500),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(trace))
                                    crashPrefs.edit().remove(MulddaeApp.KEY_LAST_CRASH).apply()
                                    lastCrashTrace = null
                                }) { Text("복사 후 닫기") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    crashPrefs.edit().remove(MulddaeApp.KEY_LAST_CRASH).apply()
                                    lastCrashTrace = null
                                }) { Text("닫기") }
                            }
                        )
                    }

                    tripEditor?.let { req ->
                        TripEditorSheet(
                            request = req,
                            uiState = uiState,
                            infoProvider = viewModel::tripInfo,
                            detailsProvider = viewModel::eventDetails,
                            onSave = { id, d, title, desc, loc, start, end, allDay ->
                                viewModel.saveTrip(id, d, title, desc, loc, start, end, allDay) { ok ->
                                    if (ok) {
                                        tripEditor = null
                                        viewModel.selectDate(d)
                                        detailDate = d // 저장 후 그날 상세로 돌아가 확인
                                    }
                                }
                            },
                            onDelete = { id ->
                                viewModel.deleteTrip(id) { ok ->
                                    if (ok) {
                                        tripEditor = null
                                        detailDate = req.date
                                    }
                                }
                            },
                            onPermissionResult = viewModel::reloadAll,
                            onDismiss = { tripEditor = null }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 위젯에서 포인트를 바꾸거나 백그라운드 갱신이 있었을 수 있으므로 저장소 상태를 다시 읽음
        viewModel.reloadAll()
        viewModel.syncIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // Fish Deeper 등에서 CSV 공유/열기 → 디퍼 스캔 가져오기
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_VIEW) {
            val stream: Uri? = if (intent.action == Intent.ACTION_SEND) {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            } else intent.data
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            when {
                stream != null -> viewModel.importDeeper(stream)
                !text.isNullOrBlank() -> viewModel.importDeeperText(text)
            }
            // 같은 인텐트로 화면 회전 시 다시 가져오지 않도록
            intent.action = Intent.ACTION_MAIN
            intent.data = null
            intent.removeExtra(Intent.EXTRA_STREAM)
            intent.removeExtra(Intent.EXTRA_TEXT)
            return
        }
        if (intent.getStringExtra(EXTRA_ACTION) == ACTION_QUICK_ADD) {
            quickAddDateState.value = intent.getStringExtra("extra_date")
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: LocalDate.now(ZoneId.of("Asia/Seoul"))
            intent.removeExtra(EXTRA_ACTION)
            return
        }
        val raw = intent.getStringExtra("extra_date") ?: return
        runCatching { LocalDate.parse(raw) }.onSuccess {
            deepLinkDateState.value = it
        }
    }

    companion object {
        const val EXTRA_ACTION = "extra_action"
        const val ACTION_QUICK_ADD = "quick_add"
    }
}
