package com.glasslauncher.tv.ui

import com.glasslauncher.tv.data.I18n

/**
 * The weather's words in the language in use (#112: they stayed English). They stand here, among the screens, so the
 * words collector finds them. A clear sky has its own key: plain Clear is already a button's word (to empty something).
 */
private val WEATHER_WORDS = listOf("Clear sky", "Mostly Clear", "Partly Cloudy", "Broken Clouds", "Fog", "Drizzle", "Freezing Drizzle",
    "Light Rain", "Rain", "Heavy Rain", "Freezing Rain", "Snow", "Showers", "Snow Showers", "Thunderstorm", "Hail Storm")

fun weatherWord(en: String): String {
    if (en.isBlank()) return en
    val key = if (en == "Clear") "Clear sky" else en
    if (key !in WEATHER_WORDS) return en
    return I18n.tr(key).let { if (it == "Clear sky") "Clear" else it }
}
