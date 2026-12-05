package com.glasslauncher.tv.data

/**
 * The Wi-Fi widget's QR code for guests (EB, #73): the text a phone's camera reads to join a network
 * (WIFI:T:WPA;S:name;P:password;;). Glassio can't read the TV's own Wi-Fi password (no app can), so the person types
 * it once; it is the TV's own setting, never synced, a secret in backups, never in a report or the log.
 */
object WifiQr {
    /** [sec]: "WPA" (WPA, WPA2 and WPA3 alike), "WEP" or "nopass" (an open network). Null: nothing to show yet. */
    fun text(name: String, pass: String, sec: String): String? {
        if (name.isBlank()) return null
        return when {
            sec == "nopass" -> "WIFI:T:nopass;S:${esc(name)};;"
            pass.isBlank() -> null
            else -> "WIFI:T:${if (sec == "WEP") "WEP" else "WPA"};S:${esc(name)};P:${esc(pass)};;"
        }
    }
    /** The format's own marks inside a name or a password get a backslash. */
    private fun esc(s: String) = buildString { for (c in s) { if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') append('\\'); append(c) } }
}
