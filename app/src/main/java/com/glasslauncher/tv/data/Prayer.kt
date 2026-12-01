package com.glasslauncher.tv.data

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Prayer times worked out on the TV from the place and the date (no service asked): the sun's position by the usual
 * astronomical formulas, then each prayer by its angle under the horizon (Fajr, Isha, Maghrib for some methods),
 * noon (Dhuhr) and the length of a shadow (Asr). Checked against aladhan.com for the same place and method
 * (PureLogicTest.prayerTimes).
 */
object Prayer {
    /** A way of working them out: Fajr's and Isha's angles (or Isha as minutes after Maghrib), Maghrib's angle if any. */
    /** [adj]: minutes added to Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha (as aladhan.com does for Dubai and Turkey). */
    class Method(val key: String, val name: String, val fajr: Double, val isha: Double, val ishaMin: Int = 0, val maghrib: Double = 0.0,
                 val adj: IntArray = IntArray(6))
    val METHODS = listOf(
        Method("mwl", "Muslim World League", 18.0, 17.0),
        Method("makkah", "Umm al-Qura, Makkah", 18.5, 0.0, ishaMin = 90),
        Method("egypt", "Egyptian Authority", 19.5, 17.5),
        Method("karachi", "Karachi", 18.0, 18.0),
        Method("isna", "North America (ISNA)", 15.0, 15.0),
        Method("jafari", "Shia Ithna-Ashari (Jafari)", 16.0, 14.0, maghrib = 4.0),
        Method("tehran", "Tehran", 17.7, 14.0, maghrib = 4.5),
        Method("gulf", "Gulf region", 19.5, 0.0, ishaMin = 90),
        Method("kuwait", "Kuwait", 18.0, 17.5),
        Method("qatar", "Qatar", 18.0, 0.0, ishaMin = 90),
        Method("dubai", "Dubai", 18.2, 18.2, adj = intArrayOf(0, 0, 3, 0, 3, 0)),
        Method("turkey", "Turkey", 18.0, 17.0, adj = intArrayOf(0, -7, 5, 4, 7, 0)),
        Method("france", "France", 12.0, 12.0),
        Method("russia", "Russia", 16.0, 15.0),
        Method("singapore", "Singapore", 20.0, 18.0),
    )
    /** "Automatic": the method most used where the TV's time zone is (a guess; any can be chosen). */
    fun auto(zone: String = java.util.TimeZone.getDefault().id): String = when {
        zone in setOf("Asia/Riyadh", "Asia/Aden") -> "makkah"
        zone == "Africa/Cairo" -> "egypt"
        zone == "Asia/Karachi" || zone == "Asia/Kolkata" || zone == "Asia/Dhaka" -> "karachi"
        zone == "Asia/Tehran" -> "tehran"
        zone in setOf("Asia/Dubai", "Asia/Muscat") -> "dubai"
        zone == "Asia/Kuwait" -> "kuwait"
        zone in setOf("Asia/Qatar", "Asia/Bahrain") -> "qatar"
        zone == "Europe/Istanbul" -> "turkey"
        zone == "Europe/Paris" -> "france"
        zone == "Europe/Moscow" -> "russia"
        zone in setOf("Asia/Singapore", "Asia/Kuala_Lumpur", "Asia/Jakarta") -> "singapore"
        zone.startsWith("America/") -> "isna"
        else -> "mwl"
    }
    fun method(key: String) = METHODS.firstOrNull { it.key == (if (key.isBlank() || key == "auto") auto() else key) } ?: METHODS.first()

    val NAMES = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")
    /** The five prayers (Sunrise is shown but isn't one). */
    val PRAYERS = setOf(0, 2, 3, 4, 5)

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun fixAngle(a: Double) = a - 360.0 * floor(a / 360.0)
    private fun fixHour(h: Double) = h - 24.0 * floor(h / 24.0)

