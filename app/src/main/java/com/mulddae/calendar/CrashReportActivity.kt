package com.mulddae.calendar

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.mulddae.calendar.domain.CrashReport
import java.io.File

/**
 * 직전에 앱이 비정상 종료됐을 때 그 원인을 보여주는 화면.
 * Compose·ViewModel을 전혀 쓰지 않는 기본 화면이라, 앱 본 화면이 계속 죽어도 이 화면은 열립니다.
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val file = File(filesDir, CrashReport.FILE_NAME)
        val text = runCatching { file.readText() }.getOrDefault("오류 기록을 읽지 못했습니다.")
        val pad = (16 * resources.displayMetrics.density).toInt()

        val title = TextView(this).apply {
            setText("앱이 비정상 종료됐어요\n아래 화면을 캡처해서 보내 주세요")
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(0xEF, 0x44, 0x44))
            setPadding(0, 0, 0, pad / 2)
        }
        val body = TextView(this).apply {
            setText(text)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val copy = Button(this).apply {
            setText("오류 내용 복사")
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("물때 달력 오류", text))
                Toast.makeText(this@CrashReportActivity, "복사했습니다", Toast.LENGTH_SHORT).show()
            }
        }
        val share = Button(this).apply {
            setText("공유")
            setOnClickListener {
                runCatching {
                    startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            },
                            "오류 내용 보내기"
                        )
                    )
                }
            }
        }
        val reopen = Button(this).apply {
            setText("기록 지우고 앱 다시 열기")
            setOnClickListener {
                file.delete()
                startActivity(Intent(this@CrashReportActivity, MainActivity::class.java))
                finish()
            }
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(copy)
            addView(share)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad * 2)
            addView(title)
            addView(buttons)
            addView(reopen)
            addView(body)
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    companion object {
        /** 직전 비정상 종료 기록이 있으면 true */
        fun hasPendingReport(context: Context): Boolean =
            File(context.filesDir, CrashReport.FILE_NAME).exists()
    }
}
