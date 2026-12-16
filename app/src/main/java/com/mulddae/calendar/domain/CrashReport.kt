package com.mulddae.calendar.domain

/**
 * 앱이 비정상 종료될 때 원인을 사람이 읽기 쉽게 요약 (순수 로직, 단위 테스트 대상).
 * 맨 위에 '근본 원인'과 우리 앱 코드(com.mulddae) 위치를 먼저 보여주고, 아래에 전체 기록을 붙입니다.
 */
object CrashReport {

    const val FILE_NAME = "last_crash.txt"

    fun format(e: Throwable, appVersion: String, timeText: String, threadName: String): String {
        val root = rootCause(e)
        val appFrames = (generateSequence(e) { it.cause }.toList())
            .flatMap { it.stackTrace.toList() }
            .filter { it.className.startsWith("com.mulddae") }
            .distinct()
            .take(8)
        return buildString {
            appendLine("물때 달력 오류 기록")
            appendLine("버전 $appVersion · $timeText · 스레드 $threadName")
            appendLine()
            appendLine("■ 원인")
            appendLine("${root.javaClass.name}: ${root.message ?: "(메시지 없음)"}")
            if (root !== e) appendLine("(바깥: ${e.javaClass.simpleName}: ${e.message?.take(200) ?: ""})")
            appendLine()
            appendLine("■ 앱 코드 위치")
            if (appFrames.isEmpty()) appendLine("(앱 코드 위치 없음 — 라이브러리 내부)")
            appFrames.forEach { appendLine("${it.className.substringAfterLast('.')}.${it.methodName} (${it.fileName}:${it.lineNumber})") }
            appendLine()
            appendLine("■ 전체 기록")
            append(e.stackTraceToString().take(12_000))
        }
    }

    fun rootCause(e: Throwable): Throwable {
        var cur = e
        val seen = HashSet<Throwable>()
        while (cur.cause != null && cur.cause !== cur && seen.add(cur)) cur = cur.cause!!
        return cur
    }
}
