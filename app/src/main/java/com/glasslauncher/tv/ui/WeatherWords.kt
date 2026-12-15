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
    if (en == "Clear") return I18n.tr("Clear sky", en)
    return if (en in WEATHER_WORDS) I18n.tr(en) else en
}

/** The day's highest and lowest: H and L are English, arrows say it in every other language. */
fun highLow(high: String, low: String, colon: String = ":"): String = if (I18n.lang == "en") "H$colon$high  L$colon$low" else "↑$high  ↓$low"

/** The genres as TMDB and the add-ons name them (here for the collector too). */
private val GENRES = setOf("Action", "Adventure", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy", "History", "Horror", "Music", "Mystery", "Romance", "Science Fiction", "Sci-Fi",
    "TV Movie", "Thriller", "War", "Western", "Action & Adventure", "Kids", "News", "Reality", "Sci-Fi & Fantasy", "Soap", "Talk", "War & Politics", "Biography", "Sport")

/** A title's genre in the language in use. (Animation alone is how the carousel moves.) */
fun genreWord(g: String): String = if (g == "Animation") I18n.tr("Animated film", g) else if (g in GENRES) I18n.tr(g) else g

/** A Home Assistant device's states, by what it calls them (here for the collector too). */
private val DEVICE_WORDS = mapOf("heat" to "Heat", "cool" to "Cool", "heat_cool" to "Heat and cool", "dry" to "Drying", "fan_only" to "Fan only", "eco" to "Eco", "electric" to "Electric",
    "gas" to "Gas", "heat_pump" to "Heat pump", "high_demand" to "High demand", "jammed" to "Jammed", "paused" to "Paused", "standby" to "Standby", "buffering" to "Buffering",
    "cleaning" to "Cleaning", "docked" to "Docked", "returning" to "Going back", "error" to "Error", "mowing" to "Mowing", "disarmed" to "Disarmed",
    "armed_home" to "Armed · At home", "armed_away" to "Armed · Away", "armed_night" to "Armed · Night", "armed_vacation" to "Armed · Vacation", "armed_custom_bypass" to "Armed",
    "pending" to "Pending", "arming" to "Arming", "disarming" to "Disarming", "triggered" to "Triggered", "active" to "Active",
    "closed" to "Closed", "opening" to "Opening", "closing" to "Closing", "locked" to "Locked", "unlocked" to "Unlocked", "locking" to "Locking", "unlocking" to "Unlocking",
    "on" to "On", "off" to "Off", "auto" to "Auto", "performance" to "Performance", "idle" to "Idle", "playing" to "Playing", "unknown" to "Unknown", "home" to "At home", "away" to "Away",
    "low" to "Low", "normal" to "Normal", "connected" to "Connected", "disconnected" to "Disconnected", "detected" to "Detected", "motion" to "Motion", "no_motion" to "No motion",
    "is_wet" to "Wet", "is_dry" to "Dry", "all_clear" to "All clear",
    "sunny" to "Sunny", "cloudy" to "Cloudy", "windy" to "Windy", "windy-variant" to "Windy", "clear-night" to "Clear sky", "partlycloudy" to "Partly Cloudy", "fog" to "Fog", "hail" to "Hail Storm",
    "lightning" to "Thunderstorm", "lightning-rainy" to "Thunderstorm", "pouring" to "Heavy Rain", "rainy" to "Rain", "snowy" to "Snow", "snowy-rainy" to "Snow Showers")

/** [state] as Home Assistant writes it, in words. (Plain Open is what a button does.) */
fun deviceWord(state: String): String =
    if (state == "open") I18n.tr("It's open", "Open") else I18n.tr(DEVICE_WORDS[state] ?: state.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() })
