package com.glasslauncher.tv.data

/**
 * Which of a title's sources is the best one for this TV (his ask 2026-12-15: to choose as Nuvio Legacy does; its way was read in
 * its public source, src/fontenota.c and src/streams.c). The resolution first, then within it the HDR this screen shows, the kind
 * of release, the bitrate and the sound. Nothing is made up: what a source doesn't say counts for nothing, and a name that can't
 * be true (a "REMUX" of 5 Mbit/s, a 4K blown up from less) counts as what it is. Before all that, what comes after everything
 * else: another episode's or film's file, one the person's service has to fetch first, one this screen can't show, a torrent,
 * one the line can't carry, and one dubbed into another language.
 */
internal object SourceRank {
    /** The person's rules (Settings → Accounts & profiles → Sources). [first]: "best", "small" (a smaller file, sooner there) or "addon" (the add-ons' own order). */
    class Rules(val quality: Int = 0, val maxGb: Int = 0, val hdr: String = "prefer", val noCam: Boolean = true, val p2p: Boolean = true, val first: String = "best",
        /** The sound's language ("": the title's own). */
        val tongue: String = "")
    /** What is looked for: a film ([name], [year]) or an episode, how long it runs (0: not known) and the language it was made in ("": not known). */
    class Title(val year: Int = 0, val season: Int = 0, val episode: Int = 0, val minutes: Int = 0, val name: String = "", val tongue: String = "")

    /**
     * What is said of a source. [says]: its words as badges ([SourceFacts.read]). [kbps]: what it needs (0: not known). [load]: 0 the
     * line carries it (or nothing is known), 1 it may pause now and then, 2 it is more than the line gives. [ready]: false, the
     * person's service doesn't have the file yet. [shown]: false, this screen or its decoders can't take it. [quality]: what it
     * counts as. [tongue]: 0 its sound is in the language asked for, as far as its name says, 1 it may be, 2 it is another one's.
     * [another]: its name is another episode's, or a film's of another year.
     */
    class Verdict(val says: Map<String, String>, val kbps: Int, val load: Int, val ready: Boolean, val shown: Boolean, val quality: Int, val tongue: Int, internal val points: Int, internal val another: Boolean) {
        /** [another], as the whole list has it ([sort]). */
        @Volatile var other = another; internal set
        /** One that Play may start by itself. */
        val plays get() = ready && !other
    }

    // (S01E06, S01E01-E10, 1x06; never 5.1x264.)
    private val EPISODE = Regex("(?i)(?<![a-z0-9])s(\\d{1,2})[ ._-]*e(\\d{1,3})(?:[ ._]*(?:-|~|e)[ ._-]*e?(\\d{1,3})(?![0-9a-z]))?")
    private val CROSS = Regex("(?i)(?<![a-z0-9.])(\\d{1,2})x(?!26[45])(\\d{2,3})(?![0-9])")
    private val SEASON = Regex("(?i)(?<![a-z0-9])(?:s(?:0[1-9]|[1-4]\\d)(?![a-z0-9])|(?:season|temporada|saison|staffel|stagione|сезон)[ .:_-]*\\d{1,2}(?!\\d))")
    private val YEAR = Regex("(?<![0-9])(?:19[2-9]\\d|20[0-4]\\d)(?![0-9pPiIxX]| ?[MmGgKk][Bbi])")
    /** ("[RD download]", "[TB⬇️]", "⏳", "uncached".) */
    private val FETCH = Regex("(?i)\\[[a-z]{2,4}[ +]*(?:download|⬇)|⏳|(?<![a-z])(?:un-?cached|not[ -]cached)(?![a-z])")
    /** (Megabits: with a capital B it is the speed of a download, in bytes.) */
    private val RATE = Regex("(?<![0-9.,])(\\d{1,3}(?:[.,]\\d{1,2})?) ?(?:[Mm]bps|[Mm]b/s|[Mm]bit)")
    private val UPSCALED = Regex("(?i)upscal")
    private val TEN_BIT = Regex("(?i)(?<![a-z0-9])(?:10[ ._-]?bits?|hi10p?|main10)(?![a-z0-9])")

