package com.glasslauncher.tv.data

/**
 * The News widget's headlines (EB, #73): Google News' RSS feeds (no key), in Glassio's language and the TV's country,
 * for the whole news or one topic; or any RSS / Atom feed of the person's own. Only the language, the country and the
 * topic go out (or the feed's own address). Kept 15 minutes.
 */
object News {
    class Item(val title: String, val source: String, val at: Long)
    val TOPICS = listOf("top" to "Top stories", "WORLD" to "World", "NATION" to "Your country", "BUSINESS" to "Business",
        "TECHNOLOGY" to "Technology", "ENTERTAINMENT" to "Entertainment", "SPORTS" to "Sports", "SCIENCE" to "Science", "HEALTH" to "Health")

    /** The feed's address for [topic] (or the person's own [feed]). */
    fun url(topic: String, feed: String, lang: String, country: String): String {
        if (feed.isNotBlank()) return feed.trim()
        val l = lang.ifBlank { "en" }; val c = country.ifBlank { "US" }.uppercase()
        val q = "hl=$l-$c&gl=$c&ceid=$c:$l"
        return if (topic == "top") "https://news.google.com/rss?$q" else "https://news.google.com/rss/headlines/section/topic/$topic?$q"
    }

    /** The headlines (off the main thread), newest first, or null when the feed didn't answer. */
    fun load(http: Http, url: String): List<Item>? = runCatching {
        val xml = http.text(url, 15 * 60_000L, accept = "application/rss+xml, application/atom+xml, application/xml;q=0.9, */*;q=0.8")
        parse(xml)
    }.onFailure { Glog.w("News didn't come (${it.javaClass.simpleName})") }.getOrNull()

    /** RSS `<item>` or Atom `<entry>`: title, source, date. Google News writes "Headline - Source": the source is cut off. */
    fun parse(xml: String): List<Item> {
        val p = android.util.Xml.newPullParser()
        p.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(java.io.StringReader(xml))
        val out = ArrayList<Item>()
        var inItem = false; var title = ""; var source = ""; var date = ""; var tag = ""
        while (p.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> { tag = p.name
                    if (tag == "item" || tag == "entry") { inItem = true; title = ""; source = ""; date = "" } }
                org.xmlpull.v1.XmlPullParser.TEXT -> if (inItem) when (tag) {
                    "title" -> title += p.text
                    "source" -> source += p.text
                    "pubDate", "published", "updated" -> if (date.isBlank()) date = p.text.trim()
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if ((p.name == "item" || p.name == "entry") && inItem) {
                        inItem = false
                        var t = title.trim().replace(Regex("\\s+"), " ")
                        val src = source.trim()
                        if (src.isNotBlank() && t.endsWith(" - $src")) t = t.removeSuffix(" - $src")
                        if (t.isNotBlank()) out += Item(t, src, time(date))
                        if (out.size >= 40) break
                    }
                    tag = ""
                }
            }
        }
        return out
    }

    private fun time(s: String): Long = runCatching { java.time.ZonedDateTime.parse(s, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        .recoverCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrDefault(0L)
}
