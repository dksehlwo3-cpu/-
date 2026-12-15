package com.mulddae.calendar.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.mulddae.calendar.MainActivity
import com.mulddae.calendar.data.AppStorage
import com.mulddae.calendar.domain.MulddaeCalculator
import com.mulddae.calendar.domain.TideNow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SmallSummaryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallSummaryWidget()
}

class SmallSummaryWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val storage = AppStorage(context)
        val settings = storage.getSettings()
        val point = storage.getSelectedPoint()
        val mode = point.resolveMulddaeMode(settings.globalMulddaePref)

        val today = LocalDate.now(ZoneId.of("Asia/Seoul"))
        val todayMulddae = MulddaeCalculator.mulddae(today, mode)
        val todayMoon = MulddaeCalculator.moonPhaseEmoji(MulddaeCalculator.toLunar(today).day)
        val tideToday = storage.getTideDay(point.stationCode, today)
        val waterTemp = storage.getWaterTemp(point.stationCode)
        val weatherCache = storage.getWeather(point.nx, point.ny)
        val currentWeather = WidgetDataHelper.currentWeatherForNow(weatherCache)
        val warnings = storage.getWarning()?.warnings ?: emptyList()

        // 커버 화면에서는 "지금 기준 다음 물때"가 가장 쓸모 있으므로 다음 간·만조를 표시
        val now = LocalDateTime.now(ZoneId.of("Asia/Seoul"))
        val tideTomorrow = storage.getTideDay(point.stationCode, today.plusDays(1))
        val next = TideNow.next(tideToday, tideTomorrow, now)
        val tideShort = when {
            next != null -> next.shortLabel()
            tideToday == null -> "조석 미수신"
            else -> "오늘 물때 종료"
        }

        provideContent {
            val bg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF152129))
            val ink = ColorProvider(day = Color(0xFF15232D), night = Color(0xFFE6EDF2))
            val sea = ColorProvider(day = Color(0xFF1D6FA3), night = Color(0xFF5FB0E3))
            val sun = ColorProvider(day = Color(0xFFD64545), night = Color(0xFFFF7B7B))
            val sub = ColorProvider(day = Color(0xFF6B7B86), night = Color(0xFF8B9BA6))

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(bg)
                    .cornerRadius(14.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clickable(actionRunCallback<CyclePointAction>()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${point.name} · ${todayMulddae.name} $todayMoon · $tideShort",
                        style = TextStyle(color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "열기",
                        style = TextStyle(color = sub, fontSize = 11.sp),
                        modifier = GlanceModifier.padding(start = 6.dp).clickable(
                            actionStartActivity(Intent(LocalContext.current, MainActivity::class.java))
                        )
                    )
                }
                Spacer(modifier = GlanceModifier.defaultWeight())
                val weatherLine = WidgetDataHelper.formatWeatherSummary(currentWeather, warnings, waterTemp)
                Text(
                    text = weatherLine,
                    style = TextStyle(
                        color = if (warnings.isNotEmpty()) sun else sea,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }
    }
}
