package com.mulddae.calendar.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class AppStorage(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("mulddae_data_prefs", Context.MODE_PRIVATE)
    }

    private val securePrefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "mulddae_secure_keys",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("mulddae_keys_fallback", Context.MODE_PRIVATE)
        }
    }

    // ---------- API Keys (Encrypted) ----------
    fun getKhoaApiKey(): String = securePrefs.getString(KEY_KHOA, "") ?: ""
    fun getKmaWeatherApiKey(): String = securePrefs.getString(KEY_KMA_WEATHER, "") ?: ""
    fun getKmaWarningApiKey(): String = securePrefs.getString(KEY_KMA_WARNING, "") ?: ""

    fun saveApiKeys(khoaKey: String, kmaWeatherKey: String, kmaWarningKey: String) {
        securePrefs.edit()
            .putString(KEY_KHOA, khoaKey.trim())
            .putString(KEY_KMA_WEATHER, kmaWeatherKey.trim())
            .putString(KEY_KMA_WARNING, kmaWarningKey.trim())
            .apply()
    }

    // ---------- Points ----------
    fun getPoints(): List<FishingPoint> {
        val raw = prefs.getString(KEY_POINTS, null) ?: return FishingPoint.defaults()
        return runCatching { json.decodeFromString<List<FishingPoint>>(raw) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: FishingPoint.defaults()
    }

    fun savePoints(points: List<FishingPoint>) {
        prefs.edit().putString(KEY_POINTS, json.encodeToString(points)).apply()
    }

    fun getSelectedPoint(): FishingPoint {
        val points = getPoints()
        val settings = getSettings()
        return points.find { it.id == settings.selectedPointId } ?: points.first()
    }

    fun cycleSelectedPoint(): FishingPoint {
        val points = getPoints()
        val settings = getSettings()
        val currentIdx = points.indexOfFirst { it.id == settings.selectedPointId }.coerceAtLeast(0)
        val next = points[(currentIdx + 1) % points.size]
        saveSettings(settings.copy(selectedPointId = next.id))
        return next
    }

    // ---------- Settings ----------
    fun getSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    fun getLastSyncEpochMs(): Long = prefs.getLong(KEY_LAST_SYNC, 0L)
    fun setLastSyncEpochMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC, epochMs).apply()
    }

    // ---------- Feeding Alarms ----------
    fun getFeedingAlarms(): List<FeedingAlarmEntry> {
        val raw = prefs.getString(KEY_FEEDING_ALARMS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<FeedingAlarmEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun saveFeedingAlarms(list: List<FeedingAlarmEntry>) {
        prefs.edit().putString(KEY_FEEDING_ALARMS, json.encodeToString(list)).apply()
    }

    // ---------- Tide Cache (1+ month offline support) ----------
    fun getTideDay(stationCode: String, date: LocalDate): TideDayCache? {
        val key = "tide_${stationCode}_${date.format(DateTimeFormatter.ISO_LOCAL_DATE)}"
        val raw = prefs.getString(key, null) ?: return null
        return runCatching { json.decodeFromString<TideDayCache>(raw) }.getOrNull()
    }

    fun saveTideDay(cache: TideDayCache) {
        val key = "tide_${cache.stationCode}_${cache.date}"
        prefs.edit().putString(key, json.encodeToString(cache)).apply()
    }

    // ---------- Water Temp Cache ----------
    fun getWaterTemp(stationCode: String): WaterTempCache? {
        val raw = prefs.getString("wtem_${stationCode}", null) ?: return null
        return runCatching { json.decodeFromString<WaterTempCache>(raw) }.getOrNull()
    }

    fun saveWaterTemp(cache: WaterTempCache) {
        prefs.edit().putString("wtem_${cache.stationCode}", json.encodeToString(cache)).apply()
    }

    // ---------- Weather Cache ----------
    fun getWeather(nx: Int, ny: Int): WeatherCache? {
        val raw = prefs.getString("weather_${nx}_${ny}", null) ?: return null
        return runCatching { json.decodeFromString<WeatherCache>(raw) }.getOrNull()
    }

    fun saveWeather(cache: WeatherCache) {
        prefs.edit().putString("weather_${cache.nx}_${cache.ny}", json.encodeToString(cache)).apply()
    }

    // ---------- Mid-term Sea Weather Cache ----------
    fun getMidWeather(regionCode: String): MidWeatherCache? {
        val raw = prefs.getString("mid_weather_${regionCode}", null) ?: return null
        return runCatching { json.decodeFromString<MidWeatherCache>(raw) }.getOrNull()
    }

    fun saveMidWeather(cache: MidWeatherCache) {
        prefs.edit().putString("mid_weather_${cache.regionCode}", json.encodeToString(cache)).apply()
    }

    // ---------- Open-Meteo Marine Cache ----------
    fun getMarine(pointId: String): MarineCache? {
        val raw = prefs.getString("marine_cache_${pointId}", null) ?: return null
        return runCatching { json.decodeFromString<MarineCache>(raw) }.getOrNull()
    }

    fun saveMarine(cache: MarineCache) {
        prefs.edit().putString("marine_cache_${cache.pointId}", json.encodeToString(cache)).apply()
    }

    // ---------- Warning Cache ----------
    fun getWarning(): WarningCache? {
        val raw = prefs.getString(KEY_WARNING_CACHE, null) ?: return null
        return runCatching { json.decodeFromString<WarningCache>(raw) }.getOrNull()
    }

    fun saveWarning(cache: WarningCache) {
        prefs.edit().putString(KEY_WARNING_CACHE, json.encodeToString(cache)).apply()
    }

    companion object {
        private const val KEY_KHOA = "api_key_khoa"
        private const val KEY_KMA_WEATHER = "api_key_kma_weather"
        private const val KEY_KMA_WARNING = "api_key_kma_warning"
        private const val KEY_POINTS = "fishing_points_v2"
        private const val KEY_SETTINGS = "app_settings_v3"
        private const val KEY_WARNING_CACHE = "warning_cache_v1"
        private const val KEY_LAST_SYNC = "last_sync_epoch_ms"
        private const val KEY_FEEDING_ALARMS = "feeding_alarms_v1"
    }
}
