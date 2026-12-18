package com.glasslauncher.tv.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.net.URLEncoder
import kotlin.math.roundToInt

/** What the top bar shows: current conditions for the chosen city (Open-Meteo, no key needed). */
/** One of the next days (EB, #73: the next five days): its date, sky, high and low. */
data class WeatherDay(val date: java.time.LocalDate, val code: Int, val hiC: Double, val loC: Double) {
    val icon: String get() = WeatherNow("", 0.0, code, true).icon
}

data class WeatherNow(
    val city: String, val tempC: Double, val code: Int, val day: Boolean,
    val hiC: Double = Double.NaN, val loC: Double = Double.NaN, val feelsC: Double = Double.NaN,
    val humidity: Int = -1, val windKmh: Double = Double.NaN,
    val days: List<WeatherDay> = emptyList(),
) {
    /** sun | moon | partly | cloud | fog | drizzle | rain | snow | storm */
    val icon: String get() = when (code) {
        0, 1 -> if (day) "sun" else "moon"
        2 -> "partly"
        3 -> "cloud"
        45, 48 -> "fog"
        51, 53, 55, 56, 57 -> "drizzle"
        61, 63, 65, 66, 67, 80, 81, 82 -> "rain"
        71, 73, 75, 77, 85, 86 -> "snow"
        95, 96, 99 -> "storm"
        else -> "cloud"
    }
    /** The sky in English: the key of its word. */
    private val conditionEn: String get() = when (code) {
        0 -> "Clear"
        1 -> "Mostly Clear"
        2 -> "Partly Cloudy"
        3 -> "Broken Clouds"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing Drizzle"
        61 -> "Light Rain"
        63 -> "Rain"
        65 -> "Heavy Rain"
        66, 67 -> "Freezing Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow Showers"
        95 -> "Thunderstorm"
        96, 99 -> "Hail Storm"
        else -> ""
    }
    /** The sky in words, in the language in use. */
    val condition: String get() = com.glasslauncher.tv.ui.weatherWord(conditionEn)
    fun temp(fahrenheit: Boolean) = (if (fahrenheit) tempC * 9 / 5 + 32 else tempC).roundToInt().toString() + "°"
}

class Weather(private val settings: Settings, private val http: Http, private val scope: CoroutineScope) {
    val now = MutableStateFlow<WeatherNow?>(null)
    private var place: Triple<String, Double, Double>? = null

    @Volatile private var kick = 0L
    /** Something on screen shows the weather (the top bar, the menu, the screensaver, the background's info, a widget). */
    private fun wanted() = settings.weatherMode != "off" || (settings.menuMode != "off" && settings.menuWeather) || settings.saverWeather || settings.bgInfoWeather || settings.widgetsOn

    fun start() {
        scope.launch(Dispatchers.IO) {
            var fails = 0
            while (true) {
                val ok = !wanted() || runCatching { refresh() }.onFailure { Glog.w("Weather", it) }.getOrDefault(false)
                fails = if (ok) 0 else fails + 1
                if (fails == 1) Glog.i("Weather: not read, asked again soon")
                // (Asked again soon after a failure, and at once when the network is back or the city or source changes: it waited its
                // full quarter of an hour, so a TV that started before its network was up showed no weather that long. His report.)
                val from = System.currentTimeMillis(); val wait = retryMs(fails)
                while (System.currentTimeMillis() - from < wait && kick <= from) delay(1000)
            }
        }
    }
    /** The network is back, or the city / the source changed: read now. */
    fun wake() { kick = System.currentTimeMillis() }

    /** The place the city name resolved to, shown in Settings ("Dhī Qār, Iraq"). */
    val found = MutableStateFlow("")

    private val month = 30L * 24 * 3600_000

