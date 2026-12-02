package com.glasslauncher.tv.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.text.withStyle

fun clockText(is24h: Boolean): String =
    SimpleDateFormat(if (is24h) "HH:mm" else "h:mm a", Locale.US).format(Date())

/**
 * The time with its AM / PM smaller than the hours (his ask: on the screensaver they were as big as the digits), [k] of the
 * time's size, on the same line. A 24-hour time is as it is.
 */
fun clockAnnotated(t: String, k: Float = 0.45f): androidx.compose.ui.text.AnnotatedString {
    val i = t.indexOf(" AM").takeIf { it >= 0 } ?: t.indexOf(" PM")
    if (i < 0) return androidx.compose.ui.text.AnnotatedString(t)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(t.substring(0, i))
        withStyle(androidx.compose.ui.text.SpanStyle(fontSize = androidx.compose.ui.unit.TextUnit(k, androidx.compose.ui.unit.TextUnitType.Em))) { append(t.substring(i)) }
    }
}
