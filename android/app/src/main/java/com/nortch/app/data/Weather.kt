package com.nortch.app.data

import com.nortch.app.util.enc
import com.nortch.app.util.httpGet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class Hour(val label: String, val temp: Int, val code: Int, val day: Boolean)

data class WeatherNow(
    val place: String,
    val temp: Int,
    val high: Int,
    val low: Int,
    val code: Int,
    val day: Boolean,
    val hours: List<Hour>,
    val error: String? = null,
) {
    val label get() = labelOf(code)

    companion object {
        fun labelOf(code: Int) = when (code) {
            0 -> "Clear"
            1, 2 -> "Partly Cloudy"
            3 -> "Cloudy"
            45, 48 -> "Fog"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
            71, 73, 75, 77, 85, 86 -> "Snow"
            95, 96, 99 -> "Thunderstorm"
            else -> "Cloudy"
        }
    }
}

/**
 * Weather from Open-Meteo (free, no account; only the city name is sent),
 * refreshed every 20 minutes while a weather widget is showing.
 */
object Weather {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val now = MutableStateFlow<WeatherNow?>(null)
    private var lastKey = ""
    private var lastAt = 0L

    fun refresh(city: String, fahrenheit: Boolean, force: Boolean = false) {
        val key = "$city|$fahrenheit"
        if (city.isBlank()) {
            now.value = null
            return
        }
        if (!force && key == lastKey && System.currentTimeMillis() - lastAt < 20 * 60_000 && now.value?.error == null) return
        lastKey = key
        lastAt = System.currentTimeMillis()
        io.launch {
            val g = httpGet("https://geocoding-api.open-meteo.com/v1/search?count=1&name=${enc(city)}")
            if (g == null) {
                if (now.value == null) now.value = WeatherNow("", 0, 0, 0, 3, true, emptyList(), "Offline")
                lastAt = 0
                return@launch
            }
            val place = try {
                JSONObject(g).optJSONArray("results")?.optJSONObject(0)
            } catch (_: Exception) {
                null
            }
            if (place == null) {
                now.value = WeatherNow("", 0, 0, 0, 3, true, emptyList(), "City not found")
                return@launch
            }
            val unit = if (fahrenheit) "&temperature_unit=fahrenheit" else ""
            val w = httpGet(
                "https://api.open-meteo.com/v1/forecast?latitude=${place.getDouble("latitude")}&longitude=${place.getDouble("longitude")}" +
                    "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2$unit"
            ) ?: return@launch
            try {
                val o = JSONObject(w)
                val cur = o.getJSONObject("current")
                val hourly = o.getJSONObject("hourly")
                val times = hourly.getJSONArray("time")
                val nowHour = cur.getString("time").take(13)
                var idx = 0
                for (i in 0 until times.length()) if (times.getString(i) >= nowHour) {
                    idx = i
                    break
                }
                val hours = (0 until 6).mapNotNull { k ->
                    val i = idx + k
                    if (i >= times.length()) return@mapNotNull null
                    val t = times.getString(i)
                    val h = t.substring(11, 13).toIntOrNull() ?: 0
                    val label = if (k == 0) "Now" else if (h == 0) "12am" else if (h < 12) "${h}am" else if (h == 12) "12pm" else "${h - 12}pm"
                    Hour(label, Math.round(hourly.getJSONArray("temperature_2m").getDouble(i)).toInt(), hourly.getJSONArray("weather_code").getInt(i), hourly.getJSONArray("is_day").getInt(i) == 1)
                }
                val daily = o.getJSONObject("daily")
                now.value = WeatherNow(
                    place.optString("name"),
                    Math.round(cur.getDouble("temperature_2m")).toInt(),
                    Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
                    Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
                    cur.getInt("weather_code"),
                    cur.optInt("is_day", 1) == 1,
                    hours,
                )
            } catch (_: Exception) {
            }
        }
    }
}
