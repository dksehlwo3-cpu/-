package com.mulddae.calendar.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object OceanColors {
    // Light — 맑은 바다 톤
    val BgLight = Color(0xFFF2F5F9)
    val CardLight = Color(0xFFFFFFFF)
    val InkLight = Color(0xFF0F1C26)
    val SubLight = Color(0xFF64748B)
    val LineLight = Color(0xFFE2E8F0)
    val SeaLight = Color(0xFF0B6BAA)
    val SeaSoftLight = Color(0xFFE0EEF8)
    val SunLight = Color(0xFFDC3E3E)
    val SatLight = Color(0xFF2563EB)

    // Dark — OLED 절전형 심해 톤
    val BgDark = Color(0xFF070D12)
    val CardDark = Color(0xFF111B23)
    val InkDark = Color(0xFFE6EEF4)
    val SubDark = Color(0xFF8A9BA8)
    val LineDark = Color(0xFF1F2D38)
    val SeaDark = Color(0xFF5CB8F0)
    val SeaSoftDark = Color(0xFF12293A)
    val SunDark = Color(0xFFFF7B7B)
    val SatDark = Color(0xFF82AAFF)

    // 상태 색 (출조 등급)
    val Good = Color(0xFF10B981)
    val Fair = Color(0xFF3B82F6)
    val Poor = Color(0xFFF59E0B)
    val NoGo = Color(0xFFEF4444)
    val Unknown = Color(0xFF94A3B8)

    // 스타일 색
    val Boat = Color(0xFF1D7FC4)
    val Rock = Color(0xFFE67E22)

    // 히어로 카드 그라데이션 (라이트/다크 공통 — 바다 깊이감)
    val HeroTop = Color(0xFF0B3A5B)
    val HeroBottom = Color(0xFF0E6E8C)
}

private val LightColors = lightColorScheme(
    primary = OceanColors.SeaLight,
    onPrimary = Color.White,
    primaryContainer = OceanColors.SeaSoftLight,
    onPrimaryContainer = OceanColors.SeaLight,
    secondary = Color(0xFF0E7C86),
    background = OceanColors.BgLight,
    onBackground = OceanColors.InkLight,
    surface = OceanColors.CardLight,
    onSurface = OceanColors.InkLight,
    surfaceVariant = Color(0xFFEAF0F5),
    onSurfaceVariant = OceanColors.SubLight,
    outline = OceanColors.LineLight,
    error = OceanColors.SunLight,
    errorContainer = Color(0xFFFDECEC)
)

private val DarkColors = darkColorScheme(
    primary = OceanColors.SeaDark,
    onPrimary = Color(0xFF04121C),
    primaryContainer = OceanColors.SeaSoftDark,
    onPrimaryContainer = OceanColors.SeaDark,
    secondary = Color(0xFF4FD1C5),
    background = OceanColors.BgDark,
    onBackground = OceanColors.InkDark,
    surface = OceanColors.CardDark,
    onSurface = OceanColors.InkDark,
    surfaceVariant = Color(0xFF0D161D),
    onSurfaceVariant = OceanColors.SubDark,
    outline = OceanColors.LineDark,
    error = OceanColors.SunDark,
    errorContainer = Color(0xFF3A1416)
)

/** 숫자·제목은 또렷하게, 본문은 가볍게 — 정보 밀도가 높은 화면용 타이포 */
private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MulddaeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}

/** 일요일·공휴일 빨강 (다크 모드에서는 밝은 톤으로 대비 확보) */
@Composable
fun sundayColor(): Color = if (isSystemInDarkTheme()) OceanColors.SunDark else OceanColors.SunLight

/** 토요일 파랑 (다크 모드에서는 밝은 톤) */
@Composable
fun saturdayColor(): Color = if (isSystemInDarkTheme()) OceanColors.SatDark else OceanColors.SatLight

fun heroBrush(): Brush = Brush.linearGradient(listOf(OceanColors.HeroTop, OceanColors.HeroBottom))
