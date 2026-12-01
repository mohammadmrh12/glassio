package com.glasslauncher.tv.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Stocks widget's prices (#73): Yahoo Finance's chart answers (no key; not an official service, it may change),
 * a symbol at a time, today's points every 15 minutes, kept two minutes. Only the symbols go out.
 */
object Stocks {
    class Quote(val symbol: String, val name: String, val price: Double, val prev: Double, val points: List<Double>, val currency: String) {
        val change get() = price - prev
        val pct get() = if (prev != 0.0) change / prev * 100 else 0.0
        val up get() = change >= 0
    }
    private val kept = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Quote>>()

    /** "aapl, msft , 2222.sr" → ["AAPL", "MSFT", "2222.SR"] (at most eight). */
    fun symbols(s: String) = s.split(',', ' ', ';').map { it.trim().uppercase() }.filter { it.matches(Regex("[A-Z0-9.^=\\-]{1,15}")) }.distinct().take(8)

    /** [sym]'s quote (off the main thread), or null when Yahoo didn't answer or doesn't know it. */
    fun quote(sym: String): Quote? {
        kept[sym]?.takeIf { System.currentTimeMillis() - it.first < 55_000 }?.let { return it.second }
        return runCatching {
            val c = URL("https://query1.finance.yahoo.com/v8/finance/chart/" + java.net.URLEncoder.encode(sym, "UTF-8") + "?range=1d&interval=15m").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 10000
            // (Yahoo answers 429 to a client that doesn't say it is a browser.)
            c.setRequestProperty("User-Agent", "Mozilla/5.0")
            val body = try { if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}"); c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
            val r = JSONObject(body).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
            val m = r.getJSONObject("meta")
            val closes = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
            val pts = if (closes == null) emptyList() else (0 until closes.length()).mapNotNull { i -> closes.optDouble(i).takeIf { !it.isNaN() } }
            val price = m.optDouble("regularMarketPrice").takeIf { !it.isNaN() } ?: pts.lastOrNull() ?: throw IllegalStateException("no price")
            val prev = m.optDouble("chartPreviousClose").takeIf { !it.isNaN() } ?: m.optDouble("previousClose")
            Quote(sym, m.optString("shortName").ifBlank { m.optString("longName") }.ifBlank { sym }, price, if (prev.isNaN()) price else prev, pts, m.optString("currency"))
        }.onFailure { Glog.w("Stocks: $sym didn't come (${it.javaClass.simpleName})") }.getOrNull()?.also { kept[sym] = System.currentTimeMillis() to it }
    }
}
