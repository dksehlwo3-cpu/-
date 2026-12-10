package com.mulddae.calendar

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mulddae.calendar.ui.*
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val deepLinkDateState = mutableStateOf<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        setContent {
            MulddaeTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var currentTab by remember { mutableIntStateOf(0) }
                var detailDate by remember { mutableStateOf<LocalDate?>(null) }

                val deepLink = deepLinkDateState.value
                LaunchedEffect(deepLink) {
                    if (deepLink != null) {
                        currentTab = 0
                        viewModel.selectDate(deepLink)
                        detailDate = deepLink
                        deepLinkDateState.value = null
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
                                icon = { Icon(Icons.Default.Place, contentDescription = null) },
                                label = { Text("포인트") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 2,
                                onClick = { currentTab = 2 },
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
                            tideProvider = viewModel::getCachedTideDay,
                            onOpenDayDetail = { date ->
                                viewModel.selectDate(date)
                                detailDate = date
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                        1 -> PointsScreen(
                            uiState = uiState,
                            onSelectPoint = viewModel::selectPoint,
                            onMovePoint = viewModel::movePoint,
                            onDeletePoint = viewModel::deletePoint,
                            onSavePoint = viewModel::addOrUpdatePoint,
                            modifier = Modifier.padding(innerPadding)
                        )
                        2 -> SettingsScreen(
                            uiState = uiState,
                            onSaveApiKeys = viewModel::saveApiKeys,
                            onUpdateSettings = viewModel::updateSettings,
                            onSyncNow = viewModel::syncCurrentPoint,
                            onPermissionResult = viewModel::reloadAll,
                            modifier = Modifier.padding(innerPadding)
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
                            onDismiss = { detailDate = null }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val raw = intent?.getStringExtra("extra_date") ?: return
        runCatching { LocalDate.parse(raw) }.onSuccess {
            deepLinkDateState.value = it
        }
    }
}
