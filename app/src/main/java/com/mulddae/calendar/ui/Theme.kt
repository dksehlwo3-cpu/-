package com.mulddae.calendar.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object OceanColors {
    val BgLight = Color(0xFFF4F7F9)
    val CardLight = Color(0xFFFFFFFF)
    val InkLight = Color(0xFF15232D)
    val SubLight = Color(0xFF6B7B86)
    val LineLight = Color(0xFFE3E9EE)
    val SeaLight = Color(0xFF1D6FA3)
    val SeaSoftLight = Color(0xFFE3F0F8)
    val SunLight = Color(0xFFD64545)
    val SatLight = Color(0xFF2F6BD6)

    val BgDark = Color(0xFF0D161C)
    val CardDark = Color(0xFF152129)
    val InkDark = Color(0xFFE6EDF2)
    val SubDark = Color(0xFF8B9BA6)
    val LineDark = Color(0xFF24333D)
    val SeaDark = Color(0xFF5FB0E3)
    val SeaSoftDark = Color(0xFF16303F)
    val SunDark = Color(0xFFFF7B7B)
    val SatDark = Color(0xFF7FA8FF)
}

private val LightColors = lightColorScheme(
    primary = OceanColors.SeaLight,
    onPrimary = Color.White,
    primaryContainer = OceanColors.SeaSoftLight,
    onPrimaryContainer = OceanColors.SeaLight,
    background = OceanColors.BgLight,
    onBackground = OceanColors.InkLight,
    surface = OceanColors.CardLight,
    onSurface = OceanColors.InkLight,
    surfaceVariant = OceanColors.BgLight,
    onSurfaceVariant = OceanColors.SubLight,
    outline = OceanColors.LineLight,
    error = OceanColors.SunLight
)

private val DarkColors = darkColorScheme(
    primary = OceanColors.SeaDark,
    onPrimary = Color(0xFF0D161C),
    primaryContainer = OceanColors.SeaSoftDark,
    onPrimaryContainer = OceanColors.SeaDark,
    background = OceanColors.BgDark,
    onBackground = OceanColors.InkDark,
    surface = OceanColors.CardDark,
    onSurface = OceanColors.InkDark,
    surfaceVariant = OceanColors.BgDark,
    onSurfaceVariant = OceanColors.SubDark,
    outline = OceanColors.LineDark,
    error = OceanColors.SunDark
)

@Composable
fun MulddaeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
