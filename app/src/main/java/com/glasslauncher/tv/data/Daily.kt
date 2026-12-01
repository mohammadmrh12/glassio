package com.glasslauncher.tv.data

import org.json.JSONObject

/**
 * The daily card's words (#72): a verse of the Quran, a hadith, or a quote, a new one each day, read from the web.
 * - The Quran: alquran.cloud (the Arabic text, and a translation in Glassio's language when it isn't Arabic).
 * - Hadith: the open hadith collections of fawazahmed0/hadith-api, through jsDelivr (An-Nawawi's Forty and the
 *   Forty Qudsi, short enough for a card; in the language when that collection has it, else English).
 * - A quote: ZenQuotes' quote of the day (English only; ZenQuotes asks to be named, and is).
 * Kept for the day (an answer of another day is never shown as today's).
 */
object Daily {
    class Words(val text: String, val translation: String, val from: String, val kind: String, val day: String)
    val KINDS = listOf("verse" to "A verse of the Quran", "hadith" to "A hadith", "quote" to "A quote", "mix" to "One after another, by day")

    private val kept = java.util.concurrent.ConcurrentHashMap<String, Words>()

    /** Which kind [kind] stands for today ("mix": verse, hadith, quote in turn). */
    fun today(kind: String): String = if (kind != "mix") kind else listOf("verse", "hadith", "quote")[(java.time.LocalDate.now().toEpochDay() % 3).toInt()]

    private val QURAN = mapOf("en" to "en.sahih", "fr" to "fr.hamidullah", "es" to "es.cortes", "de" to "de.aburida", "tr" to "tr.diyanet",
        "ru" to "ru.kuliev", "fa" to "fa.makarem", "it" to "it.piccardo", "pt" to "pt.elhayek")
    private val HADITH_LANG = mapOf("ar" to "ara", "en" to "eng", "fr" to "fra", "tr" to "tur", "ru" to "rus")

    /** Today's words of [kind] in [lang] (off the main thread), or null when the source didn't answer. */
    /** [skip]: how many times *Next* was pressed today (EB's ask, #73: change between quotes). */
    fun load(http: Http, kind0: String, lang: String, skip: Int = 0): Words? {
        val kind = today(kind0)
        val day = java.time.LocalDate.now().toString()
        val key = "$kind|$lang|$day|$skip"
        kept[key]?.let { return it }
        val n = java.time.LocalDate.now().toEpochDay() + skip * 37L
        val w = runCatching {
            when (kind) {
                "verse" -> {
                    // A verse picked by the date; a long one (over 260 letters) gives way to the next, so it fits a card.
                    val tr = QURAN[lang]
                    var found: Words? = null
                    for (step in 0 until 8) {
                        val ayah = (((n * 7919 + step * 31) % 6236 + 6236) % 6236 + 1).toInt()
                        val eds = listOfNotNull("quran-uthmani", tr).joinToString(",")
                        val d = http.json("https://api.alquran.cloud/v1/ayah/$ayah/editions/$eds", 7 * 24 * 3600_000L).getJSONArray("data")
                        val ar = d.getJSONObject(0)
                        // (A surah's first verse comes with the Bismillah before it (not 1 and 9): left out, it isn't the verse.)
                        val raw = ar.getString("text").trim()
                        val text = if (ar.optInt("numberInSurah") == 1 && ar.getJSONObject("surah").optInt("number") !in setOf(1, 9) && raw.startsWith("بِسْمِ"))
                            raw.split(' ').drop(4).joinToString(" ").trim().ifBlank { raw } else raw
                        if (text.length > 260 && step < 7) continue
                        val s = ar.getJSONObject("surah")
                        val name = if (lang == "ar") s.optString("name") else s.optString("englishName")
                        found = Words(text, if (tr != null && d.length() > 1) d.getJSONObject(1).getString("text").trim() else "", "$name · ${ar.optInt("numberInSurah")}", "verse", day)
                        break
                    }
                    found
                }
                "hadith" -> {
                    val book = if (n % 2 == 0L) "nawawi" else "qudsi"
                    val count = if (book == "nawawi") 42 else 40
                    val num = (n % count + 1).toInt()
                    val code = HADITH_LANG[lang] ?: "eng"
                    fun one(ed: String) = http.json("https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions/$ed-$book/$num.min.json", 30 * 24 * 3600_000L)
                    val j = runCatching { one(code) }.getOrElse { one("eng") }
                    val h = j.getJSONArray("hadiths").getJSONObject(0)
                    val title = j.optJSONObject("metadata")?.optString("name").orEmpty().ifBlank { if (book == "nawawi") "An-Nawawi's Forty" else "Forty Hadith Qudsi" }
                    // (In Arabic too when the language isn't Arabic: the Arabic text first, the translation under it.)
                    val ar = if (code != "ara") runCatching { one("ara").getJSONArray("hadiths").getJSONObject(0).getString("text").trim() }.getOrDefault("") else ""
                    if (ar.isNotBlank()) Words(ar, h.getString("text").trim(), "$title · $num", "hadith", day)
                    else Words(h.getString("text").trim(), "", "$title · $num", "hadith", day)
                }
                else -> {
                    // (Kept only since midnight: one read last night is yesterday's quote.)
                    val since = java.time.Duration.between(java.time.LocalDate.now().atStartOfDay(), java.time.LocalDateTime.now()).toMillis()
                    // (The next ones from ZenQuotes' list of fifty, kept a day.)
                    val a = if (skip == 0) http.jsonArray("https://zenquotes.io/api/today", since.coerceAtMost(6 * 3600_000L)).getJSONObject(0)
                        else http.jsonArray("https://zenquotes.io/api/quotes", 24 * 3600_000L).let { l -> l.getJSONObject((skip - 1).mod(l.length())) }
                    Words(a.getString("q").trim(), "", a.optString("a") + " · ZenQuotes.io", "quote", day)
                }
            }
        }.onFailure { Glog.w("Daily words ($kind) didn't come (${it.javaClass.simpleName})") }.getOrNull()
        return w?.also { kept[key] = it }
    }
}
