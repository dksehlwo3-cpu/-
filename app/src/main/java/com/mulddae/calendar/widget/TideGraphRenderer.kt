package com.mulddae.calendar.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.mulddae.calendar.domain.TideCurve

/**
 * 대형 위젯 하단의 오늘 조위 곡선 이미지 (위젯은 직접 그리기가 안 되어 비트맵으로 렌더링).
 * 1시간마다 위젯이 갱신될 때 한 번만 그리므로 배터리 영향은 미미합니다.
 */
object TideGraphRenderer {

    fun render(
        pts: List<TideCurve.Pt>,
        nowMinute: Int,
        dark: Boolean,
        widthPx: Int = 720,
        heightPx: Int = 120
    ): Bitmap? {
        val samples = TideCurve.sampleDay(pts, 10)
        if (samples.size < 2) return null

        val line = if (dark) Color.rgb(0x5F, 0xB0, 0xE3) else Color.rgb(0x1D, 0x6F, 0xA3)
        val sub = if (dark) Color.rgb(0x7B, 0x8B, 0x96) else Color.rgb(0x6B, 0x7B, 0x86)
        val low = if (dark) Color.rgb(0xFF, 0x7B, 0x7B) else Color.rgb(0xD6, 0x45, 0x45)
        val nowC = Color.rgb(0xEF, 0x44, 0x44)

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val padTop = 24f
        val padBottom = 22f
        val padX = 6f
        val plotH = heightPx - padTop - padBottom
        val plotW = widthPx - padX * 2
        val minL = samples.minOf { it.second }
        val maxL = samples.maxOf { it.second }
        val span = (maxL - minL).coerceAtLeast(10.0)
        fun x(min: Int) = padX + plotW * (min / 1440f)
        fun y(level: Double) = padTop + plotH * (1f - ((level - minL) / span).toFloat())

        // 채움 + 곡선
        val path = Path()
        val fill = Path()
        samples.forEachIndexed { i, (m, lv) ->
            if (i == 0) {
                path.moveTo(x(m), y(lv))
                fill.moveTo(x(m), padTop + plotH)
                fill.lineTo(x(m), y(lv))
            } else {
                path.lineTo(x(m), y(lv))
                fill.lineTo(x(m), y(lv))
            }
        }
        fill.lineTo(x(samples.last().first), padTop + plotH)
        fill.close()
        c.drawPath(fill, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = line
            alpha = 50
            style = Paint.Style.FILL
        })
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = line
            strokeWidth = 4f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        })

        // 시간 눈금
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sub
            textSize = 18f
            textAlign = Paint.Align.CENTER
        }
        for (h in listOf(0, 6, 12, 18, 24)) {
            c.drawText(if (h == 24) "24" else "$h", x(h * 60).coerceIn(12f, widthPx - 12f), heightPx - 4f, tickPaint)
        }

        // 오늘의 간·만조 점과 시각
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 19f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        pts.filter { it.minute in 0..1440 }.forEach { p ->
            val px = x(p.minute)
            val py = y(p.level)
            dotPaint.color = if (p.isHigh) line else low
            c.drawCircle(px, py, 6f, dotPaint)
            labelPaint.color = dotPaint.color
            val hh = (p.minute / 60).coerceIn(0, 23)
            val mm = p.minute % 60
            val txt = String.format("%s %02d:%02d", if (p.isHigh) "만" else "간", hh, mm)
            // 만조는 점 위, 간조도 점 위(곡선 바닥 쪽이라 아래는 시간 눈금과 겹침)
            val ty = if (p.isHigh) (py - 10f).coerceAtLeast(18f) else (py - 12f).coerceAtLeast(18f)
            c.drawText(txt, px.coerceIn(48f, widthPx - 48f), ty, labelPaint)
        }

        // 지금 위치
        TideCurve.levelAt(pts, nowMinute)?.let { lv ->
            val nx = x(nowMinute)
            c.drawLine(nx, padTop - 6f, nx, padTop + plotH, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = nowC
                strokeWidth = 2.5f
            })
            c.drawCircle(nx, y(lv), 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = nowC })
        }
        return bmp
    }
}
