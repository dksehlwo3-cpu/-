package com.mulddae.calendar.domain

import com.mulddae.calendar.data.CurrentStrength
import com.mulddae.calendar.data.MarineCache
import com.mulddae.calendar.data.WaterTempCache
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class TargetSpeciesGroup(val label: String, val shortLabel: String) {
    ALL("전체 (무난)", "전체"),
    YELLOWTAIL("방어·부시리", "방어·부시리"),
    BREAM("감성돔·참돔", "감성돔·참돔"),
    ROCKFISH("볼락·열기·우럭", "볼락·우럭"),
    HORSE_MACKEREL("전갱이", "전갱이"),
    HAIRTAIL_SQUID("갈치·한치·오징어", "갈치·한치"),
    OCTOPUS_EGI("문어·무늬·쭈꾸미", "문어·무늬");

    companion object {
        fun of(name: String): TargetSpeciesGroup = entries.firstOrNull { it.name == name } ?: ALL
    }
}

enum class RainLevel(val label: String) {
    NONE("맑음/흐림"),
    LIGHT("약한 비"),
    HEAVY("강한 비")
}

data class ResolvedWaterTemp(
    val tempC: Double,
    val isForecast: Boolean // false=해양조사원 실측, true=Open-Meteo 예상
)

data class SpeciesRec(
    val name: String,
    val stars: Int, // 1..5
    val optimalTemp: String,
    val tip: String,
    val isCaution: Boolean = false
)

data class BeginnerMetricTip(
    val statusLabel: String,
    val shortHint: String,
    val detailText: String
)

object SpeciesGuide {

    fun resolveWaterTemp(
        date: LocalDate,
        today: LocalDate,
        waterTemp: WaterTempCache?,
        marine: MarineCache?
    ): ResolvedWaterTemp? {
        if (date == today && waterTemp?.waterTempC != null) {
            return ResolvedWaterTemp(waterTemp.waterTempC, isForecast = false)
        }
        val prefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        val temps = marine?.hourly.orEmpty()
            .filter { it.dateTime.startsWith(prefix) }
            .mapNotNull { it.seaSurfaceTempC }
        if (temps.isNotEmpty()) {
            return ResolvedWaterTemp(temps.average(), isForecast = date != today)
        }
        if (date == today) return null
        return null
    }

    fun tempBadgeLabel(tempC: Double): Pair<String, String> = when {
        tempC < 9.5 -> "저수온" to "입질 예민 · 깊은 수심 공략"
        tempC < 13.0 -> "초저수온" to "볼락·열기·감성돔 적기"
        tempC <= 18.5 -> "적정 수온" to "어종 활성 가장 좋은 구간"
        tempC <= 23.0 -> "고수온 초입" to "참돔·부시리·두족류 활발"
        else -> "고수온" to "야간·새벽 낚시 유리"
    }

