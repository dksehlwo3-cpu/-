package com.mulddae.calendar.domain

/**
 * 기상특보 해석기 (순수 Kotlin, 단위 테스트 대상).
 *
 * 1순위: 기상청 특보현황(getPwnStatus)의 발효현황(t6) 텍스트를 파싱해
 *        "지금 발효 중인" 해상 관련 특보만 골라 포인트 해역과 대조합니다.
 * 2순위(폴백): 특보 발표 목록(getWthrWrnList)에서 특보 종류별 최신 발표만 보고
 *        그 발표가 '해제'면 제외합니다. (어제 발표 → 오늘 해제된 특보가 계속 남는 문제 방지)
 */
object MarineWarnings {

    /** 바다낚시 출조에 영향을 주는 특보 종류(접두어) */
    val MARINE_KINDS = listOf("풍랑", "강풍", "태풍", "폭풍해일")

    /** 폴백(발표 목록)에서 종류별 최신 상태를 추적할 전체 특보명 */
    val FULL_KIND_NAMES = MARINE_KINDS.flatMap { listOf("${it}주의보", "${it}경보") }

    data class ActiveWarning(val kind: String, val areas: String)

    /**
     * 특보현황 t6(발효현황) 텍스트 파싱.
     * 예) "o 풍랑주의보 : 남해동부먼바다, 동해남부남쪽먼바다\r\no 강풍주의보 : 울릉도.독도"
     * 여러 줄로 이어진 지역 목록도 한 항목으로 합칩니다. "o 없음"은 빈 리스트.
     */
    fun parseActiveStatus(t6: String?): List<ActiveWarning> {
        if (t6.isNullOrBlank()) return emptyList()
        val normalized = t6.replace("\r\n", "\n").replace('\r', '\n')
        val segments = normalized.split(Regex("(?m)^\\s*[o○•ㅇ]\\s+"))
        return segments.mapNotNull { raw ->
            val seg = raw.replace(Regex("\\s+"), " ").trim()
            val colon = seg.indexOf(':')
            if (colon <= 0) return@mapNotNull null
            val kind = seg.substring(0, colon).trim()
            val areas = seg.substring(colon + 1).trim()
            val isMarine = MARINE_KINDS.any { kind.contains(it) }
            val isWarning = kind.contains("주의보") || kind.contains("경보")
            if (isMarine && isWarning && areas.isNotBlank()) ActiveWarning(kind, areas) else null
        }
    }

    /**
     * 관측소 기준 해역 키워드. 기상청 해상 예보구역 이름의 접두어와 대응합니다.
     * (예: 통영·거제·부산 → "남해동부", 여수·완도 → "남해서부")
     */
    fun seaZoneKeyword(station: TideStation): String = when (station.seaRegion) {
        "남해" -> if (station.lon >= 127.8) "남해동부" else "남해서부"
        "제주" -> "제주도"
        "동해" -> if (station.lat < 37.0) "동해남부" else "동해중부"
        else -> if (station.lat < 36.2) "서해남부" else "서해중부"
    }

    /**
     * 발효 중인 특보 중 해당 관측소(포인트) 해역에 걸리는 것만 표시용 문자열로 반환.
     * 풍랑·폭풍해일은 해역명으로, 강풍·태풍은 해역명 또는 육상 지역명(통영 등)으로 대조합니다.
     */
    fun matchForStation(active: List<ActiveWarning>, station: TideStation?): List<String> {
        if (station == null) return active.map { "${it.kind} (${shortAreas(it.areas)})" }.distinct().take(3)
        val zone = seaZoneKeyword(station)
        val local = station.warningAreaKeyword
        return active.mapNotNull { w ->
            val tokens = splitAreas(w.areas)
            val seaOnly = w.kind.contains("풍랑") || w.kind.contains("폭풍해일")
            val hit = tokens.firstOrNull { t ->
                t.contains(zone) || (!seaOnly && local.isNotBlank() && t.contains(local)) ||
                    (seaOnly && local.isNotBlank() && t.contains(local) && t.contains("바다"))
            }
            hit?.let { "${w.kind} (${cleanToken(it)})" }
        }.distinct().take(3)
    }

    /**
     * 특보현황 t7(예비특보) 텍스트에서 포인트 해역에 해당하는 해상 예비특보 문구만 추립니다.
     * 형식이 일정하지 않을 수 있어 줄/항목 단위로 나눈 뒤 종류·해역 키워드로 거릅니다.
     * 예) "o 풍랑 예비특보 : 12월 17일 새벽(00시~06시) : 남해동부먼바다"
     */
    fun parsePreliminary(t7: String?, station: TideStation?): List<String> {
        if (t7.isNullOrBlank()) return emptyList()
        val keywords = station?.let { listOf(seaZoneKeyword(it), it.warningAreaKeyword).filter { k -> k.isNotBlank() } }
        val normalized = t7.replace("\r\n", "\n").replace('\r', '\n')
        return normalized.split(Regex("(?m)^\\s*[o○•ㅇ]\\s+"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { seg ->
                seg.isNotBlank() &&
                    MARINE_KINDS.any { seg.contains(it) } &&
                    !seg.contains("없음") &&
                    (keywords == null || keywords.any { seg.contains(it) })
            }
            .map { if (it.length > 70) it.take(68) + "…" else it }
            .distinct()
            .take(3)
    }

    /**
     * 폴백: 특보 발표 목록 (발표시각 yyyyMMddHHmm, 제목) 에서 현재 유효한 해상 특보 제목만 추립니다.
     * 종류별로 가장 최근 발표만 보고, 그 발표가 해당 종류의 '해제'이면 제외합니다.
     */
    fun activeFromAnnouncements(
        items: List<Pair<String, String>>,
        areaKeywords: List<String>
    ): List<String> {
        val sorted = items.sortedByDescending { it.first }
        val result = mutableListOf<String>()
        for (kind in FULL_KIND_NAMES) {
            val latest = sorted.firstOrNull { (_, title) ->
                title.contains(kind) && isAreaMatch(title, areaKeywords)
            } ?: continue
            val title = latest.second
            val idx = title.indexOf(kind)
            val statusPart = title.substring(idx + kind.length).take(6)
            if (!statusPart.contains("해제")) result += title
        }
        return result.distinct().take(3)
    }

    private fun isAreaMatch(title: String, areaKeywords: List<String>): Boolean =
        areaKeywords.isEmpty() || areaKeywords.any { title.contains(it) } || title.contains("해상")

    private fun splitAreas(areas: String): List<String> =
        areas.split(Regex("[,，]"))
            .map { it.trim() }
            .filter { it.isNotBlank() }

    /** "경상남도(통영" 처럼 쉼표 분리로 괄호가 깨진 토큰을 보기 좋게 정리 */
    private fun cleanToken(token: String): String =
        token.replace("(", " ").replace(")", "").replace(Regex("\\s+"), " ").trim()

    private fun shortAreas(areas: String): String {
        val tokens = splitAreas(areas)
        return if (tokens.size <= 1) areas.take(24) else "${tokens.first().take(20)} 외"
    }
}