    /**
     * Finds the city. Open-Meteo first; then OpenStreetMap (understands Arabic names); then, for names typed
     * as one word ("dhiqar"), the same word split in two ("dhi qar").
     */
    private fun locate(city: String): Pair<Double, Double>? {
        fun meteo(q: String) = runCatching {
            http.json("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(q, "UTF-8"), month)
                .optJSONArray("results")?.optJSONObject(0)?.let { r ->
                    found.value = listOfNotNull(r.optString("name"), r.optString("country").takeIf { it.isNotBlank() }).joinToString(", ")
                    r.getDouble("latitude") to r.getDouble("longitude")
                }
        }.getOrNull()
        fun osm(q: String) = runCatching {
            http.jsonArray("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + URLEncoder.encode(q, "UTF-8"), month)
                .optJSONObject(0)?.let { r ->
                    found.value = r.optString("display_name").split(",").let { (it.firstOrNull().orEmpty() + ", " + it.lastOrNull().orEmpty().trim()) }
                    r.getString("lat").toDouble() to r.getString("lon").toDouble()
                }
        }.getOrNull()
        meteo(city)?.let { return it }
        osm(city)?.let { return it }
        val w = city.trim()
        if (' ' !in w && w.length in 5..12) for (i in 2..w.length - 2) meteo(w.substring(0, i) + " " + w.substring(i))?.let { return it }
        return null
    }

    /**
     * The weather's city as a place on the map (the prayer times need it), found as the weather finds it and kept.
     * Off the main thread: it may ask the map services the first time.
     */
    fun coords(): Pair<Double, Double>? {
        val city = settings.weatherPlace.ifBlank { return null }
        place?.takeIf { it.first == city }?.let { return it.second to it.third }
        // (A city not found is asked again after 2, 10, then 30 minutes: the map services ask for few requests.)
        val (fails, at) = notFound[city] ?: (0 to 0L)
        if (fails > 0 && System.currentTimeMillis() - at < listOf(2, 10, 30)[(fails - 1).coerceAtMost(2)] * 60_000L) return null
        val ll = locate(city) ?: run { notFound[city] = (fails + 1) to System.currentTimeMillis(); return null }
        notFound.remove(city)
        place = Triple(city, ll.first, ll.second)
        return ll
    }

    private val notFound = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>()

    /** Called when the city or the source changes in Settings. */
    fun reload() { place = null; if (wanted()) wake() else scope.launch(Dispatchers.IO) { runCatching { refresh() } } }

    /** True: read, or nothing to read (no city). False: asked again soon. */
    private fun refresh(): Boolean {
        val city = settings.weatherPlace.ifBlank { found.value = "Choose a city"; return true }
        if (System.currentTimeMillis() < NetState.failUntil) throw java.io.IOException("QA: the network is off")
        val p = place?.takeIf { it.first == city } ?: run {
            val ll = locate(city) ?: run { found.value = "City not found"; return false }
            Triple(city, ll.first, ll.second).also { place = it }
        }
        val name = found.value.substringBefore(",").ifBlank { city }
        // (The source chosen first; one that doesn't answer hands over to the others.)
        val order = listOf(settings.weatherSource) + SOURCES.map { it.first }.filter { it != settings.weatherSource }
        var why: Throwable? = null
        for (src in order) {
            val w = runCatching { read(src, name, p.second, p.third) }.onFailure { if (why == null) why = it }.getOrNull() ?: continue
            if (src != order[0]) Glog.i("Weather: " + order[0] + " didn't answer, read from " + src)
            android.util.Log.d("GlassWeather", "read from " + src + ": " + w.tempC + " code " + w.code + " days " + w.days.size)
            now.value = w; return true
        }
        throw why ?: java.io.IOException("no weather source answered")
    }

    private fun read(src: String, name: String, lat: Double, lon: Double): WeatherNow? {
        // (Four decimals: the place to about ten metres is more than a forecast needs, and MET Norway asks for no more.)
        val la = "%.4f".format(java.util.Locale.US, lat); val lo = "%.4f".format(java.util.Locale.US, lon)
        val zone = java.time.ZoneId.systemDefault(); val at = java.time.Instant.now()
        return when (src) {
            "metno" -> fromMetNo(http.json("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=$la&lon=$lo", 10 * 60_000L, agent = "Glassio/1.0 (Android TV home screen)"), name, zone, at)
            "wttr" -> fromWttr(http.json("https://wttr.in/$la,$lo?format=j1", 10 * 60_000L), name, java.time.LocalTime.now())
            else -> fromMeteo(http.json("https://api.open-meteo.com/v1/forecast?latitude=$la&longitude=$lo&current=temperature_2m,weather_code,is_day,apparent_temperature,relative_humidity_2m,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,weather_code&forecast_days=6&timezone=auto", 10 * 60_000L), name)
        }
    }

    companion object {
        /** The services the weather can come from, none with a key: the setting's value and its name. */
        val SOURCES = listOf("meteo" to "Open-Meteo", "metno" to "MET Norway", "wttr" to "wttr.in")
        /** How long until the weather is asked again: a quarter of an hour, or after [fails] failures in a row 20 s, 40 s … up to that. */
        fun retryMs(fails: Int): Long = if (fails <= 0) 15 * 60_000L else (20_000L shl (fails - 1).coerceAtMost(6)).coerceAtMost(15 * 60_000L)

        fun fromMeteo(j: org.json.JSONObject, city: String): WeatherNow? {
            val c = j.optJSONObject("current") ?: return null
            val d = j.optJSONObject("daily")
            return WeatherNow(city, c.optDouble("temperature_2m"), c.optInt("weather_code"), c.optInt("is_day", 1) == 1,
                d?.optJSONArray("temperature_2m_max")?.optDouble(0) ?: Double.NaN, d?.optJSONArray("temperature_2m_min")?.optDouble(0) ?: Double.NaN,
                c.optDouble("apparent_temperature"), c.optInt("relative_humidity_2m", -1), c.optDouble("wind_speed_10m"),
                // (Today is the first; the five after it.)
                runCatching {
                    val dates = d!!.getJSONArray("time"); val hi = d.getJSONArray("temperature_2m_max"); val lo = d.getJSONArray("temperature_2m_min"); val code = d.optJSONArray("weather_code")
                    (1 until dates.length()).map { i -> WeatherDay(java.time.LocalDate.parse(dates.getString(i)), code?.optInt(i) ?: 3, hi.optDouble(i), lo.optDouble(i)) }
                }.getOrDefault(emptyList()))
        }

        /** MET Norway's symbol ("lightrainshowers_day") as the sky's number used here (WMO's). */
        fun metCode(symbol: String): Int { val s = symbol.substringBefore('_'); return when {
            "thunder" in s -> 95
            "sleet" in s -> 67
            "snow" in s -> if ("showers" in s) 85 else if (s.startsWith("light")) 71 else if (s.startsWith("heavy")) 75 else 73
            "rain" in s -> if ("showers" in s) 80 else if (s.startsWith("light")) 61 else if (s.startsWith("heavy")) 65 else 63
            s == "clearsky" -> 0; s == "fair" -> 1; s == "partlycloudy" -> 2; s == "fog" -> 45
            else -> 3 } }

        /** MET Norway's forecast: hour by hour, so the days' highs and lows are worked out here, in the TV's own time. */
        fun fromMetNo(j: org.json.JSONObject, city: String, zone: java.time.ZoneId, at: java.time.Instant): WeatherNow? {
            val ts = j.optJSONObject("properties")?.optJSONArray("timeseries") ?: return null
            class Hour(val day: java.time.LocalDate, val hour: Int, val temp: Double, val symbol: String, val o: org.json.JSONObject)
            val hours = (0 until ts.length()).mapNotNull { i -> val o = ts.optJSONObject(i) ?: return@mapNotNull null; val data = o.optJSONObject("data") ?: return@mapNotNull null
                val t = runCatching { java.time.Instant.parse(o.getString("time")).atZone(zone) }.getOrNull() ?: return@mapNotNull null
                val sym = listOf("next_1_hours", "next_6_hours", "next_12_hours").firstNotNullOfOrNull { data.optJSONObject(it)?.optJSONObject("summary")?.optString("symbol_code")?.takeIf { s -> s.isNotBlank() } }.orEmpty()
                Hour(t.toLocalDate(), t.hour, data.optJSONObject("instant")?.optJSONObject("details")?.optDouble("air_temperature") ?: Double.NaN, sym, data) }
            val first = hours.firstOrNull() ?: return null
            val det = first.o.optJSONObject("instant")?.optJSONObject("details") ?: return null
            val today = at.atZone(zone).toLocalDate(); val hourNow = at.atZone(zone).hour
            val byDay = hours.filter { !it.temp.isNaN() }.groupBy { it.day }
            fun hi(d: java.time.LocalDate) = byDay[d]?.maxOfOrNull { it.temp } ?: Double.NaN
            fun lo(d: java.time.LocalDate) = byDay[d]?.minOfOrNull { it.temp } ?: Double.NaN
            // (A sky with no "_day" / "_night" of its own, such as cloudy: by the hour here.)
            val day = if (first.symbol.endsWith("_night")) false else if (first.symbol.endsWith("_day")) true else hourNow in 6..18
            return WeatherNow(city, det.optDouble("air_temperature"), metCode(first.symbol), day, hi(today), lo(today), Double.NaN,
                det.optDouble("relative_humidity").let { if (it.isNaN()) -1 else Math.round(it).toInt() }, det.optDouble("wind_speed") * 3.6,
                // (A day's sky: the hour nearest noon that has one.)
                byDay.keys.filter { it > today }.sorted().take(5).map { d -> WeatherDay(d, metCode(byDay[d]!!.filter { it.symbol.isNotBlank() }.minByOrNull { Math.abs(it.hour - 12) }?.symbol ?: "cloudy"), hi(d), lo(d)) })
        }

        /** wttr.in's sky number (World Weather Online's) as the one used here. */
        fun wttrCode(c: Int): Int = when (c) {
            113 -> 0; 116 -> 2; 119, 122 -> 3; 143, 248, 260 -> 45
            263, 266 -> 51; 281, 284 -> 56; 176, 293, 296 -> 61; 299, 302 -> 63; 305, 308 -> 65; 311, 314 -> 66
            182, 185, 317, 320, 350, 362, 365, 374, 377 -> 67
            179, 323, 326 -> 71; 227, 329, 332 -> 73; 230, 335, 338 -> 75
            353 -> 80; 356 -> 81; 359 -> 82; 368 -> 85; 371 -> 86
            200, 386, 389 -> 95; 392, 395 -> 96
            else -> 3 }

        fun fromWttr(j: org.json.JSONObject, city: String, time: java.time.LocalTime): WeatherNow? {
            val c = j.optJSONArray("current_condition")?.optJSONObject(0) ?: return null
            val days = j.optJSONArray("weather")
            fun num(o: org.json.JSONObject?, k: String) = o?.optString(k)?.toDoubleOrNull() ?: Double.NaN
            val today = days?.optJSONObject(0)
            // (Day or night: by the place's own sunrise and sunset, which come with it.)
            val fmt = java.time.format.DateTimeFormatter.ofPattern("hh:mm a", java.util.Locale.US)
            val astro = today?.optJSONArray("astronomy")?.optJSONObject(0)
            val day = runCatching { time.isAfter(java.time.LocalTime.parse(astro!!.getString("sunrise"), fmt)) && time.isBefore(java.time.LocalTime.parse(astro.getString("sunset"), fmt)) }.getOrDefault(time.hour in 6..18)
            return WeatherNow(city, num(c, "temp_C").takeIf { !it.isNaN() } ?: return null, wttrCode(c.optString("weatherCode").toIntOrNull() ?: 0), day,
                num(today, "maxtempC"), num(today, "mintempC"), num(c, "FeelsLikeC"), c.optString("humidity").toIntOrNull() ?: -1, num(c, "windspeedKmph"),
                (1 until (days?.length() ?: 0)).mapNotNull { i -> val d = days!!.optJSONObject(i) ?: return@mapNotNull null
                    val date = runCatching { java.time.LocalDate.parse(d.getString("date")) }.getOrNull() ?: return@mapNotNull null
                    WeatherDay(date, wttrCode(d.optJSONArray("hourly")?.optJSONObject(4)?.optString("weatherCode")?.toIntOrNull() ?: 119), num(d, "maxtempC"), num(d, "mintempC")) })
        }
    }
}