    fun recommendForTemp(
        tempC: Double?,
        month: Int,
        isEastSea: Boolean,
        style: FishingStyle,
        window: TimeWindow
    ): List<SpeciesRec> {
        val t = tempC ?: when (month) {
            12, 1, 2 -> 11.5
            3, 4, 5 -> 14.5
            6, 7, 8 -> 22.0
            else -> 18.0
        }
        val list = mutableListOf<SpeciesRec>()
        when {
            t < 10.0 -> {
                list += SpeciesRec("열기·우럭", 5, "8~14°C", "저수온에도 활성 유지 · 바닥층 느린 채비")
                list += SpeciesRec("대구", 4, "6~11°C", "선상 깊은 수심권 집중 공략")
                list += SpeciesRec("볼락", 4, "9~15°C", if (window == TimeWindow.NIGHT) "야간 방파제 석축·상층 유리" else "그늘진 수심층 바닥 노림")
                list += SpeciesRec("감성돔", 2, "12~19°C", "수온 낮아 입질 예민 · 작은 크릴·가벼운 채비", isCaution = true)
            }
            t < 14.0 -> {
                list += SpeciesRec("볼락·열기", 5, "10~15°C", "지금 수온에 가장 활발한 주력 어종")
                list += SpeciesRec("감성돔", 4, "12~19°C", "물돌이 전후 바닥층 집중 · 밑밥 동조 중요")
                list += SpeciesRec(if (isEastSea) "방어·부시리" else "우럭·농어", 4, "11~17°C", "조류 흐르는 여밭·수중여 주변 공략")
                list += SpeciesRec("문어·갑오징어", 2, "15~22°C", "수온 내려가 활성 둔화 · 깊은 곳 위주", isCaution = true)
            }
            t <= 18.5 -> {
                list += SpeciesRec("감성돔·참돔", 5, "13~20°C", "황금 수온대 · 들물/날물 전환 타이밍 집중")
                list += SpeciesRec("전갱이·볼락", 5, "13~19°C", "일출·일몰 피딩 및 야간 집어 유리")
                list += SpeciesRec("방어·부시리", 4, "14~21°C", "조류 살아나는 본류대·수중여 공략")
                list += SpeciesRec("무늬오징어·문어", 4, "15~22°C", "물이 약한 조금~4물 전후 에깅 유리")
            }
            t <= 23.0 -> {
                list += SpeciesRec("참돔·부시리", 5, "17~24°C", "먹이 활동 왕성 · 타이라바·지깅 최적")
                list += SpeciesRec("갈치·한치", 5, "18~25°C", "야간 집어등 · 어두운 그믐달에 호조황")
                list += SpeciesRec("무늬오징어·문어", 5, "18~24°C", "물흐름 약한 날 연안·선상 모두 강세")
                list += SpeciesRec("전갱이", 4, "16~24°C", "새벽·해질녘 떼고기 입질 기대")
            }
            else -> {
                list += SpeciesRec("갈치·한치·오징어", 5, "20~27°C", "한낮 피해 야간 집어등 낚시 최적")
                list += SpeciesRec("부시리·삼치", 4, "19~26°C", "수온 높아 이른 새벽 수면층 공략")
                list += SpeciesRec("참돔", 3, "16~22°C", "고수온기엔 깊은 수심·조류 빠른 곳 이동")
                list += SpeciesRec("볼락", 2, "10~17°C", "고수온으로 활성 저하 · 야간 깊은 곳만", isCaution = true)
            }
        }
        return if (style == FishingStyle.ROCK_BREAKWATER) {
            list.sortedByDescending { if (it.name.contains("대구")) 0 else it.stars }
        } else list
    }

    fun targetTempWarning(group: TargetSpeciesGroup, tempC: Double?): String? {
        if (tempC == null || group == TargetSpeciesGroup.ALL) return null
        return when (group) {
            TargetSpeciesGroup.HAIRTAIL_SQUID ->
                if (tempC < 15.0) "현재 수온(${String.format("%.1f", tempC)}°C)은 갈치·한치 시즌 외(적정 18~25°C)" else null
            TargetSpeciesGroup.OCTOPUS_EGI ->
                if (tempC < 12.0) "현재 수온(${String.format("%.1f", tempC)}°C)은 두족류 활성 저하 구간(적정 15~24°C)" else null
            TargetSpeciesGroup.BREAM ->
                if (tempC < 10.5) "저수온(${String.format("%.1f", tempC)}°C)으로 감성돔 입질이 매우 예민한 시기" else null
            else -> null
        }
    }

