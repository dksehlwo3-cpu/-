package com.mulddae.calendar.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import com.mulddae.calendar.domain.TideCurve

/**
 * 대형 위젯 하단의 오늘 조위 곡선 이미지 (비트맵 렌더링).
 * 그라데이션 채움, 들물/날물 색상 구분, 그리드 점선, 간·만조 시각, 현재 위치 글로우 마커를 포함합니다.
 */
object TideGraphRenderer {

    fun render(
        pts: List<TideCurve.Pt>,
        nowMinute: Int,
        dark: Boolean,
        widthPx: Int = 780,
        heightPx: Int = 156
    ): Bitmap? {
        val samples = TideCurve.sampleDay(pts, 10)
        if (samples.size < 2) return null

        val riseColor = if (dark) Color.rgb(0x5F, 0xB0, 0xE3) else Color.rgb(0x1D, 0x6F, 0xA3)
        val fallColor = if (dark) Color.rgb(0x34, 0xD3, 0x99) else Color.rgb(0x10, 0x9E, 0x6E)
        val sub = if (dark) Color.rgb(0x8A, 0x9B, 0xA8) else Color.rgb(0x64, 0x74, 0x8B)
        val gridC = if (dark) Color.argb(45, 0x94, 0xA3, 0xB8) else Color.argb(45, 0x64, 0x74, 0x8B)
        val haloBg = if (dark) Color.rgb(0x0F, 0x1B, 0x24) else Color.rgb(0xFF, 0xFF, 0xFF)
        val nowC = Color.rgb(0xF5, 0x9E, 0x0B)

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val padTop = 30f
        val padBottom = 26f
        val padX = 10f
        val plotH = heightPx - padTop - padBottom
        val plotW = widthPx - padX * 2
        val minL = samples.minOf { it.second }
        val maxL = samples.maxOf { it.second }
        val span = (maxL - minL).coerceAtLeast(10.0)
        fun x(min: Int) = padX + plotW * (min / 1440f)
        fun y(level: Double) = padTop + plotH * (1f - ((level - minL) / span).toFloat())

        // 1. 점선 그리드 (06, 12, 18시 + 중앙 가로선)
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gridC
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        for (h in listOf(6, 12, 18)) {
            val gx = x(h * 60)
            c.drawLine(gx, padTop, gx, padTop + plotH, gridPaint)
        }
        c.drawLine(padX, padTop + plotH / 2f, padX + plotW, padTop + plotH / 2f, gridPaint)
        // 바닥 기준선
        c.drawLine(padX, padTop + plotH, padX + plotW, padTop + plotH, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gridC
            strokeWidth = 1.5f
        })

        // 2. 그라데이션 채움
        val fill = Path()
        samples.forEachIndexed { i, (m, lv) ->
            if (i == 0) {
                fill.moveTo(x(m), padTop + plotH)
                fill.lineTo(x(m), y(lv))
            } else {
                fill.lineTo(x(m), y(lv))
            }
        }
        fill.lineTo(x(samples.last().first), padTop + plotH)
        fill.close()
        c.drawPath(fill, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, padTop, 0f, padTop + plotH,
                Color.argb(if (dark) 105 else 85, Color.red(riseColor), Color.green(riseColor), Color.blue(riseColor)),
                Color.argb(0, Color.red(riseColor), Color.green(riseColor), Color.blue(riseColor)),
                Shader.TileMode.CLAMP
            )
        })

        // 3. 들물(파랑) / 날물(민트) 곡선 세그먼트
        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 5f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (i in 0 until samples.lastIndex) {
            val (m1, lv1) = samples[i]
            val (m2, lv2) = samples[i + 1]
            val rising = TideCurve.isRising(pts, (m1 + m2) / 2) ?: (lv2 >= lv1)
            segPaint.color = if (rising) riseColor else fallColor
            c.drawLine(x(m1), y(lv1), x(m2), y(lv2), segPaint)
        }

        // 4. 시간 눈금
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sub
            textSize = 19f
            textAlign = Paint.Align.CENTER
        }
        for (h in listOf(0, 6, 12, 18, 24)) {
            val label = if (h == 24) "24시" else String.format("%02d시", h)
            c.drawText(label, x(h * 60).coerceIn(24f, widthPx - 24f), heightPx - 5f, tickPaint)
        }

        // 5. 간·만조 점 (외곽선 링 + 시간)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = haloBg
            style = Paint.Style.FILL
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        pts.filter { it.minute in 0..1440 }.forEach { p ->
            val px = x(p.minute)
            val py = y(p.level)
            val dotColor = if (p.isHigh) riseColor else fallColor
            c.drawCircle(px, py, 8.5f, haloPaint)
            dotPaint.color = dotColor
            c.drawCircle(px, py, 5.5f, dotPaint)

            labelPaint.color = dotColor
            val hh = (p.minute / 60).coerceIn(0, 23)
            val mm = p.minute % 60
            val txt = String.format("%s %02d:%02d", if (p.isHigh) "만" else "간", hh, mm)
            val ty = (py - 12f).coerceAtLeast(20f)
            c.drawText(txt, px.coerceIn(52f, widthPx - 52f), ty, labelPaint)
        }

        // 6. 현재 시각 글로우 마커
        TideCurve.levelAt(pts, nowMinute)?.let { lv ->
            val nx = x(nowMinute)
            val ny = y(lv)
            c.drawLine(nx, padTop - 6f, nx, padTop + plotH, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, Color.red(nowC), Color.green(nowC), Color.blue(nowC))
                strokeWidth = 2.5f
                pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
            })
            c.drawCircle(nx, ny, 11f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, Color.red(nowC), Color.green(nowC), Color.blue(nowC))
            })
            c.drawCircle(nx, ny, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = nowC })
        }
        return bmp
    }
}