    /** The sun's declination and the equation of time (hours) on Julian day [jd]. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(rad(g)) + 0.020 * sin(rad(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = deg(atan2(cos(rad(e)) * sin(rad(l)), cos(rad(l)))) / 15.0
        val eqt = q / 15.0 - fixHour(ra)
        val decl = deg(asin(sin(rad(e)) * sin(rad(l))))
        return decl to eqt
    }

    private fun julian(y: Int, m: Int, d: Int): Double {
        var yy = y; var mm = m
        if (mm <= 2) { yy -= 1; mm += 12 }
        val a = floor(yy / 100.0); val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (yy + 4716)) + floor(30.6001 * (mm + 1)) + d + b - 1524.5
    }

    /**
     * The six times of [date] at [lat] / [lng], in minutes after midnight there ([tzHours] from UTC), or null for a time
     * that doesn't happen (far north in summer: then Fajr / Isha go by a seventh of the night, the usual rule).
     * [hanafi]: Asr when a shadow is twice its object (else once).
     */
    fun times(date: java.time.LocalDate, lat: Double, lng: Double, tzHours: Double, m: Method, hanafi: Boolean = false): List<Double?> {
        val jd = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15.0 * 24.0)
        fun midDay(t: Double) = fixHour(12 - sun(jd + t).second)
        fun angleTime(angle: Double, t: Double, before: Boolean): Double? {
            val decl = sun(jd + t).first
            val x = (-sin(rad(angle)) - sin(rad(decl)) * sin(rad(lat))) / (cos(rad(decl)) * cos(rad(lat)))
            if (x < -1 || x > 1) return null
            val h = deg(acos(x)) / 15.0
            return midDay(t) + if (before) -h else h
        }
        fun asr(t: Double): Double? {
            val decl = sun(jd + t).first
            val a = -deg(atan(1.0 / ((if (hanafi) 2.0 else 1.0) + tan(rad(abs(lat - decl))))))
            return angleTime(a, t, false)
        }
        // A first guess, then each time worked out once more from it (the sun moves a little in between).
        val g = doubleArrayOf(5.0, 6.0, 12.0, 13.0, 18.0, 18.0, 18.0).map { it / 24.0 }
        val fajr = angleTime(m.fajr, g[0], true)
        val rise = angleTime(0.833, g[1], true)
        val noon = midDay(g[2])
        val asr = asr(g[3])
        val set = angleTime(0.833, g[4], false)
        val maghrib = if (m.maghrib > 0) angleTime(m.maghrib, g[5], false) else set
        // (Umm al-Qura: Isha two hours after Maghrib in Ramadan, not one and a half. The Hijri calendar here is Umm al-Qura's.)
        val ramadan = m.key == "makkah" && runCatching { java.time.chrono.HijrahDate.from(date).get(java.time.temporal.ChronoField.MONTH_OF_YEAR) == 9 }.getOrDefault(false)
        val isha = if (m.ishaMin > 0) maghrib?.plus((if (ramadan) 120 else m.ishaMin) / 60.0) else angleTime(m.isha, g[6], false)
        // (No twilight angle that night, far from the equator: a seventh of the night after sunset / before sunrise.)
        val night = if (rise != null && set != null) fixHour(rise - set) else null
        val f = fajr ?: if (rise != null && night != null) rise - night / 7 else null
        val i = isha ?: if (set != null && night != null) set + night / 7 else null
        val zone = tzHours - lng / 15.0
        return listOf(f, rise, noon, asr, maghrib, i).mapIndexed { n, it -> it?.let { h -> fixHour(h + zone) * 60.0 + m.adj[n] } }
    }

    /** Today's times for the TV's own place and time zone, by the widget's options. */
    fun today(lat: Double, lng: Double, method: String, hanafi: Boolean, date: java.time.LocalDate = java.time.LocalDate.now(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): List<Double?> {
        val at = date.atTime(12, 0).atZone(zone.toZoneId()).toInstant().toEpochMilli()
        return times(date, lat, lng, zone.getOffset(at) / 3_600_000.0, method(method), hanafi)
    }

    /** "05:10" (or "5:10 AM" with a 12-hour clock). */
    fun clock(min: Double?, h24: Boolean): String {
        if (min == null) return "—"
        val t = Math.round(min).toInt().mod(24 * 60); val h = t / 60; val mm = t % 60
        return if (h24) "%02d:%02d".format(h, mm) else "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, mm, if (h < 12) "AM" else "PM")
    }
}