    fun pressureTip(hpa: Double?, delta3h: Double? = null): BeginnerMetricTip {
        if (hpa == null) {
            return BeginnerMetricTip("정보 없음", "기압 데이터 대기", "Open-Meteo 예보를 새로고침하면 기압과 입질 힌트가 표시됩니다.")
        }
        val rounded = hpa.roundToInt()
        return when {
            (delta3h != null && delta3h <= -2.5) || hpa <= 1006.0 -> BeginnerMetricTip(
                statusLabel = "${rounded}hPa · 하강",
                shortHint = "반짝 피딩 후 악화 주의",
                detailText = "기압이 낮거나 빠르게 떨어지는 중입니다. 물고기 부레 압력 변화로 잠깐 입질이 살아날 수 있지만, 곧 바람·파도가 거칠어질 수 있으니 철수 준비를 미리 챙기세요."
            )
            hpa >= 1024.0 -> BeginnerMetricTip(
                statusLabel = "${rounded}hPa · 고기압",
                shortHint = "날씨 안정 · 예민한 채비",
                detailText = "고기압 영향으로 날씨는 맑고 잔잔합니다. 다만 물이 맑고 고기가 경계할 수 있어 목줄을 한 단계 가늘게 쓰거나 수심이 조금 더 깊은 곳을 노리는 게 유리합니다."
            )
            else -> BeginnerMetricTip(
                statusLabel = "${rounded}hPa · 안정",
                shortHint = "입질 무난",
                detailText = "1008~1023hPa 사이의 안정적인 기압대입니다. 기압 변화로 인한 스트레스 없이 물때와 수온 흐름대로 낚시하기 좋습니다."
            )
        }
    }

    fun flowTip(flowPercent: Int, strength: CurrentStrength): BeginnerMetricTip {
        val desc = when (strength) {
            CurrentStrength.WEAK -> "내만·약조류 포인트"
            CurrentStrength.NORMAL -> "보통 조류 포인트"
            CurrentStrength.STRONG -> "외해·강조류 포인트"
        }
        return when {
            flowPercent < 35 -> BeginnerMetricTip(
                statusLabel = "${flowPercent}% · 약함",
                shortHint = "가벼운 채비 · 두족류 유리",
                detailText = "$desc 기준 물흐름이 약한 편입니다. 찌나 봉돌을 가볍게 써서 바닥·수중여를 천천히 훑기 좋고, 문어·오징어 낚시에 유리합니다."
            )
            flowPercent <= 68 -> BeginnerMetricTip(
                statusLabel = "${flowPercent}% · 적당",
                shortHint = "채비 컨트롤 쉬움 · 전어종 무난",
                detailText = "$desc 기준 물이 가장 예쁘게 흐르는 구간입니다. 밑밥과 채비 동조가 쉬워 초보자도 입질을 받기 좋습니다."
            )
            else -> BeginnerMetricTip(
                statusLabel = "${flowPercent}% · 빠름",
                shortHint = "무거운 채비 · 물돌이 공략",
                detailText = "$desc 기준 유속이 빠른 날입니다. 채비가 떠내려가기 쉬우니 봉돌·지그헤드를 무겁게 쓰고, 물이 잠시 멈추는 만조·간조 전후(물돌이)를 집중 공략하세요."
            )
        }
    }

    fun moonTip(lunarDay: Int): BeginnerMetricTip {
        val age = String.format("%.1f일", (lunarDay - 1).coerceAtLeast(0).toDouble())
        return when {
            lunarDay in 1..4 || lunarDay >= 26 -> BeginnerMetricTip(
                statusLabel = "음력 ${lunarDay}일 · 어두움",
                shortHint = "야간 대물·집어등 유리",
                detailText = "월령 $age 무렵 그믐·초승달입니다. 밤바다가 어두워 물고기가 얕은 곳까지 경계심 없이 들어오고, 야간 집어등(갈치·한치·볼락) 효율이 가장 높습니다."
            )
            lunarDay in 12..18 -> BeginnerMetricTip(
                statusLabel = "음력 ${lunarDay}일 · 밝음",
                shortHint = "사리 조차 큼 · 야간 경계심↑",
                detailText = "월령 $age 보름 무렵입니다. 달빛이 밝아 밤에는 고기가 깊은 곳이나 그늘로 숨기 쉬우니, 해 질 녘·동틀 녘 피딩이나 깊은 수심층을 노려보세요."
            )
            else -> BeginnerMetricTip(
                statusLabel = "음력 ${lunarDay}일 · 반달",
                shortHint = "조차·야간 모두 무난",
                detailText = "월령 $age 상현·하현 무렵입니다. 조차가 과하지 않고 밤 밝기도 적당해 주·야간 모두 무난하게 출조할 수 있습니다."
            )
        }
    }
}