    /** Another episode's file, or a film's of another year (or any episode's, for a film): an add-on goes by a number, and the number can be wrong. */
    internal fun another(text: String, t: Title): Boolean {
        val episodes = (EPISODE.findAll(text).map { m -> Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull() ?: 0) } +
            CROSS.findAll(text).map { m -> Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), 0) }).toList()
        if (t.episode > 0) return episodes.isNotEmpty() && episodes.none { (s, e, to) -> s == t.season && (e == t.episode || to > e && t.episode in e..to) }
        // (A film can have it in its own name: Open Season 2.)
        if (episodes.isNotEmpty() || SEASON.containsMatchIn(text) && !SEASON.containsMatchIn(t.name)) return true
        if (t.year <= 0) return false
        // (Only in a release's own name: a year elsewhere can be the day it was added. And a number of the film's own name ("1917") is no year.)
        val own = YEAR.findAll(t.name).map { it.value.toInt() }.toSet()
        val years = text.lines().filter { Search.qualityOf(it) > 0 || SourceFacts.isRelease(it) }.flatMap { l -> YEAR.findAll(l).map { it.value.toInt() } }
        return years.any { it !in own } && years.none { it in t.year - 1..t.year + 1 }
    }

    /** The sound's languages as releases and add-ons name them, each line its code and then its words and flags ("multi": several, not said which). */
    private val TONGUES = """
        multi multi dual
        en english eng 🇬🇧 🇺🇸
        fr french truefrench vff vfq vf2 fre 🇫🇷
        es spanish español castellano latino spa 🇪🇸 🇲🇽
        de german deutsch ger 🇩🇪
        it italian italiano ita 🇮🇹
        pt portuguese dublado brazilian 🇵🇹 🇧🇷
        ru russian rus 🇷🇺
        uk ukrainian ukr 🇺🇦
        pl polish pol lektor pldub 🇵🇱
        cs czech cze 🇨🇿
        hu hungarian magyar hun 🇭🇺
        ro romanian 🇷🇴
        nl dutch nederlands 🇳🇱
        sv swedish svenska swe 🇸🇪
        da danish 🇩🇰
        no norwegian 🇳🇴
        fi finnish 🇫🇮
        el greek 🇬🇷
        tr turkish türkçe tur 🇹🇷
        ar arabic ara 🇸🇦 🇦🇪 🇪🇬
        fa persian farsi 🇮🇷
        he hebrew heb 🇮🇱
        hi hindi hin 🇮🇳
        ta tamil tam
        te telugu
        ja japanese jpn jap 🇯🇵
        ko korean kor 🇰🇷
        zh chinese mandarin cantonese chi 🇨🇳 🇹🇼 🇭🇰
        th thai 🇹🇭
        vi vietnamese 🇻🇳
        id indonesian 🇮🇩
        ms malay 🇲🇾
    """.trim().lines().flatMap { l -> l.trim().split(' ').let { w -> w.drop(1).map { it to w[0] } } }.toMap()
    private val WORD = Regex("[\\x{1F1E6}-\\x{1F1FF}]{2}|[\\p{L}\\p{N}]+")
    private val SUBS = Regex("(?i)(?<![a-z])(?:multi|soft|hard|[em])?(?:sub(?:s|bed|titles?|titulos|titulado)?|[sꜱ]ᴜʙ[sꜱ]?)(?![a-z])")
    /**
     * The languages [text] names for the sound, and the ones it may be naming for it: from the word for subtitles on it is they that are named, and the one
     * right before that word can be either's (ITA ENG SUB ITA ENG). A word of the title itself ([name]) says nothing, once on a line that has the title (most of its
     * words: releases leave out The): The Italian Job, in Italian too.
     */
    internal fun tongues(text: String, name: String = ""): Pair<Set<String>, Set<String>> {
        val own = WORD.findAll(name.lowercase()).map { it.value }.toList(); val sure = HashSet<String>(); val maybe = HashSet<String>()
        for (l in text.lines()) {
            val subs = SUBS.find(l)?.range?.first ?: Int.MAX_VALUE; val words = WORD.findAll(l).map { it.value.lowercase() to it.range }.toList()
            val left = if (own.count { o -> words.any { it.first == o } } * 2 > own.size) own.toMutableList() else mutableListOf()
            for ((w, at) in words) if (at.first < subs && !left.remove(w)) (if (at.last + 2 < subs) sure else maybe).add(code(w) ?: continue)
        }
        return sure to maybe
    }
    private val CODES = TONGUES.values.toSet()
    /** (AIOStreams writes the sound's languages as codes in small capitals, which no release's name has.) */
    private fun code(word: String): String? {
        val plain = word.replace('ғ', 'ꜰ').map { c -> "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ".indexOf(c).let { if (it < 0) c else 'a' + it } }.joinToString("")
        return TONGUES[plain] ?: plain.takeIf { it != word && it in CODES }
    }
    /** [Verdict.tongue]. A release that names no language has the title's own. */
    internal fun tongue(text: String, r: Rules, t: Title): Int {
        val want = r.tongue.ifBlank { t.tongue }.ifBlank { return 0 }
        val (named, maybe) = tongues(text, t.name)
        return when { want in named || want == t.tongue && (named.isEmpty() || "multi" in named) -> 0; named.isEmpty() || "multi" in named || want in maybe -> 1; else -> 2 }
    }

    /** What a file of [bytes] for [minutes] needs, in kbit/s, else what its words say; 0 when neither is known, or it can't be true (the size of a whole season). */
    internal fun kbps(text: String, quality: Int, bytes: Long, minutes: Int): Int {
        val most = when { quality == 0 || quality >= 2160 -> 180_000; quality >= 1440 -> 100_000; quality >= 1080 -> 80_000; quality >= 720 -> 40_000; else -> 20_000 }
        val by = if (minutes > 0) bytes * 8 / (minutes * 60_000L) else 0L
        val said = RATE.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0L
        return (listOf(by, said).firstOrNull { it in 1..most } ?: 0L).toInt()
    }

    internal fun judge(x: Search.Source, r: Rules, tv: Search.Fit?, t: Title): Verdict {
        val says = SourceFacts.read(x.text, x.quality, x.bytes, x.cam, x.addonName, tv?.dv != false)
        val kbps = kbps(x.text, x.quality, x.bytes, t.minutes)
        // (Blown up from less, by its own words or by how little there is of it: it stands among the 1080p ones.)
        val quality = if (x.quality >= 2160 && (UPSCALED.containsMatchIn(x.text) || kbps in 1 until 5_000)) 1080 else x.quality
        val release = when (says["rel"]) {
            "CAM" -> -3000
            "REMUX" -> if (kbps in 1 until (if (x.quality >= 2160) 30_000 else 15_000)) 0 else 1000
            "BluRay" -> 550; "WEB-DL" -> 350; "WEB" -> 300; "WEBRip" -> 250; "HDTV" -> 100; "DVD" -> 50; else -> 0
        }
        val full = when { quality >= 2160 -> 16_000; quality >= 1440 -> 10_000; quality >= 1080 -> 6_000; quality >= 720 -> 3_000; else -> 1_500 }
        val rate = when { kbps >= full * 2 -> 300; kbps >= full * 14 / 10 -> 225; kbps >= full -> 150; kbps >= full * 7 / 10 -> 75; else -> 0 }
        val sound = says["audio"].orEmpty().let { a -> when { a.isEmpty() -> 0; listOf("Dolby Atmos", "DTS:X", "TrueHD", "DTS-HD MA").any(a::startsWith) -> 150; else -> 100 } }
        // (H.264 in 10 bits: no TV has a decoder for it.)
        val ten = if (!TEN_BIT.containsMatchIn(x.text)) 0 else if (says["codec"] == "H.264") -2500 else 50
        // (What isn't known is taken for what such a file usually needs.)
        val needs = if (kbps > 0) kbps else when { quality >= 2160 -> 25_000; quality >= 1440 -> 16_000; quality >= 1080 -> 8_000; quality >= 720 -> 4_000; else -> 0 }
        val hdr = if (tv?.hdr == false) 0 else when (says["hdr"]) { "Dolby Vision" -> 4; "HDR10+" -> if (tv?.hdr10p == false) 2 else 3; "HDR10", "HDR" -> 2; "HLG" -> 1; else -> 0 }
        return Verdict(says, kbps, if (tv == null || tv.optimal == 0 || needs <= tv.optimal) 0 else if (needs <= tv.most) 1 else 2, !FETCH.containsMatchIn(x.text), tv?.takes(x, t.name) != false, quality, tongue(x.text, r, t),
            release + rate + sound + ten + when (r.hdr) { "prefer" -> hdr * 1500; "avoid" -> if (says["hdr"] != null) -4000 else 0; else -> 0 }, another(x.text, t))
    }

    /** The sources that pass the [r]ules, the best one first (each is told what is said of it). What this TV ([tv]; null: not looked at) can't take comes after all it can. */
    fun sort(all: List<Search.Source>, r: Rules = Rules(), tv: Search.Fit? = null, t: Title = Title()): List<Search.Source> {
        val max = r.maxGb.toLong() shl 30
        fun wish(q: Int) = when {
            r.quality == 0 -> -q                        // any: the highest first
            q == r.quality -> Int.MIN_VALUE             // the one asked for
            q in 1 until r.quality -> r.quality - q     // below it: the nearest first
            q > r.quality -> 100_000 + q - r.quality    // above it: only after everything below
            else -> 1_000_000                           // not written
        }
        // (A quick start: a step of resolution is worth two and a half gigabytes.)
        fun quick(x: Search.Source, q: Int): Int {
            val step = if (q >= 2160) 3 else if (q >= 1080) 2 else if (q >= 720) 1 else 0
            val gb = if (x.bytes > 0) (x.bytes shr 30).toInt() else intArrayOf(1, 2, 4, 15)[step]
            return gb.coerceAtMost(10) * 4 - step * 10
        }
        val judged = all.withIndex().filter { (_, x) -> (!r.noCam || !x.cam) && (r.p2p || !x.p2p) && (max == 0L || x.bytes == 0L || x.bytes <= max) }
            .map { (i, x) -> Triple(i, x, x.verdict ?: judge(x, r, tv, t).also { x.verdict = it }) }
        // (Every one of them another episode's: their episodes are counted another way (anime), and the add-on knows which was meant.)
        val counted = t.episode > 0 && judged.all { it.third.another }
        judged.forEach { (_, _, v) -> v.other = v.another && !counted }
        return judged.sortedWith(compareBy({ (_, _, v) -> v.other }, { (_, _, v) -> !v.ready }, { (_, _, v) -> !v.shown }, { (_, x, _) -> x.p2p }, { (_, _, v) -> v.load }, { (_, _, v) -> if (v.load > 0) v.kbps else 0 },
                { (_, _, v) -> if (r.first == "addon") 0 else v.tongue },
                { (_, _, v) -> if (r.first == "addon" || r.first == "small" && r.quality == 0) 0 else wish(v.quality) }, { (_, x, v) -> if (r.first == "small") quick(x, v.quality) else 0 },
                { (_, _, v) -> if (r.first == "addon") 0 else -v.points }, { it.first }))
            .map { it.second }
    }
}
