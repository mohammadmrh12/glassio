package com.glasslauncher.tv.data

/** No Gemini in the Play build: every helper answers nothing, and [on] is false so nothing shows. */
object AiMore {
    fun on(st: Settings) = false
    fun init(app: android.content.Context) {}
    fun describes(q: String) = false
    fun searchTitles(http: Http, st: Settings, q: String): List<HeroItem>? = null
    fun picks(http: Http, st: Settings, seeds: List<String>): List<HeroItem>? = null
    fun recap(st: Settings, name: String, year: String, sub: String): String? = null
    fun about(st: Settings, name: String, year: String, series: Boolean, known: String): String? = null
    fun songAbout(st: Settings, title: String, artist: String, words: String): String? = null
    fun matchLine(st: Settings, m: Matches.Match, league: String): String? = null
    fun health(st: Settings, facts: String): String? = null
    val why: String? = null
    suspend fun work(app: com.glasslauncher.tv.GlassApp, words: String, lookOnly: Boolean, history: List<Pair<String, String>>): com.glasslauncher.tv.ui.AskUi.Outcome =
        com.glasslauncher.tv.ui.AskUi.Outcome("", emptyList(), false, null, false)
    fun undoLast(app: com.glasslauncher.tv.GlassApp) = false
    fun qaPlan(app: com.glasslauncher.tv.GlassApp, words: String) = ""
}
