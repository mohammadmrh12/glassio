package com.glasslauncher.tv.data

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf

/**
 * Every launcher option lives here. Reads touch a Compose state counter, so any composable that
 * reads a property recomposes automatically when a setter bumps it.
 */
val MENU_KEYS = listOf("library", "search", "sliders", "phone", "gear", "wifi", "bluetooth", "theme", "camera", "saver", "background", "recents", "inputs", "trailer", "profile", "sleep", "widgets", "vpn", "clean", "ask", "apps", "ha")
/** The menu's order on a new TV, and its pages' rows (as [Settings.menuRowOrder] keeps them): the owner's own. */
val MENU_DEFAULT = listOf("sliders", "search", "ask", "library", "camera", "recents", "wifi", "clean", "profile", "theme", "saver", "background", "sleep", "trailer", "bluetooth", "inputs", "phone", "vpn", "gear", "widgets")
private const val MENU_ROWS = "themes\tColour|Same colours everywhere|Colour strength|Opening an app|Colour on focus|Selected icon|Floating icons|Dock from edge to edge|Dock size|Corners|Glass blur|Glass refraction|Selected icon's glow|Icon zoom|Carousel buttons|Carousel shade|Island look|Clock at the top|Bold text\n" +
    "saver\tStarts after|Videos|One player|Clock style|24-hour clock|Date|Weather|Place name|Island look|Lyrics on it|▼ on the screensaver|Video sound|Your music|Preview now"
val MENU_NAMES = mapOf("library" to "Library", "ha" to "Home", "sliders" to "Glassio settings", "gear" to "Android settings", "wifi" to "Wi-Fi", "bluetooth" to "Bluetooth",
    "theme" to "Themes", "camera" to "Camera", "saver" to "Screensaver", "background" to "Background", "recents" to "Recent apps", "inputs" to "Inputs", "trailer" to "Trailer", "search" to "Search", "profile" to "Profile", "phone" to "Manage from phone", "sleep" to "Sleep timer", "widgets" to "Widgets", "vpn" to "VPN", "clean" to "Clean and speed up", "apps" to "All apps") +
    (if (Store.PLAY) emptyMap() else mapOf("ask" to "Ask Glassio"))

/** The doorbell pop-up's ready-made words, title to message. (Other languages: [Settings.doorbellWords].) */
val DOORBELL_WORDS = mapOf("ar" to ("الباب الأمامي" to "يوجد شخص عند الباب"), "en" to ("Front Door" to "Someone is at the door"))

class Settings(private val ctx: Context) {
    // The TV's own settings are kept once, a profile's in that profile's file (see Profiles). For the profile that
    // was in use before profiles existed both are the same file, as it always was.
    private val dev = ctx.getSharedPreferences("glass", Context.MODE_PRIVATE)
    private val own = Profiles.prefs(ctx, "glass")
    private val split = own !== dev
    private fun sp(k: String): android.content.SharedPreferences = if (split && !Profiles.isDevice(k)) own else dev
    private val rev = mutableIntStateOf(0)

    /** Goes up with every setting written (read in composition: what depends on "any setting" is worked out again). */
    val changes: Int get() = rev.intValue
    private fun touch() { rev.intValue = rev.intValue + 1 }
    /** Test only: every stored value (am start --ez dump_prefs true → logcat GlassPrefs). */
    fun dumpAll(): Map<String, *> = if (!split) dev.all else dev.all.filterKeys { Profiles.isDevice(it) } + own.all.filterKeys { !Profiles.isDevice(it) }

    // Settings → Changed: what a row reads, and what it would show at its defaults. Only on the thread that asks
    // (the probe), so nothing else ever reads a default for a value that was set.
    @Volatile private var probe: Thread? = null
    private var probeDefaults = false
    private var probeReads: MutableSet<String>? = null
    private var probeLists: MutableSet<String>? = null
    private fun probed(k: String): Boolean {
        val p = probe ?: return false
        if (p !== Thread.currentThread()) return false
        probeReads?.add(k)
        return probeDefaults
    }
    /** [block]'s result and the keys it read; with [defaults], as if no setting had ever been changed. */
    fun <T> probe(defaults: Boolean, block: () -> T): Triple<T, Set<String>, Set<String>> {
        val reads = HashSet<String>(); val lists = HashSet<String>()
        probe = Thread.currentThread(); probeDefaults = defaults; probeReads = reads; probeLists = lists
        try { return Triple(block(), reads, lists) } finally { probe = null; probeDefaults = false; probeReads = null; probeLists = null }
    }
    /** Every saved setting [pick] accepts (each from the file it belongs to), plain values only: a theme code's content. */
    fun savedOf(pick: (String) -> Boolean): Map<String, Any> {
        val out = HashMap<String, Any>()
        for (p in listOf(dev, own).distinct()) for ((k, v) in p.all) if (v != null && pick(k) && sp(k) === p && (v is Boolean || v is Int || v is Float || v is String)) out[k] = v
        return out
    }
    /** Of [keys], the ones set on this TV (or profile): what "back to default" removes. */
    fun setKeys(keys: Collection<String>): List<String> = keys.filter { sp(it).contains(it) }

    // What each setting is when nothing was saved, noted as it is read: a theme code leaves out a saved value that is
    // only the default again (half of a look's saved settings are), which is what keeps the code short.
    private val defaults = java.util.concurrent.ConcurrentHashMap<String, Any>()
    /** [k]'s default, once it was read in this run; null: not known (yet). */
    fun defaultOf(k: String): Any? = defaults[k]

    /** Which defaults this profile began with: 1 those of before 6.3 ([OldDefaults]), 2 today's. */
    private val from = "defaultsFrom"
    val fromBefore: Boolean get() = sp(from).getInt(from, 2) == 1
    private fun kept(k: String): Any? = if (fromBefore) OldDefaults.ALL[k] else null
    /**
     * A TV that had Glassio before 6.3 keeps what it had: what was never set there is written as it was, so an update
     * changes nothing on its screen. Once for each profile (and for an older backup put back), before anything else reads a setting.
     */
    fun keepBefore() {
        if (sp(from).contains(from)) return
        val had = dev.getBoolean("setupDone", dev.all.size > 8)
        if (had) {
            val put = HashMap(OldDefaults.missing(dumpAll().keys))
            // (These two went by other things then.)
            if ("widgetsMotion" in put && (lean || perfMode == "performance")) put["widgetsMotion"] = "selected"
            if ("homeLong" in put && b("homeRecents", false)) put["homeLong"] = "recents"
            write(put)
            Glog.i("Defaults: ${put.size} settings never set here stay as they were")
        }
        sp(from).edit().putInt(from, if (had) 1 else 2).apply()
    }
    // (A value of another kind where a switch belongs, from a code or a file made elsewhere: the default, and the
    // wrong value is taken out, never a crash at every start.)
    private fun b(k: String, d: Boolean): Boolean { rev.intValue; defaults.putIfAbsent(k, d); if (probed(k)) return kept(k) as? Boolean ?: d; val p = sp(k)
        return try { p.getBoolean(k, d) } catch (e: ClassCastException) { p.edit().remove(k).apply(); d } }
    // (A number kept as the other kind of number, a whole 1 where 1.0 belongs: read as it is and written back in its
    // own kind, never a crash. A theme code's first version lost the ".0" of whole numbers and Glassio closed at the
    // next read: seen on the Streamer.)
    private fun i(k: String, d: Int): Int { rev.intValue; defaults.putIfAbsent(k, d); if (probed(k)) return kept(k) as? Int ?: d; val p = sp(k)
        return try { p.getInt(k, d) } catch (e: ClassCastException) { ((p.all[k] as? Number)?.toInt() ?: d).also { p.edit().putInt(k, it).apply() } } }
    private fun f(k: String, d: Float): Float { rev.intValue; defaults.putIfAbsent(k, d); if (probed(k)) return kept(k) as? Float ?: d; val p = sp(k)
        return try { p.getFloat(k, d) } catch (e: ClassCastException) { ((p.all[k] as? Number)?.toFloat() ?: d).also { p.edit().putFloat(k, it).apply() } } }
    // A value saved as another type (a list of one number set from a computer was stored as a number) is read as
    // text instead of crashing.
    private fun s(k: String, d: String): String { rev.intValue; defaults.putIfAbsent(k, d); if (probed(k)) return kept(k) as? String ?: d; val sp = sp(k); return runCatching { sp.getString(k, d) ?: d }.getOrElse { sp.all[k]?.toString() ?: d } }
    // A value written again unchanged changes nothing: every write redraws whatever read any setting (it bumps [rev]),
    // and some were written over and over with the same value.
    private fun putB(k: String, v: Boolean) { val sp = sp(k); if (sp.contains(k) && sp.getBoolean(k, !v) == v) return; noteOld(sp, k); sp.edit().putBoolean(k, v).apply(); wrote(k) }
    private fun putI(k: String, v: Int) { val sp = sp(k); if (sp.contains(k) && runCatching { sp.getInt(k, v - 1) }.getOrNull() == v) return; noteOld(sp, k); sp.edit().putInt(k, v).apply(); wrote(k) }
    private fun putF(k: String, v: Float) { val sp = sp(k); if (sp.contains(k) && runCatching { sp.getFloat(k, v - 1f) }.getOrNull() == v) return; noteOld(sp, k); sp.edit().putFloat(k, v).apply(); wrote(k) }
    private fun putS(k: String, v: String) { val sp = sp(k); if (sp.contains(k) && runCatching { sp.getString(k, null) }.getOrNull() == v) return; noteOld(sp, k); sp.edit().putString(k, v).apply(); wrote(k) }
    /** What [k] held before this write, for safe mode's undo (Health): "b:", "i:", "f:", "s:" and the value, "" unset. */
    private fun noteOld(sp: android.content.SharedPreferences, k: String) {
        // (Only what safe mode would undo: the rest (rows remembered, the widgets' list…) filled the short list.)
        if (!Health.undoable(k)) return
        val o = if (!sp.contains(k)) "" else when (val v = sp.all[k]) { is Boolean -> "b:$v"; is Int -> "i:$v"; is Float -> "f:$v"; is Long -> "i:$v"; null -> ""; else -> "s:$v" }
        Health.noteChange(k, o)
    }
    /** [k]'s stored form as [noteOld] writes it ("b:true", "i:3", "f:0.5", "s:…"; "" when not set): for a rule's undo. */
    fun rawOf(k: String): String {
        val sp = sp(k)
        if (!sp.contains(k)) return ""
        return when (val v = sp.all[k]) { is Boolean -> "b:$v"; is Int -> "i:$v"; is Float -> "f:$v"; is Long -> "i:$v"; null -> ""; else -> "s:$v" }
    }
    /** Writes [k] from a rule's value (a switch, a whole number, a number, words), as its own kind. */
    fun writeTyped(k: String, v: Any) {
        when (v) {
            is Boolean -> putB(k, v)
            is Int -> putI(k, v)
            is Long -> putI(k, v.toInt())
            is Double -> if (v == Math.floor(v) && sp(k).all[k] is Int) putI(k, v.toInt()) else putF(k, v.toFloat())
            is Float -> putF(k, v)
            else -> putS(k, v.toString())
        }
    }
    /** Puts [k] back to a stored form noted by [noteOld] ("" removes it: its default again). */
    fun restoreRaw(k: String, old: String) {
        val sp = sp(k)
        val e = sp.edit()
        when {
            old.isEmpty() -> e.remove(k)
            old.startsWith("b:") -> e.putBoolean(k, old.drop(2).toBoolean())
            old.startsWith("i:") -> e.putInt(k, old.drop(2).toIntOrNull() ?: return)
            old.startsWith("f:") -> e.putFloat(k, old.drop(2).toFloatOrNull() ?: return)
            old.startsWith("s:") -> e.putString(k, old.drop(2))
            else -> return
        }
        e.apply(); wrote(k)
    }
    /** The last settings written (QA: dump_focus shows them, to find writes that redraw the screen). */
    val recentWrites = java.util.concurrent.ConcurrentLinkedDeque<String>()
    private fun wrote(k: String) {
        recentWrites.addFirst("$k@${android.os.SystemClock.uptimeMillis() % 100000}")
        while (recentWrites.size > 12) recentWrites.pollLast()
        touch()
    }
    // Lists parsed once per stored value (read again for every slide and every title on screen, the long ones —
    // artwork picks, likes, the dock — were split and trimmed on the main thread each time: ~10% of its time while
    // the carousel moved).
    private val parsed = java.util.concurrent.ConcurrentHashMap<String, Pair<String, List<String>>>()
    private fun list(k: String, d: String = ""): List<String> {
        if (probe === Thread.currentThread()) probeLists?.add(k)
        val raw = s(k, d)
        parsed[k]?.let { if (it.first == raw) return it.second }
        val l = raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        parsed[k] = raw to l
        return l
    }
    private val picks = java.util.concurrent.atomic.AtomicReference<Pair<List<String>, Map<String, String>>?>(null)
    private fun putList(k: String, v: List<String>) = putS(k, v.joinToString("\n"))

    /**
     * Settings → Sync: the main TV's values written in one go (and the ones it doesn't have back to their default), then
     * every screen redraws with them. Main thread.
     */
    fun applyRemote(put: Map<String, Any>, remove: Set<String>) {
        // (A look that carries the settings of before the one colour and not the colour itself, from a sync with an
        // older Glassio: this TV's own colour goes, so the merge below makes it again from what came.)
        write(put, if ("skinColor" !in put && put.keys.any { it in OldDefaults.COLOUR }) remove + "skinColor" else remove)
        // (A look from before the one colour, from a sync with an older Glassio or an old theme code: made from what came.)
        mergeColours()
        com.glasslauncher.tv.ui.Glow.amount = glowSize
        I18n.lang = langNow
        touch()
    }
    private fun write(put: Map<String, Any>, remove: Set<String> = emptySet()) {
        // (Each value into the file it belongs to: the TV's, or the profile's.)
        val eds = HashMap<android.content.SharedPreferences, android.content.SharedPreferences.Editor>()
        fun ed(k: String) = sp(k).let { p -> eds.getOrPut(p) { p.edit() } }
        remove.forEach { ed(it).remove(it) }
        @Suppress("UNCHECKED_CAST")
        put.forEach { (k, v) -> val ed = ed(k); when (v) { is Boolean -> ed.putBoolean(k, v); is Int -> ed.putInt(k, v); is Long -> ed.putLong(k, v)
            is Float -> ed.putFloat(k, v); is String -> ed.putString(k, v); is Set<*> -> ed.putStringSet(k, v as Set<String>) } }
        eds.values.forEach { it.apply() }
    }

    // ---- Hero / carousel
    var heroAutoplay: Boolean get() = b("heroAutoplay", true); set(v) = putB("heroAutoplay", v)
    /** Where slides change on their own: "always", or "carousel" (only while the carousel itself is selected: a weak TV
     *  then draws nothing while you sit on the dock). */
    var heroAutoplayWhere: String get() = s("heroAutoplayWhere", "always"); set(v) = putS("heroAutoplayWhere", v)
    /** The Home button shows the carousel's first title again (as always); off: the title it was on stays (his ask). */
    var homeFirstSlide: Boolean get() = b("homeFirstSlide", false); set(v) = putB("homeFirstSlide", v)
    /** auto | performance | balanced | quality | custom */
    var perfMode: String get() = s("perfMode", "auto"); set(v) = putS("perfMode", v)

    /**
     * What this TV can carry, from its memory and GPU: 2 GB / GLES 2 boxes get "performance",
     * ~4 GB boxes (Google TV Streamer, Shield) "balanced", bigger ones "quality".
     */
    fun deviceTier(): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val gb = mi.totalMem / (1024.0 * 1024 * 1024)
        val gles = am.deviceConfigurationInfo.reqGlEsVersion
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            am.isLowRamDevice || gb < 2.6 || gles < 0x30000 || android.os.Build.VERSION.SDK_INT < 33 -> "performance"
            gb < 5.0 || cores < 6 -> "balanced"
            else -> "quality"
        }
    }
    /**
     * The light ways of doing things (slower island bars, the music page's blur and a title's trailer only when needed,
     * pictures let go a minute after Glassio is left, Hue every 2 s): the smallest memory tier (Performance), and Lite,
     * which keeps the look as it is (resolution, glass, pictures, animations) and only keeps less ready and works less.
     */
    val lean: Boolean get() = memTier == 0 || perfMode == "lite"
    /**
     * What moves in the widgets (game previews, the weather's sky, a clock's seconds, the music's bars): "all", "selected"
     * (only the widget selected; the rest stand still: nothing lost, his ask) or "off". Saved: the person's; else by
     * the performance: Performance and Lite, a small TV → "selected".
     */
    var widgetsMotion: String get() = s("widgetsMotion", "selected"); set(v) = putS("widgetsMotion", v)
    /** The tier Auto picked, for display. */
    val autoTier: String by lazy { deviceTier() }
    /** What this TV is, in a few words (memory, Android, cores, graphics). */
    val tvKind: String by lazy {
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val gb = Math.round(mi.totalMem / (1024.0 * 1024 * 1024) * 2) / 2.0
            val gles = am.deviceConfigurationInfo.reqGlEsVersion
            val g = gb.toString().removeSuffix(".0")
            listOf(android.os.Build.MODEL, "$g GB", "Android ${android.os.Build.VERSION.RELEASE}",
                "${Runtime.getRuntime().availableProcessors()} cores", "OpenGL ES ${gles shr 16}.${gles and 0xffff}").joinToString(" · ")
        }.getOrDefault(android.os.Build.MODEL)
    }
    /**
     * The performance settings changed by hand while a mode is in use: the mode leaves them as they are (only that
     * setting is your own; the mode goes on choosing the rest). Was: any change made the whole mode Custom.
     */
    var perfOwn: Set<String> get() = list("perfOwn").toSet(); set(v) = putList("perfOwn", v.sorted())
    /** [key] set by hand (see [perfOwn]). */
    fun ownPerf(key: String) { if (perfMode != "custom" && key !in perfOwn) perfOwn = perfOwn + key }
    /** The keys a mode sets. */
    val PERF_KEYS = listOf("imageQuality", "prefetchDepth", "transitionMs", "refraction", "heroGallery", "galleryShots", "glassRes", "pageScale",
        "slideAnim", "memTier", "saverQuality", "cacheMb", "heroAutoplayWhere")
    /** Recommended for this TV: Auto, every performance setting back to what Auto picks here (your own ones too). */
    fun recommendedMode() {
        perfOwn = emptySet()
        PERF_KEYS.forEach { k -> sp(k).edit().remove(k).apply() }
        PERF_KEYS.forEach { wrote(it) }
        applyMode("auto")
    }

    /** The page picture is prepared at this fraction of the screen size (2/3 in Performance: 2.25× less memory and drawing). */
    var pageScale: Float get() = f("pageScale", 1f); set(v) = putF("pageScale", if (v < 0.9f) 0.667f else 1f)
    /** 0 small, 1 medium, 2 large memory caches (pictures kept ready); set by the mode. */
    var memTier: Int get() = i("memTier", 2); set(v) = putI("memTier", v.coerceIn(0, 2))

    /** Glass copies of the backdrop: 480 px (light, default) or 720 px (crisper glass, more memory). */
    var glassRes: Int get() = i("glassRes", 720); set(v) = putI("glassRes", if (v >= 720) 720 else 480)

    /** Which picture a title uses: main | second | best (highest resolution) | addon (the add-on's own). */
    var artChoice: String get() = s("artChoice", "main"); set(v) = putS("artChoice", v)
    /** Per-title picture picked with a long press on the carousel: "key\turl" lines. */
    fun artPick(key: String): String? {
        val l = list("artPicks")
        val c = picks.get()?.takeIf { it.first === l } ?: (l to l.associate { it.substringBefore('\t') to it.substringAfter('\t') }).also { picks.set(it) }
        return c.second[key]
    }
    fun setArtPick(key: String, url: String?) {
        val rest = list("artPicks").filterNot { it.startsWith("$key\t") }
        putList("artPicks", if (url == null) rest else (rest + "$key\t$url").takeLast(300))
    }
    fun clearArtPicks() = putList("artPicks", emptyList())
    /** Titles hidden from the carousel (hold OK on Play → Hide): "key\tname" lines, newest last. */
    fun hiddenTitles(): List<Pair<String, String>> = list("hiddenTitles").map { it.substringBefore('\t') to it.substringAfter('\t', "") }
    private val hiddenSet = java.util.concurrent.atomic.AtomicReference<Pair<List<String>, Set<String>>?>(null)
    /** The hidden keys, parsed once per stored value. */
    fun hiddenKeys(): Set<String> {
        val l = list("hiddenTitles")
        return (hiddenSet.get()?.takeIf { it.first === l } ?: (l to l.map { it.substringBefore('\t') }.toSet()).also { hiddenSet.set(it) }).second
    }
    fun setHidden(key: String, name: String, on: Boolean) {
        val rest = list("hiddenTitles").filterNot { it.substringBefore('\t') == key }
        putList("hiddenTitles", if (on) (rest + "$key\t${name.replace('\t', ' ').replace('\n', ' ')}").takeLast(1000) else rest)
    }
    fun clearHidden() = putList("hiddenTitles", emptyList())
    /** Library, likes and Continue Watching kept the same on every connected account (Connections → Sync). */
    var syncAll: Boolean get() = b("syncAll", false); set(v) = putB("syncAll", v)
    /** Likes already on an account ("trakt", "simkl"), so they're sent once. */
    fun likeSent(acc: String, key: String): Boolean = list("likeSent_$acc").contains(key)
    fun setLikeSent(acc: String, key: String, on: Boolean) {
        val rest = list("likeSent_$acc").filterNot { it == key }
        putList("likeSent_$acc", if (on) (rest + key).takeLast(3000) else rest)
    }
    /** All liked keys. */
    fun likedKeys(): List<String> = list("likes")
    /** Titles you liked (hold OK on Play → Like): their keys. */
    fun liked(key: String): Boolean = list("likes").contains(key)
    fun setLiked(key: String, on: Boolean) {
        val rest = list("likes").filterNot { it == key }
        putList("likes", if (on) (rest + key).takeLast(2000) else rest)
    }
    /** Titles marked as watched by hand (a title's menu → Watched): their keys, newest last. No account is told. */
    private val watchedSet = java.util.concurrent.atomic.AtomicReference<Pair<List<String>, Set<String>>?>(null)
    /** The marked keys, parsed once per stored value (the same Set while nothing changed: the Library's posters read it). */
    fun watchedKeys(): Set<String> {
        val l = list("watched")
        return (watchedSet.get()?.takeIf { it.first === l } ?: (l to l.toSet()).also { watchedSet.set(it) }).second
    }
    fun watched(key: String): Boolean = key in watchedKeys()
    fun setWatched(key: String, on: Boolean) {
        val rest = list("watched").filterNot { it == key }
        putList("watched", if (on) (rest + key).takeLast(3000) else rest)
    }
    /** The same for a title as the search knows it (TMDB's number): by its name then, with the year when both have one. */
    fun watched(item: HeroItem): Boolean = watched(item.key) || item.id.startsWith("tmdb:") && watchedNames.any { sameName(it, item) }
    private fun sameName(line: String, item: HeroItem): Boolean {
        val y = line.substringAfter('\t'); val mine = item.year.take(4)
        return line.substringBefore('\t') == Search.nameKey(item.type, item.name) && sameYear(y, mine)
    }
    /** (A year apart too: TMDB gives a film's first showing, Cinemeta often its release.) */
    internal fun sameYear(a: String, b: String): Boolean { val x = a.toIntOrNull() ?: return true; val y = b.toIntOrNull() ?: return true; return x - y in -1..1 }
    fun setWatchedName(item: HeroItem, on: Boolean) {
        val rest = watchedNames.filterNot { sameName(it, item) }
        watchedNames = if (on) rest + (Search.nameKey(item.type, item.name) + "\t" + item.year.take(4)) else rest
    }
    /** What each account did when a title was marked (JSON, [Seen]), "" for nothing. */
    fun watchedSent(key: String): String = list("watchedSent").firstOrNull { it.startsWith("$key\t") }?.substringAfter('\t').orEmpty()
    fun setWatchedSent(key: String, v: String) { val rest = list("watchedSent").filterNot { it.startsWith("$key\t") }; putList("watchedSent", if (v.isEmpty()) rest else (rest + "$key\t$v").takeLast(3000)) }
    /** The marked titles by kind and name (Search.nameKey): the search knows a title by TMDB's number, the lists by IMDb's. */
    var watchedNames: List<String> get() = list("watchedNames"); set(v) = putList("watchedNames", v.takeLast(3000))
    /** Watched is told to the accounts signed in too. */
    var watchedEverywhere: Boolean get() = b("watchedEverywhere", true); set(v) = putB("watchedEverywhere", v)
    /** The Library leaves out the titles marked as watched (Continue Watching shows what is in progress all the same). */
    var libraryHideWatched: Boolean get() = b("libraryHideWatched", true); set(v) = putB("libraryHideWatched", v)
    /** max = original pictures (4K source, sharpest) | high = 1280 px pictures (faster, lighter) */
    var imageQuality: String get() = s("imageQuality", "max"); set(v) = putS("imageQuality", v)
    /** How many slides ahead are prepared (pictures, logos, glass). */
    var prefetchDepth: Int get() = i("prefetchDepth", 8); set(v) = putI("prefetchDepth", v.coerceIn(1, 8))

    fun applyMode(m: String) {
        // Auto: a weak TV gets the light preset; any other keeps the defaults (made on a 4 GB Google TV Streamer).
        val tier = if (m == "auto") deviceTier().takeIf { it == "performance" } else m
        // (The ones you set by hand stay yours.)
        val own = perfOwn
        // (A setting a rule for this TV holds stays as the rule set it: RemoteRules.held.)
        val held = RemoteRules.held(ctx)
        fun set(k: String, put: () -> Unit) { if (k !in own && k !in held) put() }
        when (tier) {
            // Performance: pictures at 1280 px and drawn at 2/3 resolution, no rim refraction (no GPU effects at
            // all), a plain crossfade, small caches and slides that change on their own only on the carousel: for
            // 2 GB TVs and older graphics chips.
            "performance" -> { set("imageQuality") { imageQuality = "high" }; set("prefetchDepth") { prefetchDepth = 2 }; set("transitionMs") { transitionMs = 300 }
                set("refraction") { refraction = 0 }; set("heroGallery") { heroGallery = false }; set("glassRes") { glassRes = 480 }
                set("pageScale") { pageScale = 0.667f }; set("slideAnim") { slideAnim = "fade" }; set("memTier") { memTier = 0 }
                set("saverQuality") { saverQuality = "1080-H264" }; set("cacheMb") { cacheMb = 1024 }; set("heroAutoplayWhere") { heroAutoplayWhere = "carousel" } }
            "balanced" -> { set("imageQuality") { imageQuality = "high" }; set("prefetchDepth") { prefetchDepth = 3 }; set("transitionMs") { transitionMs = 450 }
                set("refraction") { refraction = 6 }; set("heroGallery") { heroGallery = true }; set("galleryShots") { galleryShots = 2 }; set("glassRes") { glassRes = 480 }
                set("pageScale") { pageScale = 1f }; set("memTier") { memTier = 1 }; set("heroAutoplayWhere") { heroAutoplayWhere = "always" } }
            // Lite: the same look (pictures, resolution, glass, animations untouched), less kept ready and less work:
            // two slides prepared ahead, the middle caches, slides that change on their own only on the carousel, the
            // screensaver's video in 1080p, and the light ways of [lean].
            "lite" -> { set("prefetchDepth") { prefetchDepth = 2 }; set("memTier") { memTier = 1 }; set("heroAutoplayWhere") { heroAutoplayWhere = "carousel" }
                set("saverQuality") { saverQuality = "1080-H264" } }
            "quality" -> { set("imageQuality") { imageQuality = "max" }; set("prefetchDepth") { prefetchDepth = 6 }; set("transitionMs") { transitionMs = 700 }
                set("refraction") { refraction = 14 }; set("heroGallery") { heroGallery = true }; set("galleryShots") { galleryShots = 3 }; set("glassRes") { glassRes = 720 }
                set("pageScale") { pageScale = 1f }; set("memTier") { memTier = 2 }; set("heroAutoplayWhere") { heroAutoplayWhere = "always" } }
            // Auto on a TV that isn't weak keeps the defaults: the slides change on their own everywhere again.
            null -> set("heroAutoplayWhere") { heroAutoplayWhere = "always" }
        }
        perfMode = m
    }

    /** Apple TV style: each title shows a few of its backdrops before the carousel moves on. */
    var heroGallery: Boolean get() = b("heroGallery", true); set(v) = putB("heroGallery", v)
    var galleryShots: Int get() = i("galleryShots", 3); set(v) = putI("galleryShots", v.coerceIn(2, 6))
    var heroIntervalSec: Int get() = i("heroIntervalSec", 9); set(v) = putI("heroIntervalSec", v.coerceIn(3, 60))
    /** logo | text | hidden */
    var titleMode: String get() = s("titleMode", "logo"); set(v) = putS("titleMode", v)
    var titleScale: Float get() = f("titleScale", 0.8f); set(v) = putF("titleScale", v.coerceIn(0.5f, 2.2f))
    var showMeta: Boolean get() = b("showMeta", true); set(v) = putB("showMeta", v)
    var showGenres: Boolean get() = b("showGenres", true); set(v) = putB("showGenres", v)
    var showSynopsis: Boolean get() = b("showSynopsis", true); set(v) = putB("showSynopsis", v)
    /** Synopsis appears only while the carousel is selected. */
    var synopsisOnFocus: Boolean get() = b("synopsisOnFocus", true); set(v) = putB("synopsisOnFocus", v)
    /** Back on the home screen starts the screensaver (like Apple TV). */
    var backSaver: Boolean get() = b("backSaver", true); set(v) = putB("backSaver", v)
    var synopsisScale: Float get() = f("synopsisScale", 1.1f); set(v) = putF("synopsisScale", v.coerceIn(0.6f, 2.0f))
    var synopsisLines: Int get() = i("synopsisLines", 5); set(v) = putI("synopsisLines", v.coerceIn(1, 8))
    /** window (dots on a pill) | liquid (liquid-glass drops, no pill) | progress | hidden */
    var dotsMode: String get() = s("dotsMode", "hidden"); set(v) = putS("dotsMode", v)
    /** apple (Apple TV: the new picture opens up from the side with parallax) | slide (push) | fade */
    var slideAnim: String get() = s("slideAnim", "apple"); set(v) = putS("slideAnim", v)
    // ---- Your own background
    /** carousel (each title's backdrop) | image | video */
    var bgMode: String get() = s("bgMode", "carousel"); set(v) = putS("bgMode", v)
    /** A link or a file path. */
    var bgImage: String get() = s("bgImage", ""); set(v) = putS("bgImage", v)
    var bgVideo: String get() = s("bgVideo", ""); set(v) = putS("bgVideo", v)

    // ---- Menu (from the settings button) and Library
    /** auto (opens when you go up to the settings button) | manual (OK on it) | off (it opens Settings) */
    var menuMode: String get() = s("menuMode", "auto"); set(v) = putS("menuMode", v)
    var menuClock: Boolean get() = b("menuClock", true); set(v) = putB("menuClock", v)
    var menuDate: Boolean get() = b("menuDate", true); set(v) = putB("menuDate", v)
    var menuWeather: Boolean get() = b("menuWeather", true); set(v) = putB("menuWeather", v)
    var menuCity: Boolean get() = b("menuCity", true); set(v) = putB("menuCity", v)
    /** A line at the top of the menu: the next prayer and the time to it (a Reddit ask), by the prayer widget's options. */
    var menuPrayer: Boolean get() = b("menuPrayer", false); set(v) = putB("menuPrayer", v)
    var menuLibrary: Boolean get() = b("menuLibrary", false); set(v) = putB("menuLibrary", v)
    /** The menu's rows in your order (keys: library, sliders, gear, wifi, theme, camera, saver, background). */
    var menuOrder: List<String>
        get() = (if (sp("menuOrder").contains("menuOrder")) list("menuOrder") else MENU_DEFAULT).filter { it in MENU_KEYS }.let { it + MENU_KEYS.filter { k -> k !in it } }
        set(v) = putList("menuOrder", v)
    /**
     * The side menu's pages in the order chosen by holding OK on a row and moving it: one line per page,
     * "page<TAB>row|row|…" (rows by their English names). Rows not named go where they would be anyway.
     */
    /** Widgets (#56): the board's widgets, one line each (see Widgets.kt); a first board until saved. */
    var widgets: List<String> get() = list("widgets"); set(v) = putList("widgets", v)
    val widgetsSaved: Boolean get() = sp("widgets").contains("widgets")
    /** The widgets' board, its dock icon and its menu row: on by default (his ask, 5.2.2 → next). */
    var widgetsOn: Boolean get() = b("widgetsOn", true); set(v) = putB("widgetsOn", v)
    /** *Widget home*: the board is the home screen itself, always (his ask: "lock the home on the widgets"). */
    var widgetsHomeMode: Boolean get() = b("widgetsHomeMode", false); set(v) = putB("widgetsHomeMode", v)
    var widgetsDock: Boolean get() = b("widgetsDock", true); set(v) = putB("widgetsDock", v)
    var menuWidgets: Boolean get() = b("menuWidgets", true); set(v) = putB("menuWidgets", v)
    /** The widgets' size on the board: 1 standard, 0.82 smaller (default), 0.68 smallest; more fit when smaller. */
    var widgetsScale: Float get() = f("widgetsScale", 0.68f); set(v) = putF("widgetsScale", v.coerceIn(0.6f, 1f))
    /** The row above the dock's own size (also over other apps and on the screensaver); until set, the board's (his ask: one size for both before). */
    var widgetsRowScale: Float get() = if (sp("widgetsRowScale").contains("widgetsRowScale")) f("widgetsRowScale", 0.82f) else widgetsScale; set(v) = putF("widgetsRowScale", v.coerceIn(0.6f, 1f))
    /** How much larger the widgets' small writing is: standard 1, larger 1.25 (default), largest 1.45. */
    /** The widgets' writing solid (Medium at least, its grey lines brighter) with a light shadow under it (his ask). */
    // (Was: the GitHub build counted itself once a day.)
    // (Taken out, his ask 2026-12-05: nothing counts the TVs any more; the key stays, never read as on.)
    var usageCount: Boolean get() = false; set(v) = putB("usageCount", v)
    var widgetsSolid: Boolean get() = b("widgetsSolid", true); set(v) = putB("widgetsSolid", v)
    /** ▼ on the screensaver brings up the widgets' row (to use, on the theme's glass) instead of the cameras. */
    var saverDownWidgets: Boolean get() = b("saverDownWidgets", true); set(v) = putB("saverDownWidgets", v)
    var widgetsText: Float get() = f("widgetsText", 1.25f); set(v) = putF("widgetsText", v.coerceIn(1f, 1.6f))
    /** How dark the page is behind the board (0.4-0.9). */
    /**
     * *Loop this video* (his ask, #55): the looped video (its id, else its link). Kept until it is turned off from its
     * option: ◀ ▶ visit other videos, and the looped one comes back when another ends and when Glassio comes back.
     */
    var videoLoop: String get() = s("videoLoop", ""); set(v) = putS("videoLoop", v)
    var widgetsDim: Float get() = f("widgetsDim", 0.9f); set(v) = putF("widgetsDim", v.coerceIn(0.3f, 0.95f))
    /** The board's picture of your own (sent from the phone) in place of the wallpaper, and whether it is blurred. */
    var widgetsBg: Boolean get() = b("widgetsBg", false); set(v) = putB("widgetsBg", v)
    var widgetsBgBlur: Boolean get() = b("widgetsBgBlur", true); set(v) = putB("widgetsBgBlur", v)
    /** The look of every widget that has none of its own (Widgets.LOOKS' keys). */
    var widgetsLook: String get() = s("widgetsLook", "dark"); set(v) = putS("widgetsLook", v)
    /** The board's colour (a TileColors name; "" = the look's own colour): its headings, bars and the "In the colour" plates. */
    var widgetsColor: String get() = s("widgetsColor", "gold"); set(v) = putS("widgetsColor", v)
    /** The board's head shown only once ▲ reaches it, hidden again on the cards (his ask: the default). */
    var widgetsHeadAuto: Boolean get() = b("widgetsHeadAuto", true); set(v) = putB("widgetsHeadAuto", v)
    /** Reports of problems Glassio finds by itself (no crash): "ask" (each time, with Always and Never), "always", "never". The TV's. */
    // (Problems found without a crash are never sent any more: his ask 2026-12-05. They stay in Health's page and the log.)
    var autoReports: String get() = "never"; set(v) = putS("autoReports", v)
    /** GitHub build: Glassio adjusts its own performance settings in Auto or Lite when moves are slow (Health). */
    var selfTune: Boolean get() = b("selfTune", true); set(v) = putB("selfTune", v)
    /** How an app opens from Glassio (LaunchFx): like the carousel's slide by default (his choice). */
    var launchFx: String get() = s("launchFx", "slide"); set(v) = putS("launchFx", v)
    var launchFxMs: Int get() = i("launchFxMs", 450); set(v) = putI("launchFxMs", v.coerceIn(200, 1000))
    var menuRowOrder: List<String> get() = list("menuRowOrder", MENU_ROWS); set(v) = putList("menuRowOrder", v)
    var menuAndroid: Boolean get() = b("menuAndroid", true); set(v) = putB("menuAndroid", v)
    var menuWifi: Boolean get() = b("menuWifi", false); set(v) = putB("menuWifi", v)
    /** Bluetooth in the menu: the TV's Bluetooth settings (remotes, headphones, speakers). */
    var menuBluetooth: Boolean get() = b("menuBluetooth", false); set(v) = putB("menuBluetooth", v)
    /** "Recent apps" in the menu: the app switcher (like holding Home). */
    var menuRecents: Boolean get() = b("menuRecents", false); set(v) = putB("menuRecents", v)
    /** Recent apps through ADB when the TV allows it (exact list); off: the apps Glassio saw on screen, no ADB. */
    var recentsAdb: Boolean get() = b("recentsAdb", true); set(v) = putB("recentsAdb", v)
    // ---- Music (Settings → Music)
    /** Music on: Glassio follows what any music app plays (needs its notification listener, switched on over ADB). */
    var musicOn: Boolean get() = b("musicOn", true); set(v) = putB("musicOn", v)

    // ---- Hue Sync (Philips Hue lights in the colours of what's on screen)
    var hueOn: Boolean get() = b("hueOn", false); set(v) = putB("hueOn", v)
    var hueIp: String get() = s("hueIp", ""); set(v) = putS("hueIp", v)
    var hueUser: String get() = s("hueUser", ""); set(v) = putS("hueUser", v)
    /** The bridge's certificate as first seen ("address pin", see Hue.pinVerdict). Empty: learnt at the next request. */
    var huePin: String get() = s("huePin", ""); set(v) = putS("huePin", v)
    /** Rooms and zones (group ids) whose lights follow the screen. */
    var hueGroups: List<String> get() = list("hueGroups"); set(v) = putList("hueGroups", v)
    /** Single lights (light ids) that follow the screen. */
    var hueLights: List<String> get() = list("hueLights"); set(v) = putList("hueLights", v)
    /** Where the colours come from: "backdrop" (what fills the screen), "poster", "logo". */
    var hueSource: String get() = s("hueSource", "backdrop"); set(v) = putS("hueSource", v)
    /** Videos (your video background, trailers) followed live. */
    var hueVideo: Boolean get() = b("hueVideo", true); set(v) = putB("hueVideo", v)
    var hueVideoSec: Int get() = i("hueVideoSec", 1); set(v) = putI("hueVideoSec", v.coerceIn(0, 10))
    /** A different colour of the picture for each light (true) or the main colour on all. */
    var hueSpread: Boolean get() = b("hueSpread", true); set(v) = putB("hueSpread", v)
    /** 0 Subtle, 1 Natural, 2 Vivid, 3 Maximum. */
    var hueIntensity: Int get() = i("hueIntensity", 1); set(v) = putI("hueIntensity", v.coerceIn(0, 3))
    /** Brightness, % of full. */
    var hueBri: Int get() = i("hueBri", 70); set(v) = putI("hueBri", v.coerceIn(5, 100))
    /** Darker pictures make the lights dimmer. */
    var hueFollowBri: Boolean get() = b("hueFollowBri", false); set(v) = putB("hueFollowBri", v)
    /** How long a change of colour takes. */
    var hueSpeedMs: Int get() = i("hueSpeedMs", 400); set(v) = putI("hueSpeedMs", v.coerceIn(0, 10_000))
    /** Each light's part of the screen ("id:zone,…"; not listed = automatic). */
    var hueZones: String get() = s("hueZones", ""); set(v) = putS("hueZones", v)
    /** How lights of other makes take their colour ("id:hs|xy,…"; not listed = hue and saturation). */
    var hueMethods: String get() = s("hueMethods", ""); set(v) = putS("hueMethods", v)
    /** On the screensaver too (its videos). */
    var hueSaver: Boolean get() = b("hueSaver", true); set(v) = putB("hueSaver", v)
    /** The lights take the glow's colour of the selected app in the dock / poster in the Library. */
    var hueApps: Boolean get() = b("hueApps", false); set(v) = putB("hueApps", v)
    var huePosters: Boolean get() = b("huePosters", false); set(v) = putB("huePosters", v)
    /** How bright the lights are with a selected app's / poster's colour (their own setting, not the screen's). */
    var hueAppsBri: Int get() = i("hueAppsBri", 70); set(v) = putI("hueAppsBri", v.coerceIn(5, 100))
    var huePostersBri: Int get() = i("huePostersBri", 70); set(v) = putI("huePostersBri", v.coerceIn(5, 100))
    /** Opening an app or a film: "restore" (as they were), "dim", "off", "keep". */
    var hueLeave: String get() = s("hueLeave", "restore"); set(v) = putS("hueLeave", v)
    /** The TV turning off: "restore", "off", "keep". */
    var hueOff: String get() = s("hueOff", "restore"); set(v) = putS("hueOff", v)
    /** ▶ in the menu turns it into the player. */
    var musicMenu: Boolean get() = b("musicMenu", true); set(v) = putB("musicMenu", v)
    /** A Music icon in the dock (opens the menu's player). */
    var musicDock: Boolean get() = b("musicDock", true); set(v) = putB("musicDock", v)
    /** Music mode: while a song plays, the home screen's background becomes the player (whatever background you chose). */
    var musicMode: Boolean get() = b("musicMode", false); set(v) = putB("musicMode", v)
    var musicStageScale: Float get() = f("musicStageScale", 0.9f); set(v) = putF("musicStageScale", v.coerceIn(0.7f, 1.4f))
    /** theme | white | black: the player's buttons (the other way round when selected). */
    var musicButtons: String get() = s("musicButtons", "theme"); set(v) = putS("musicButtons", v)
    /**
     * The player page's background over your own background: "auto" (yours with see-through glass, else the artwork),
     * "art" (the song's artwork, blurred) or "own" (yours stays).
     */
    var musicPageBg: String get() = s("musicPageBg", "auto"); set(v) = putS("musicPageBg", v)
    /** The player page keeps your own background (a video, a picture) instead of the artwork. */
    val musicKeepsOwnBg: Boolean get() = bgMode != "carousel" &&
        (musicPageBg == "own" || (musicPageBg == "auto" && videoGlass == "clear" && (bgMode == "video" || bgMode == "aerial")))
    /** The island on the screensaver while music plays. */
    var musicIsland: Boolean get() = b("musicIsland", true); set(v) = putB("musicIsland", v)
    var islandStyle: String get() = s("islandStyle", "theme"); set(v) = putS("islandStyle", v)
    /** Joined to the top of the screen (like a MacBook's notch) instead of floating below it. */
    var islandAttached: Boolean get() = b("islandAttached", false); set(v) = putB("islandAttached", v)
    var islandScale: Float get() = f("islandScale", 0.7f); set(v) = putF("islandScale", v.coerceIn(0.3f, 1.8f))
    var islandOffset: Float get() = f("islandOffset", 0f); set(v) = putF("islandOffset", v.coerceIn(0f, 120f))
    var islandArt: Boolean get() = b("islandArt", true); set(v) = putB("islandArt", v)
    var islandTitle: Boolean get() = b("islandTitle", true); set(v) = putB("islandTitle", v)
    var islandProgress: Boolean get() = b("islandProgress", true); set(v) = putB("islandProgress", v)
    /** art | white: the colour of the island's bars. */
    var islandBars: String get() = s("islandBars", "art"); set(v) = putS("islandBars", v)
    /** "Inputs" in the menu: the TV's HDMI inputs and what is plugged into them. */
    var menuInputs: Boolean get() = b("menuInputs", false); set(v) = putB("menuInputs", v)
    /** The inputs as icons in the dock too (moved, hidden and given icons like apps). */
    var inputsDock: Boolean get() = b("inputsDock", true); set(v) = putB("inputsDock", v)
    var menuThemes: Boolean get() = b("menuThemes", true); set(v) = putB("menuThemes", v)
    var menuBackground: Boolean get() = b("menuBackground", true); set(v) = putB("menuBackground", v)
    /** The menu's Profile row (shown when the Nuvio account has more than one profile). */
    var menuProfile: Boolean get() = b("menuProfile", true); set(v) = putB("menuProfile", v)
    /** The menu greets the profile in use by name ("Hello, …") next to its picture. */
    var menuHello: Boolean get() = b("menuHello", true); set(v) = putB("menuHello", v)
    /** Size of the menu (0.8 – 1.3). */
    var menuScale: Float get() = f("menuScale", 1f); set(v) = putF("menuScale", v.coerceIn(0.8f, 1.3f))
    /** The TV's numbers under the weather in the menu. */
    var menuSys: Boolean get() = b("menuSys", true); set(v) = putB("menuSys", v)
    var sysIp: Boolean get() = b("sysIp", false); set(v) = putB("sysIp", v)
    var sysCpu: Boolean get() = b("sysCpu", false); set(v) = putB("sysCpu", v)
    var sysGpu: Boolean get() = b("sysGpu", false); set(v) = putB("sysGpu", v)
    var sysRam: Boolean get() = b("sysRam", false); set(v) = putB("sysRam", v)
    var sysStorage: Boolean get() = b("sysStorage", false); set(v) = putB("sysStorage", v)
    /** The network the TV is on (the Wi-Fi's name, or Ethernet). */
    var sysNet: Boolean get() = b("sysNet", false); set(v) = putB("sysNet", v)
    /** The Bluetooth devices connected, the remote left out (needs TV access). */
    var sysBt: Boolean get() = b("sysBt", false); set(v) = putB("sysBt", v)
    /** The VPN on or off, and the country the TV is seen from. */
    var sysVpn: Boolean get() = b("sysVpn", false); set(v) = putB("sysVpn", v)
    /** The VPN app the menu's VPN row switches ("": the only one installed). The TV's. */
    var vpnApp: String get() = s("vpnApp", ""); set(v) = putS("vpnApp", v)
    /** Cameras, one per line: "Name|rtsp://…" (RTSP, HLS or a plain video link). */
    var cameras: List<String> get() = list("cameras"); set(v) = putList("cameras", v)
    var menuCamera: Boolean get() = b("menuCamera", false); set(v) = putB("menuCamera", v)
    var menuTrailer: Boolean get() = !Store.PLAY && b("menuTrailer", false); set(v) = putB("menuTrailer", v)
    var menuSaver: Boolean get() = b("menuSaver", true); set(v) = putB("menuSaver", v)
    /** Look of the menu: same choices as the dock (set by Themes). */
    var menuStyle: String get() = s("menuStyle", "water_still"); set(v) = putS("menuStyle", v)
    /** The + button next to Play (save to Library). */
    var heroPlus: Boolean get() = b("heroPlus", true); set(v) = putB("heroPlus", v)
    /** The round three-dots button before Next in the carousel: the title's menu (the apps it opens in, sources, trailer, about). */
    var heroMoreBtn: Boolean get() = b("heroMoreBtn", true); set(v) = putB("heroMoreBtn", v)
    /** The carousel buttons' plates: "dark" (the Apple TV app's) or "theme" (the icons' plate style). */
    var heroButtonLook: String get() = s("heroButtonLook", "dark"); set(v) = putS("heroButtonLook", v)
    var libraryTrakt: Boolean get() = b("libraryTrakt", true); set(v) = putB("libraryTrakt", v)
    /** The Nuvio account's Library (Nuvio Legacy, official Nuvio and forks that sync with the account). */
    var libraryNuvio: Boolean get() = b("libraryNuvio", true); set(v) = putB("libraryNuvio", v)
    /** Catalogs also come from the add-ons installed on the Nuvio account (merged with the TV's own, never twice). */
    var catalogsNuvio: Boolean get() = b("catalogsNuvio", true); set(v) = putB("catalogsNuvio", v)
    /** The + button also saves to the Nuvio account's Library. */
    var libraryToNuvio: Boolean get() = b("libraryToNuvio", true); set(v) = putB("libraryToNuvio", v)
    var libraryToTrakt: Boolean get() = b("libraryToTrakt", true); set(v) = putB("libraryToTrakt", v)
    var libraryTitles: Boolean get() = b("libraryTitles", false); set(v) = putB("libraryTitles", v)
    /** bow (black on white) | amoled | liquid | clear | water_still | water */
    var theme: String get() = s("theme", "water_still"); set(v) = putS("theme", v)

    /** One choice for the dock, the icons and the menu (Settings keep their own look). Black ones keep the dock clear (matte). */
    fun applyTheme(t: String) {
        when (t) {
            "bow" -> { dockStyle = "clear"; tileStyle = "bow"; menuStyle = "bow" }
            "amoled" -> { dockStyle = "clear"; tileStyle = "amoled"; menuStyle = "amoled" }
            else -> { dockStyle = t; tileStyle = t; menuStyle = t }
        }
        theme = t
    }

    /** Buttons under the title: apple (Play + round Next, like Apple TV) | play (Play only, when selected) | hidden */
    var heroButtons: String get() = s("heroButtons", "play"); set(v) = putS("heroButtons", v)
    /** The carousel's writing: "compact" (as it always was) or "comfortable" (a larger logo, one line of facts, the synopsis, the cast with their pictures, the services it is on). */
    var heroLayout: String get() = s("heroLayout", "comfortable"); set(v) = putS("heroLayout", v)
    var heroCast: Boolean get() = b("heroCast", true); set(v) = putB("heroCast", v)
    /** Under a title in the carousel, what its best source is, as badges (resolution, HDR, release, size, the add-on):
     *  looked for by itself while the title shows ([BestSource]). The Play build asks no add-on for sources. */
    var srcBadges: Boolean get() = !Store.PLAY && b("srcBadges", true); set(v) = putB("srcBadges", v)
    /** Which of them (res, hdr, rel, audio, codec, size, addon), their look and corners (Badges.kt), and their size in percent. */
    var badgeKinds: Set<String> get() = s("badgeKinds", "res,hdr,rel,size").split(',').toSet(); set(v) = putS("badgeKinds", v.filter { it.isNotBlank() }.joinToString(","))
    /** Where they stand: "facts" (under the title's line of facts), "play" (last, right above Play) or "services" (beside *Available on*; Compact: beside the year and the platform). */
    var badgePlace: String get() = s("badgePlace", "services"); set(v) = putS("badgePlace", v)
    var badgeStyle: String get() = s("badgeStyle", if (Store.PLAY) "outline" else BadgePack.GLOW_BAR); set(v) = putS("badgeStyle", v)
    var badgeCorners: String get() = s("badgeCorners", "round"); set(v) = putS("badgeCorners", v)
    var badgeSize: Int get() = i("badgeSize", 100); set(v) = putI("badgeSize", v.coerceIn(80, 150))
    /** Details on the Library's posters: "off", "line" (the genre, year and rating in one line) or "scores" (IMDb's, Rotten Tomatoes' and Metacritic's side by side). */
    var posterInfo: String get() = s("posterInfo", "off"); set(v) = putS("posterInfo", v)
    /** Each badge and each score by itself (Badges.kt: the kinds as above; whose scores: imdb, rt, mc, trakt, tmdb). The Play build asks no add-on for sources. */
    var posterKinds: Set<String> get() = if (Store.PLAY) emptySet() else s("posterKinds", "hdr").split(',').toSet(); set(v) = putS("posterKinds", v.filter { it.isNotBlank() }.joinToString(","))
    var posterScores: Set<String> get() = s("posterScores", "imdb,rt,mc,trakt,tmdb").split(',').toSet(); set(v) = putS("posterScores", v.filter { it.isNotBlank() }.joinToString(","))
    var posterRating: Boolean get() = b("posterRating", true); set(v) = putB("posterRating", v)
    var posterYear: Boolean get() = b("posterYear", false); set(v) = putB("posterYear", v)
    var posterGenre: Boolean get() = b("posterGenre", false); set(v) = putB("posterGenre", v)
    var posterBadgeStyle: String get() = s("posterBadgeStyle", "clear"); set(v) = putS("posterBadgeStyle", v)
    /** The writing over a poster's bottom (the line, the scores' numbers): "white", or "grey" (softer and heavier, as the lines some add-ons draw into their posters). */
    var posterInk: String get() = s("posterInk", "white"); set(v) = putS("posterInk", v)
    var posterBadgeSize: Int get() = i("posterBadgeSize", 80); set(v) = putI("posterBadgeSize", v.coerceIn(80, 150))
    /** The tick on the Library's posters and cards of the titles marked watched. */
    var posterWatched: Boolean get() = b("posterWatched", true); set(v) = putB("posterWatched", v)
    var heroServices: Boolean get() = b("heroServices", true); set(v) = putB("heroServices", v)
    // The Comfortable layout's own choices, in the order they stand on screen (as the wallpaper plugin he showed has them).
    /** What stands over the picture: "full" (logo, facts, synopsis, cast, services), "logo" (the logo alone), "backdrop" (nothing but the buttons). */
    var comfyStyle: String get() = s("comfyStyle", "full"); set(v) = putS("comfyStyle", v)
    /** Where the writing stands: tl / cl / bl / tr / cr / br, or "rotate" (each title in another of them). */
    var comfyPos: String get() = s("comfyPos", "tl"); set(v) = putS("comfyPos", v)
    var comfyRating: Boolean get() = b("comfyRating", true); set(v) = putB("comfyRating", v)
    /** More scores beside TMDB's: IMDb's (from Cinemeta, no key) and Trakt's. */
    /** (Not in the Play build, his decision 2026-12-12: IMDb's data is for non-commercial use.) */
    var comfyImdb: Boolean get() = !Store.PLAY && b("comfyImdb", true); set(v) = putB("comfyImdb", v)
    var comfyTrakt: Boolean get() = b("comfyTrakt", false); set(v) = putB("comfyTrakt", v)
    /** The carousel's shades: how dark (50-150 %), and black or in each picture's own dark colour. */
    var shadeStrength: Int get() = i("shadeStrength", 150); set(v) = putI("shadeStrength", v.coerceIn(40, 150))
    var shadeTint: Boolean get() = b("shadeTint", true); set(v) = putB("shadeTint", v)
    var comfyYear: Boolean get() = b("comfyYear", true); set(v) = putB("comfyYear", v)
    var comfyCert: Boolean get() = b("comfyCert", true); set(v) = putB("comfyCert", v)
    var comfyRelease: Boolean get() = b("comfyRelease", true); set(v) = putB("comfyRelease", v)
    var comfyRuntime: Boolean get() = b("comfyRuntime", true); set(v) = putB("comfyRuntime", v)
    var comfyGenres: Boolean get() = b("comfyGenres", true); set(v) = putB("comfyGenres", v)
    var comfyWatched: Boolean get() = b("comfyWatched", true); set(v) = putB("comfyWatched", v)
    /** "4" (normal), "2" (short), "8" (full), "off". */
    var comfySynopsis: String get() = s("comfySynopsis", "4"); set(v) = putS("comfySynopsis", v)
    /** The cast's pictures: "grouped" (together before the names), "each" (each before its name), "none" (names only). */
    var heroCastPhotos: String get() = s("heroCastPhotos", "grouped"); set(v) = putS("heroCastPhotos", v)
    /** Only the services whose app is on this TV. */
    var heroServicesMine: Boolean get() = b("heroServicesMine", false); set(v) = putB("heroServicesMine", v)
    var dotsMax: Int get() = i("dotsMax", 7); set(v) = putI("dotsMax", v.coerceIn(3, 20))
    /** Trailers: a Trailer button next to Play (Apple TV buttons). */
    var trailerButton: Boolean get() = !Store.PLAY && b("trailerButton", true); set(v) = putB("trailerButton", v)
    /** cinema (fills the screen) | original (its own shape) | popup (a small glass window by the buttons). */
    var trailerSize: String get() = s("trailerSize", "popup"); set(v) = putS("trailerSize", v)
    var trailerMute: Boolean get() = b("trailerMute", false); set(v) = putB("trailerMute", v)
    /** Trailers' loudness, 10–100 % (the TV's own volume stays as it is). */
    var trailerVolume: Int get() = i("trailerVolume", 20); set(v) = putI("trailerVolume", v.coerceIn(10, 100))
    /** The background video's own sound on the home screen, 0-100 (0: none). The screensaver has its own (`saverSound`). */
    var bgSound: Int get() = i("bgSound", 0); set(v) = putI("bgSound", v.coerceIn(0, 100))
    var saverTrailerVolume: Int get() = i("saverTrailerVolume", 20); set(v) = putI("saverTrailerVolume", v.coerceIn(10, 100))
    var trailerSubs: Boolean get() = b("trailerSubs", true); set(v) = putB("trailerSubs", v)
    /** While a trailer fills the page, the dock and the page dots step aside (never with the trailer in its window). */
    /** No longer read: the dock hides for a trailer only with [trailerHideAll] (his ask, 2026-12-08). The key stays. */
    var trailerHideDock: Boolean get() = b("trailerHideDock", true); set(v) = putB("trailerHideDock", v)
    /** While a trailer plays, everything else on the home screen steps aside too (top bar, island, the carousel's words,
     *  buttons and dots, the dock, the small widgets), with any size of the trailer; an arrow brings it back (#143). */
    var trailerHideAll: Boolean get() = b("trailerHideAll", false); set(v) = putB("trailerHideAll", v)
    /** "auto": H.264 up to 1080p (720p on small TVs); "full": the best this TV plays, up to its screen (4K: VP9 / AV1). */
    // (Not chosen: the TV's language. It was Arabic for everyone, and so were the synopses and the doorbell's words.)
    var trailerSubLang: String get() = s("trailerSubLang", I18n.textLang(lang, TrailerSubs.LANGS)); set(v) = putS("trailerSubLang", v)
    /** Seconds on a title before its trailer starts by itself (0 = only when asked). */
    var trailerAutoSec: Int get() = if (Store.PLAY) 0 else i("trailerAutoSec", 0); set(v) = putI("trailerAutoSec", v.coerceIn(0, 60))
    /** Size of the trailer's subtitles (1 = as before). */
    var trailerSubScale: Float get() = f("trailerSubScale", 1.3f); set(v) = putF("trailerSubScale", v.coerceIn(0.6f, 2.2f))
    var trailerPopupScale: Float get() = f("trailerPopupScale", 2.0f); set(v) = putF("trailerPopupScale", v.coerceIn(0.6f, 2f))
    /** Size of the carousel's dots bar (1 = as designed). */
    var dotsScale: Float get() = f("dotsScale", 0.7f); set(v) = putF("dotsScale", v.coerceIn(0.5f, 1.5f))
    var perCatalog: Int get() = i("perCatalog", 40); set(v) = putI("perCatalog", v.coerceIn(5, 500))
    /** 0 = unlimited */
    var maxItems: Int get() = i("maxItems", 0); set(v) = putI("maxItems", v.coerceAtLeast(0))
    var shuffle: Boolean get() = b("shuffle", true); set(v) = putB("shuffle", v)
    /** Surprise me: a random mix from all the catalogs you chose (different pages each time), fetched again every [surpriseMin]. */
    var surprise: Boolean get() = b("surprise", true); set(v) = putB("surprise", v)
    var surpriseMin: Int get() = i("surpriseMin", 30); set(v) = putI("surpriseMin", v.coerceIn(10, 1440))
    /** Apple style: the title's logo all in white. */
    var logoWhite: Boolean get() = b("logoWhite", false); set(v) = putB("logoWhite", v)
    /** Picture cache on the TV, in MB (applies after Glassio restarts). */
    var cacheMb: Int get() = i("cacheMb", 4096); set(v) = putI("cacheMb", v.coerceIn(256, 8192))
    /** Language of synopses and titles from TMDB: en | ar | … */
    var descLang: String get() = s("descLang", I18n.textLang(lang, TMDB_LANGS.keys)); set(v) = putS("descLang", v)
    var tmdbToken: String get() = s("tmdbToken", ""); set(v) = putS("tmdbToken", v.trim())

    var transitionMs: Int get() = i("transitionMs", 900); set(v) = putI("transitionMs", v.coerceIn(100, 2000))
    var dotsAutoHide: Boolean get() = b("dotsAutoHide", true); set(v) = putB("dotsAutoHide", v)

    // ---- Clock / dock look
    var topAutoHide: Boolean get() = b("topAutoHide", false); set(v) = putB("topAutoHide", v)
    var topHideSec: Int get() = i("topHideSec", 2); set(v) = putI("topHideSec", v.coerceIn(2, 30))
    var cornerRadius: Int get() = i("cornerRadius", 16); set(v) = putI("cornerRadius", v.coerceIn(0, 40))
    /** Index of the Apps folder among the dock apps; -1 = after the last app. */
    var folderPos: Int get() = i("folderPos", 6); set(v) = putI("folderPos", v)
    /** Continue Watching: off | first (at the start of the carousel) | mixed (among the catalogs) */
    /** A remote button that shuffles the carousel on the home screen (its key code; 0 = none). */
    var shuffleKey: Int get() = i("shuffleKey", 0); set(v) = putI("shuffleKey", v)
    /** Titles a catalog has just added open the carousel for two days. */
    var newFirst: Boolean get() = b("newFirst", true); set(v) = putB("newFirst", v)
    var continueMode: String get() = s("continueMode", "off"); set(v) = putS("continueMode", v)
    /** Continue Watching is fetched while the carousel or the Library shows it (off in the carousel only = still in the Library). */
    val continueWanted: Boolean get() = continueMode != "off" || libraryCw
    /** Continue Watching also from the Trakt account (when one is connected). */
    var cwTrakt: Boolean get() = b("cwTrakt", true); set(v) = putB("cwTrakt", v)
    var cwStremio: Boolean get() = b("cwStremio", true); set(v) = putB("cwStremio", v)
    var cwSimkl: Boolean get() = b("cwSimkl", true); set(v) = putB("cwSimkl", v)
    /** What you watch on the Nuvio account (Legacy, the official app and forks push it there). */
    var cwNuvioAccount: Boolean get() = b("cwNuvioAccount", true); set(v) = putB("cwNuvioAccount", v)
    /** Catalogs from the add-ons on the Stremio account. */
    var catalogsStremio: Boolean get() = b("catalogsStremio", false); set(v) = putB("catalogsStremio", v)
    /** Jellyfin (#27): its libraries as catalogs, its titles in progress, its favourites in the Library, its titles in the search, Play opening it. */
    var catalogsJellyfin: Boolean get() = b("catalogsJellyfin", true); set(v) = putB("catalogsJellyfin", v)
    var cwJellyfin: Boolean get() = b("cwJellyfin", true); set(v) = putB("cwJellyfin", v)
    var libraryJellyfin: Boolean get() = b("libraryJellyfin", true); set(v) = putB("libraryJellyfin", v)
    var searchJellyfin: Boolean get() = b("searchJellyfin", true); set(v) = putB("searchJellyfin", v)
    var playJellyfin: Boolean get() = b("playJellyfin", true); set(v) = putB("playJellyfin", v)
    /** Continue Watching at the top of the Library: on, card shape (backdrop | poster), size, where it came from. */
    var libraryCw: Boolean get() = b("libraryCw", true); set(v) = putB("libraryCw", v)
    /** The Library's tabs under its heading, and the one chosen last: "all", "movie", "series" or a list's own key ("cw", "saved", "nuvio", "trakt", "simkl", "jellyfin", "p:<service>"). */
    var libraryTabs: Boolean get() = b("libraryTabs", true); set(v) = putB("libraryTabs", v)
    /** The Library's own light round the selected poster (off | color | white) and its size: apart from the dock's `glow`. */
    var libraryGlow: String get() = s("libraryGlow", glow); set(v) = putS("libraryGlow", v)
    var libraryGlowSize: Float get() = f("libraryGlowSize", glowSize); set(v) = putF("libraryGlowSize", v.coerceIn(0.3f, 1.6f))
    /** Once: the Library's light starts as the dock's was and is its own from there on. */
    fun splitGlow() { if (!sp("libraryGlow").contains("libraryGlow")) { libraryGlow = glow; libraryGlowSize = glowSize } }
    /** The selected poster: lift (it grows, with the light) | border (a thin line round it too), the line white | art (the poster's colour). */
    var libraryFocus: String get() = s("libraryFocus", "lift"); set(v) = putS("libraryFocus", v)
    var libraryBorder: String get() = s("libraryBorder", "white"); set(v) = putS("libraryBorder", v)
    /** Catalogs of the add-ons shown as rows in the Library (their keys), and how many rows of posters each has. */
    var libraryCatalogs: List<String> get() = list("libraryCatalogs"); set(v) = putList("libraryCatalogs", v)
    var libraryCatalogRows: Int get() = i("libraryCatalogRows", 1); set(v) = putI("libraryCatalogRows", v.coerceIn(1, 5))
    var libraryTab: String get() = s("libraryTab", "all"); set(v) = putS("libraryTab", v)
    var libraryCwShape: String get() = s("libraryCwShape", "backdrop"); set(v) = putS("libraryCwShape", v)
    var libraryCwSize: Float get() = f("libraryCwSize", 1.0f); set(v) = putF("libraryCwSize", v.coerceIn(0.7f, 1.5f))
    /** Library posters: size (1 = fills the row), how many in a row, and the space between them (1 = normal). */
    var libraryPosterSize: Float get() = f("libraryPosterSize", 1.0f); set(v) = putF("libraryPosterSize", v.coerceIn(0.6f, 1.0f))
    var libraryColumns: Int get() = i("libraryColumns", 5); set(v) = putI("libraryColumns", v.coerceIn(3, 8))
    var librarySpacing: Float get() = f("librarySpacing", 1.2f); set(v) = putF("librarySpacing", v.coerceIn(0.5f, 2.0f))
    var libraryCwSource: Boolean get() = b("libraryCwSource", true); set(v) = putB("libraryCwSource", v)
    /** The Library's rows per streaming service: "" = the services whose app is installed, "off", or their keys with commas. */
    var libraryPlatforms: String get() = s("libraryPlatforms", ""); set(v) = putS("libraryPlatforms", v)
    /** Rows of posters per service there. */
    var libraryPlatformRows: Int get() = i("libraryPlatformRows", 3); set(v) = putI("libraryPlatformRows", v.coerceIn(1, 3))
    /** The Simkl "Plan to watch" list in the Library, and + saves there too. */
    var librarySimkl: Boolean get() = b("librarySimkl", true); set(v) = putB("librarySimkl", v)
    var libraryToSimkl: Boolean get() = b("libraryToSimkl", true); set(v) = putB("libraryToSimkl", v)
    /** How many titles in progress open the carousel (0 = all); the rest mix in with the catalogs. */
    var cwLead: Int get() = i("cwLead", 1); set(v) = putI("cwLead", v)
    /** After you leave the player, the carousel opens on what you just watched. */
    var continueJump: Boolean get() = b("continueJump", false); set(v) = putB("continueJump", v)
    /** Continue Watching is exactly Nuvio's (titles and progress), even with the other accounts syncing too. */
    var cwNuvioOnly: Boolean get() = b("cwNuvioOnly", false); set(v) = putB("cwNuvioOnly", v)
    var cwLegacy: Boolean get() = b("cwLegacy", true); set(v) = putB("cwLegacy", v)
    /**
     * The apps on this TV whose own "Continue watching" joins the Library's row (packages; his ask 2026-12-15). Stremio Origin from the
     * start, in the home profile (its list is one person's): it is a source like Nuvio Legacy. Any other only once it is chosen: what
     * an app lists there may not be for everyone.
     */
    var cwApps: List<String> get() = list("cwApps", if (Profiles.active(ctx) == Profiles.home(ctx)) NuvioLaunch.ORIGIN_PKG else ""); set(v) = putList("cwApps", v)
    /** Titles of theirs taken off the row: the package and the title's key, a tab, and where it stood then; watched again, it is back. */
    var cwAppsGone: List<String> get() = list("cwAppsGone"); set(v) = putList("cwAppsGone", v)
    var cwProgress: Boolean get() = b("cwProgress", true); set(v) = putB("cwProgress", v)
    /** The next episode after one you finished joins Continue Watching (like Nuvio's "Next up"). */
    var cwNextUp: Boolean get() = b("cwNextUp", true); set(v) = putB("cwNextUp", v)
    /** 0.6 .. 1.0 (1.0 = full width) */
    var dockScale: Float get() = f("dockScale", 1.0f); set(v) = putF("dockScale", v.coerceIn(0.6f, 1.0f))
    /** Background of the dock and the Apps folder: liquid | clear | amoled | bow */
    var dockStyle: String get() = s("dockStyle", "water_still"); set(v) = putS("dockStyle", v)
    /** Background of settings and the icon picker: liquid | clear | amoled */
    var panelStyle: String get() = s("panelStyle", "clear"); set(v) = putS("panelStyle", v)
    /** liquid | clear | amoled | bow (black on white) */
    var tileStyle: String get() = s("tileStyle", "water_still"); set(v) = putS("tileStyle", v)
    /** How far the glass rim bends the background, dp. */
    var refraction: Int get() = i("refraction", 4); set(v) = putI("refraction", v.coerceIn(0, 40))
    var metaScale: Float get() = f("metaScale", 0.9f); set(v) = putF("metaScale", v.coerceIn(0.6f, 2.0f))
    var genresScale: Float get() = f("genresScale", 0.8f); set(v) = putF("genresScale", v.coerceIn(0.6f, 2.0f))
    /** Opaque dark plate behind every icon, so transparent pack icons don't show the poster through. */
    var tileBacking: Boolean get() = b("tileBacking", true); set(v) = putB("tileBacking", v)
    /** package name of the selected icon pack, "" = none */
    var iconPack: String get() = s("iconPack", ""); set(v) = putS("iconPack", v)
    /** Weather in the top bar: off | temp | condition | city | all */
    var weatherMode: String get() = s("weatherMode", "off"); set(v) = putS("weatherMode", v)
    // "" = automatic: the city of the TV's own time zone (Asia/Baghdad → Baghdad). It was "Baghdad" for everyone
    // who never typed one (#37: a TV in Canada showed Baghdad's weather).
    /** Where the weather is read from ([Weather.SOURCES]); one that doesn't answer hands over to the others. */
    var weatherSource: String get() = s("weatherSource", "meteo"); set(v) = putS("weatherSource", v)
    var weatherCity: String get() = s("weatherCity", ""); set(v) = putS("weatherCity", v.trim())
    /** The city the weather is for: the one typed, else the time zone's. */
    val weatherPlace: String get() = weatherCity.ifBlank { zoneCity() }
    var weatherF: Boolean get() = b("weatherF", false); set(v) = putB("weatherF", v)
    var showDate: Boolean get() = b("showDate", true); set(v) = putB("showDate", v)
    /** tvOS look: icons are white until selected, then show their colours on a light plate. */
    var focusColor: Boolean get() = b("focusColor", true); set(v) = putB("focusColor", v)
    /** The colour of the switches (and of a setting that's set and working) in Settings: burgundy, green, purple. */
    var settingsAccent: String get() = s("settingsAccent", "burgundy"); set(v) = putS("settingsAccent", v)
    /** Plate behind the selected icon in "Colour on focus": light | dark | glass | amoled (pure black) */
    var focusPlate: String get() = s("focusPlate", "glass"); set(v) = putS("focusPlate", v)
    /** Clock: left (Apple TV) | right (next to the settings button, weather under it) */
    var clockPos: String get() = s("clockPos", "right"); set(v) = putS("clockPos", v)
    /** Pressing further at the edge of the dock nudges the icon, like tvOS. */
    var edgeBounce: Boolean get() = b("edgeBounce", true); set(v) = putB("edgeBounce", v)
    /** The selected icon rises a little, like tvOS. */
    var tileLift: Boolean get() = b("tileLift", false); set(v) = putB("tileLift", v)
    var showClock: Boolean get() = b("showClock", false); set(v) = putB("showClock", v)
    /** The settings button at the top: its glyph (sliders, gear, dots, menu, person or "hello") and its frame (square, circle, none). */
    var settingsIcon: String get() = s("settingsIcon", "sliders"); set(v) = putS("settingsIcon", v)
    /** With Nuvio connected, the settings button becomes the Nuvio profile's picture by itself, once, while no look
     *  was ever chosen for it ([settingsIcon] never saved in this profile). A look chosen afterwards stays. */
    var settingsIconNuvio: Boolean get() = b("settingsIconNuvio", true); set(v) = putB("settingsIconNuvio", v)
    var settingsFrame: String get() = s("settingsFrame", "circle"); set(v) = putS("settingsFrame", v)
    var clock24h: Boolean get() = b("clock24h", false); set(v) = putB("clock24h", v)
    var blurRadius: Int get() = i("blurRadius", 4); set(v) = putI("blurRadius", v.coerceIn(0, 80))
    /** Still Glass and Dynamic Glass frosted too, by *Glass blur* (his ask): off, they show the picture sharp as before. */
    var waterBlur: Boolean get() = b("waterBlur", false); set(v) = putB("waterBlur", v)
    /** Every icon's glass bends at its edges, not only the selected one's (about 4-5 ms more a frame in a slide on the Streamer: off by default, his choice). */
    var iconRefract: Boolean get() = b("iconRefract", false); set(v) = putB("iconRefract", v)
    /** Still Glass or Dynamic Glass in use somewhere (the theme, the dock or the icons): *Blur on clear glass* counts. */
    val waterLook: Boolean get() = theme.startsWith("water") || dockStyle.startsWith("water") || tileStyle.startsWith("water")
    /** The sheen on the icons' plates of the dock (any shape but the floating icons, which have their own): 0 = none. */
    var glassSheen: Float get() = f("glassSheen", 0f); set(v) = putF("glassSheen", v.coerceIn(0f, 2f))
    var glassTint: Int get() = i("glassTint", 0); set(v) = putI("glassTint", v.coerceIn(0, 40))
    /**
     * Glass over a video background (Videos): "bent" shows copies of the video in the glass (bent and blurred, about
     * 15 a second), "clear" lets the video itself show through (smooth and sharp like the large clock's digits, no
     * bending or blur, lighter). Only while the background is a video.
     */
    var videoGlass: String get() = s("videoGlass", "bent"); set(v) = putS("videoGlass", v)
    var showMobileApps: Boolean get() = b("showMobileApps", true); set(v) = putB("showMobileApps", v)
    var dockOrder: List<String> get() = list("dockOrder"); set(v) = putList("dockOrder", v)
    var hiddenApps: List<String> get() = list("hiddenApps"); set(v) = putList("hiddenApps", v)
    /** The Apps folder tile in the dock. */
    var showFolder: Boolean get() = b("showFolder", false); set(v) = putB("showFolder", v)
    /** With fewer apps than a full row, the dock shrinks around them. */
    var dockFit: Boolean get() = b("dockFit", true); set(v) = putB("dockFit", v)
    /** The dock hides below the screen and comes up when you go down to it. */
    var dockHide: Boolean get() = b("dockHide", false); set(v) = putB("dockHide", v)
    /** With your own background (picture, video, screensaver): bottom | center | left (a column on the left). */
    var dockPos: String get() = s("dockPos", "bottom"); set(v) = putS("dockPos", v)
    /** Updates: "stable" (releases) or "beta" (pre-releases too: new things first, may have bugs). */
    var updateChannel: String get() = s("updateChannel", "stable"); set(v) = putS("updateChannel", v)
    /** A title from Continue Watching opens in the app it was watched in (Nuvio Legacy, Nuvio, Stremio), not "Open titles in". */
    var cwOpenSource: Boolean get() = b("cwOpenSource", true); set(v) = putB("cwOpenSource", v)
    /** Play opens the title's page in its streaming app (Netflix, Apple TV, Prime Video, Disney+) when one installed has it. */
    /**
     * Play opens the title in its streaming app (Settings → Catalogs & add-ons → Play opens the streaming app): one
     * switch for a title of the carousel or the Library and for a title of an app's own carousel. The second had its
     * own switch ("appCatalogsPlay") for a few beta builds: a TV where that one was turned on (with Catalogs for
     * apps on) has this one on, so Play in an app's carousel goes on opening that app. Off clears both.
     */
    var playInApp: Boolean
        get() = (sp("playInApp").contains("playInApp") && b("playInApp", false)) ||
            (sp("appCatalogsPlay").contains("appCatalogsPlay") && b("appCatalogsPlay", false) && appCatalogsOn)
        set(v) { putB("playInApp", v); if (!v && sp("appCatalogsPlay").contains("appCatalogsPlay")) putB("appCatalogsPlay", false) }
    /** Catalogs for apps (see AppCatalogs): the switch, each app's catalogs ("package<TAB>catalog"), what stands in the carousel's place per app ("package=rows|catalogs|none"). */
    var appCatalogsOn: Boolean get() = b("appCatalogsOn", true); set(v) = putB("appCatalogsOn", v)
    var appCatalogs: List<String> get() = list("appCatalogs"); set(v) = putList("appCatalogs", v)
    var appStage: List<String> get() = list("appStage"); set(v) = putList("appStage", v)
    /** Titles in progress that belong to an app open its carousel: "start" or "off". */
    var appCatalogsCw: String get() = s("appCatalogsCw", "start"); set(v) = putS("appCatalogsCw", v)
    /** Not a setting of its own any more (see [playInApp]); the key stays for the TVs that have it saved. */
    var appCatalogsPlay: Boolean get() = b("appCatalogsPlay", true); set(v) = putB("appCatalogsPlay", v)
    /** The apps *Play opens the streaming app* leaves out (packages); empty = every one. */
    var appCatalogsPlayOff: List<String> get() = list("appCatalogsPlayOff"); set(v) = putList("appCatalogsPlayOff", v)
    /** Titles' links in the streaming apps may be looked up in JustWatch too (Wikidata is always asked first). */
    var linkJustWatch: Boolean get() = b("linkJustWatch", true); set(v) = putB("linkJustWatch", v)
    /** The country whose streaming offers are used (platform names, title links, platform rows): "" = the TV's own. */
    var watchCountry: String get() = s("watchCountry", ""); set(v) = putS("watchCountry", v.trim().uppercase())
    /** Apps in one row of the dock. */
    var dockColumns: Int get() = i("dockColumns", 7); set(v) = putI("dockColumns", v.coerceIn(4, 10))
    /** The dock as one strip from edge to edge: every app in it, the selected one in the middle, the strip moves. */
    var dockStrip: Boolean get() = b("dockStrip", false); set(v) = putB("dockStrip", v)
    /** No glass behind the dock: only the icons. */
    var dockGlassOff: Boolean get() = b("dockGlassOff", false); set(v) = putB("dockGlassOff", v)
    /** The dock as one row of nearly square icons, each on a plate of a colour of your choice, with nothing behind them. */
    var dockTiles: Boolean get() = b("dockTiles", false); set(v) = putB("dockTiles", v)
    /** The square icons' plate: "theme" (the icons' own style), "auto" (the colour of the picture, video or title behind), a colour's name (ui.TileColors) or "#RRGGBB". */
    var tilesColor: String get() = s("tilesColor", "black"); set(v) = putS("tilesColor", v)
    /** How solid that plate is, 0.1 .. 1. */
    var tilesAlpha: Float get() = f("tilesAlpha", 0.45f); set(v) = putF("tilesAlpha", v.coerceIn(0.1f, 1f))
    /** A banner (a wide icon) fills its square plate, cut at the sides; off: the whole banner, smaller. */
    var tilesFill: Boolean get() = b("tilesFill", false); set(v) = putB("tilesFill", v)
    /** The square icons' offset from their place, in dp of a 960-wide screen: up, and to the right (negative: left). */
    // (Up is small on purpose, his ask: 50 at most, so the pages above the icons always keep their room.)
    var tilesUp: Int get() = i("tilesUp", 0).coerceIn(0, 50); set(v) = putI("tilesUp", v.coerceIn(0, 50))
    var tilesSide: Int get() = i("tilesSide", 0); set(v) = putI("tilesSide", v.coerceIn(-400, 400))
    /** The room between two of those icons, in dp of a 960-wide screen. */
    var tilesGap: Int get() = i("tilesGap", 12); set(v) = putI("tilesGap", v.coerceIn(0, 60))
    /** Their shape: "square" (nearly), "round", "wide" (more of a rectangle than the dock's usual icons) or "logo" (the icon alone, no plate). */
    var tilesShape: String get() = s("tilesShape", "round"); set(v) = putS("tilesShape", v)
    /** Their size, 0.5 .. 1: smaller icons with the same room between them. */
    var tilesSize: Float get() = f("tilesSize", 0.9f); set(v) = putF("tilesSize", v.coerceIn(0.5f, 1f))
    /** The selected one: "dark" (it grows and its plate deepens) or "rim" (a line round it, as the other docks' focus). */
    var tilesFocus: String get() = s("tilesFocus", "dark"); set(v) = putS("tilesFocus", v)
    /** With the line round the selected one: in the icon's own colour instead of white. */
    var tilesRimIcon: Boolean get() = b("tilesRimIcon", false); set(v) = putB("tilesRimIcon", v)
    /** With the theme's plate: a colour through the glass (a name of ui.TileColors, "none": clear), at [tilesAlpha]: the icons' and all the other glass, in place of [glassColor] while it is set. */
    var tilesGlassTint: String get() = s("tilesGlassTint", "none"); set(v) = putS("tilesGlassTint", v)
    /** The large clock and its date in the icons' plate colour (its own switch, apart from [tilesEverywhere]). */
    var tilesClock: Boolean get() = b("tilesClock", false); set(v) = putB("tilesClock", v)
    /** A soft light over the top of each plate, fading down, like polished glass. */
    var tilesSheen: Boolean get() = b("tilesSheen", true); set(v) = putB("tilesSheen", v)
    /** How strong that light is: 1 = as it was made, up to 2. */
    var tilesSheenAmount: Float get() = f("tilesSheenAmount", 0.1f); set(v) = putF("tilesSheenAmount", v.coerceIn(0f, 2f))
    /** The row spans the screen whatever the icons' size: as many icons as fit whole, not only [dockColumns]. */
    var tilesFillRow: Boolean get() = b("tilesFillRow", true); set(v) = putB("tilesFillRow", v)
    /** The dock's glass (its style and colour) as a band behind the floating icons in view (his ask); off: none, as always. */
    var tilesPanel: Boolean get() = b("tilesPanel", true); set(v) = putB("tilesPanel", v)
    /** The top bar's writing (clock, date, weather) and the settings button's picture background in the icons' colour. */
    var tilesTopBar: Boolean get() = b("tilesTopBar", false); set(v) = putB("tilesTopBar", v)
    /** How strong the glow of a selected floating icon is (behind a logo, or round a plate): 0 .. 2, 1 = as made. */
    var tilesGlowAmount: Float get() = f("tilesGlowAmount", 0.1f); set(v) = putF("tilesGlowAmount", v.coerceIn(0f, 2f))
    /** Logo only: a soft glow behind the selected logo. */
    var tilesLogoGlow: Boolean get() = b("tilesLogoGlow", true); set(v) = putB("tilesLogoGlow", v)
    /** The icons' plate colour and focus look also on the island, the menu, the player's and the carousel's buttons, and the music apps' and inputs' cards. */
    var tilesEverywhere: Boolean get() = b("tilesEverywhere", true); set(v) = putB("tilesEverywhere", v)
    /** The square icons are what the dock is now (never the column on the left, which keeps its own shape). */
    val tilesOn: Boolean get() = dockTiles && !(bgMode != "carousel" && dockPos == "left")

    /**
     * The look's one colour (his ask: it was three settings, the glass colour, the floating icons' plate colour and the
     * colour on their glass): "none", "auto" (the colour of the picture, video or title behind) or a name of
     * ui.TileColors. It goes through all the glass, whatever the dock's shape; the floating icons' plain plates are it.
     */
    var skinColor: String get() = s("skinColor", "auto"); set(v) = putS("skinColor", v)
    /** How strong that colour is, 0.1 .. 1 (on glass never more than 0.8). */
    var skinAlpha: Float get() = f("skinAlpha", 0.1f); set(v) = putF("skinAlpha", v.coerceIn(0.1f, 1f))
    /** The floating icons' plates: plain, in the colour (black with none); off: the theme's own plates, the colour through their glass. */
    var skinPlain: Boolean get() = b("skinPlain", false); set(v) = putB("skinPlain", v)
    /**
     * How the selected icon shows, one choice (it was the icons' *Selected icon plate* and the floating icons' own two):
     * "glass" (the theme's own), "light" / "dark" / "amoled" (a plate behind it, with *Colour on focus*), "deepen",
     * "rim" (a line round it) or "rimIcon" (the line in the icon's colour).
     */
    var focusLook: String get() = s("focusLook", "glass"); set(v) = putS("focusLook", v)
    /** *Colour on focus*: what the icons are until selected: "white" (dark on a light plate), "black", or "colour" (the look's colour). */
    var focusInk: String get() = s("focusInk", "white"); set(v) = putS("focusInk", v)
    /**
     * The settings above made from the ones they replace, once (and again after a look from before them is taken: a
     * theme code, a restore): while `skinColor` was never saved.
     */
    fun mergeColours() {
        // (None of the old ones here: nothing to make it from. A new install, whose colour is the default one.)
        if (sp("skinColor").contains("skinColor") || (OldDefaults.COLOUR + OldDefaults.FOCUS).none { sp(it).contains(it) }) return
        val tiles = tilesOn; val theme = tilesColor == "theme"
        // (The floating icons' black plate was the default, never a colour through the glass. Theme plates with no
        // colour of their own carried the glass colour, like every other glass.)
        val colour = if (!tiles) glassColor else if (theme) tilesGlassTint.takeIf { it != "none" } ?: glassColor else tilesColor.takeIf { it != "black" } ?: "none"
        skinColor = colour
        // (Only where a strength was in use: with no colour the glass colour's 20 % would later be the plates' strength.)
        if (tiles) skinAlpha = tilesAlpha else if (colour != "none") skinAlpha = glassColorAmount
        if (tiles) skinPlain = !theme
        // (A colour through the glass was on all the glass before; *Same colours everywhere* off now keeps it to the dock.)
        if (colour != "none" && (!tiles || theme)) tilesEverywhere = true
        // (Left on from a try of the floating icons: they only counted there, and now count with any dock.)
        if (!tiles) { if (tilesClock) tilesClock = false; if (tilesTopBar) tilesTopBar = false }
        val fl = if (tiles && tilesFocus == "rim") (if (tilesRimIcon) "rimIcon" else "rim")
            else if (tiles && (!theme || tilesGlassTint != "none")) "deepen" else focusPlate
        if (fl != "glass") focusLook = fl
    }
    /** Down from the dock's last row opens the Library. */
    var libraryDown: Boolean get() = b("libraryDown", true); set(v) = putB("libraryDown", v)

    // ---- Nuvio / Home Assistant
    /** auto (first installed: Legacy, official, Arc, Re-Shaped) | legacy | official | arc | reshaped */
    var nuvioTarget: String get() = s("nuvioTarget", "auto"); set(v) = putS("nuvioTarget", v)
    /** Alder's profile number corresponding to the active Glassio profile. Kept per profile. */
    var alderProfileId: String get() = s("alderProfileId", ""); set(v) = putS("alderProfileId", v)
    /** The Nuvio profile the Nuvio apps are asked to open on ([NuvioLaunch.onProfile]): "" = this profile's own number, "0" = none, else that number. Kept per profile. */
    var nuvioProfileId: String get() = s("nuvioProfileId", ""); set(v) = putS("nuvioProfileId", v)
    /** (By itself only for a profile that came from the Nuvio account: its number is Nuvio's then.) */
    val nuvioProfile: Int? get() = if (nuvioProfileId.isBlank()) Profiles.active(ctx).takeIf { id -> Profiles.known(ctx).any { it.id == id } } else nuvioProfileId.toIntOrNull()?.takeIf { it > 0 }
    /** The account SmartTube and its forks open on in this profile (its name there); empty: as they are. */
    var tubeAccount: String get() = s("tubeAccount", ""); set(v) = putS("tubeAccount", v.trim().take(100))
    /** Beside the clock and the weather on the home screen: a VPN that is on, the network's name, a Bluetooth headphone that is connected. */
    var topVpn: Boolean get() = b("topVpn", false); set(v) = putB("topVpn", v)
    var topNet: Boolean get() = b("topNet", false); set(v) = putB("topNet", v)
    var topBt: Boolean get() = b("topBt", false); set(v) = putB("topBt", v)
    /** Recent apps shows the memory, the processor and the storage in use above the cards. */
    var recentsInfo: Boolean get() = b("recentsInfo", true); set(v) = putB("recentsInfo", v)
    /** Other apps are told which profile was chosen (a broadcast). */
    var profileTell: Boolean get() = b("profileTell", false); set(v) = putB("profileTell", v)
    var haWebhook: String get() = s("haWebhook", ""); set(v) = putS("haWebhook", v.trim())
    var haOnLaunch: Boolean get() = b("haOnLaunch", false); set(v) = putB("haOnLaunch", v)

    // ---- Screensaver
    var idleMinutes: Int get() = i("idleMinutes", 0); set(v) = putI("idleMinutes", v.coerceAtLeast(0))
    /** Idle time before the screensaver, in seconds (0 = off). Older versions kept whole minutes in idleMinutes. */
    var idleSeconds: Int get() = if (sp("idleSeconds").contains("idleSeconds")) i("idleSeconds", 60) else if (sp("idleMinutes").contains("idleMinutes")) i("idleMinutes", 0) * 60 else 60
        set(v) = putI("idleSeconds", v.coerceAtLeast(0))
    /** aerial (Apple videos) | slideshow (posters with logos) | system (the TV's own screensaver, e.g. Aerial Views) */
    /** Every text in Glassio bolder (Menu & themes → Bold text). */
    /** A colour through every kind of glass: none | black | petrol (Menu & themes → Glass colour). */
    var glassColor: String get() = s("glassColor", "none"); set(v) = putS("glassColor", v)
    var glassColorAmount: Float get() = f("glassColorAmount", 0.2f); set(v) = putF("glassColorAmount", v.coerceIn(0.1f, 0.7f))
    /** Where Settings was left: its page and row (it opens there again). */
    var settingsLastCat: Int get() = i("settingsLastCat", 0); set(v) = putI("settingsLastCat", v)
    var settingsLastRow: Int get() = i("settingsLastRow", -1); set(v) = putI("settingsLastRow", v)
    /** Which order of the settings sections [settingsLastCat] counts in (1: the 19 sections before 4.0; see sectionAfterReorder). */
    /** Settings → New: the version whose new settings are marked, and the ones of them already opened. */
    var settingsNewFor: String get() = s("settingsNewFor", ""); set(v) = putS("settingsNewFor", v)
    var settingsNewSeen: List<String> get() = list("settingsNewSeen"); set(v) = putList("settingsNewSeen", v)
    var settingsLayout: Int get() = i("settingsLayout", 1); set(v) = putI("settingsLayout", v)
    /** How an HDMI input opens: auto (the TV's app, else Glassio's own) | tv | glassio. */
    var inputPlayer: String get() = s("inputPlayer", "auto"); set(v) = putS("inputPlayer", v)
    var boldText: Boolean get() = b("boldText", true); set(v) = putB("boldText", v)
    /** The size of all of Glassio's writing, in percent (80-140; Look, menu & widgets → *Text size*). */
    var textSize: Int get() = i("textSize", 105).coerceIn(80, 140); set(v) = putI("textSize", v.coerceIn(80, 140))
    /** Glassio's writing's face ([com.glasslauncher.tv.ui.Faces]): inter, manrope, dmsans, outfit, figtree, readex. */
    var fontFace: String get() = s("fontFace", "comfortaa"); set(v) = putS("fontFace", v)
    /** Videos from the start (his decision, 2026-11-27; it was the trailers). (The play build has no trailers: there they read as the posters.) */
    var saverMode: String get() = s("saverMode", "aerial").let { if (Store.PLAY && it == "trailer") "slideshow" else it }; set(v) { putS("saverMode", v); (ctx.applicationContext as? com.glasslauncher.tv.GlassApp)?.let { SystemSetup.saverFollowsType(it) } }
    /** The photo screensaver: its source ("" = the background's), how long each stays, upright photos whole (else cut to fill), a slow zoom. */
    var saverPhotoSource: String get() = s("saverPhotoSource", "spotlight"); set(v) = putS("saverPhotoSource", v)
    var saverPhotoSec: Int get() = i("saverPhotoSec", 30).coerceIn(5, 3600); set(v) = putI("saverPhotoSec", v.coerceIn(5, 3600))
    var saverPhotoWhole: Boolean get() = b("saverPhotoWhole", true); set(v) = putB("saverPhotoWhole", v)
    var saverPhotoZoom: Boolean get() = b("saverPhotoZoom", true); set(v) = putB("saverPhotoZoom", v)
    /** The posters screensaver's movement: "slide" (slowly from left to right), "zoom" or "off". */
    var saverPosterMove: String get() = s("saverPosterMove", "slide"); set(v) = putS("saverPosterMove", v)
    // Screensaver "Trailers": the carousel's titles' trailers, one after another.
    var saverTrailerMute: Boolean get() = b("saverTrailerMute", false); set(v) = putB("saverTrailerMute", v)
    var saverTrailerSize: String get() = s("saverTrailerSize", "cinema"); set(v) = putS("saverTrailerSize", v)
    var saverTrailerLogo: Boolean get() = b("saverTrailerLogo", true); set(v) = putB("saverTrailerLogo", v)
    var saverTrailerMeta: Boolean get() = b("saverTrailerMeta", true); set(v) = putB("saverTrailerMeta", v)
    var saverTrailerSynopsis: Boolean get() = b("saverTrailerSynopsis", false); set(v) = putB("saverTrailerSynopsis", v)
    /** Seconds the title's details stay after a trailer starts (0 = always). */
    var saverTrailerInfoSec: Int get() = i("saverTrailerInfoSec", 30); set(v) = putI("saverTrailerInfoSec", v.coerceAtLeast(0))
    var useAppleAerials: Boolean get() = b("useAppleAerials", false); set(v) = putB("useAppleAerials", v)
    var aerialUrls: List<String> get() = list("aerialUrls"); set(v) = putList("aerialUrls", v)
    /** Folders on other machines of the home network (net/NetFolders.kt): "kind<TAB>address<TAB>name<TAB>password" lines. The TV's, never synced, a secret in backups. */
    var netFolders: List<String> get() = list("netFolders"); set(v) = putList("netFolders", v)
    var saverClock: Boolean get() = b("saverClock", true); set(v) = putB("saverClock", v)
    /** Collections of aerial videos that are on (apple, amazon, jetson, robin); see AerialSource. All of them from the start (his decision, 2026-11-27; it was Amazon's alone). */
    var saverSources: List<String> get() = if (sp("saverSources").contains("saverSources")) list("saverSources").filter { it.isNotBlank() } else if (sp("useAppleAerials").contains("useAppleAerials")) (if (useAppleAerials) listOf("apple") else emptyList()) else com.glasslauncher.tv.saver.AerialSource.SOURCES.map { it.key }
        set(v) = putList("saverSources", v)
    /** Your own videos (links and the backgrounds folder) in the screensaver. */
    var saverMine: Boolean get() = b("saverMine", false); set(v) = putB("saverMine", v)
    var saverQuality: String get() = s("saverQuality", "4K-SDR"); set(v) = putS("saverQuality", v)
    var saverShuffle: Boolean get() = b("saverShuffle", true); set(v) = putB("saverShuffle", v)
    /** One video only (its id), or "" for all of them. */
    var saverPick: String get() = s("saverPick", ""); set(v) = putS("saverPick", v)
    /** Videos are kept on the TV as they play (any link), up to [saverCacheGb]. */
    var saverCache: Boolean get() = b("saverCache", true); set(v) = putB("saverCache", v)
    var saverCacheGb: Int get() = i("saverCacheGb", 4); set(v) = putI("saverCacheGb", v.coerceIn(1, 32))
    /** Cross-fade from one video to the next. */
    var saverFade: Boolean get() = b("saverFade", true); set(v) = putB("saverFade", v)
    /** The screensaver's videos' own sound, 0-100 (0: none, as before; #63). Never over a song another app plays. */
    var saverSound: Int get() = i("saverSound", 100); set(v) = putI("saverSound", v.coerceIn(0, 100))
    /** The volume *Sound* in the held-OK menu turns it back on to (the last one used, 50 at first). */
    var saverSoundWas: Int get() = i("saverSoundWas", 50); set(v) = putI("saverSoundWas", v.coerceIn(10, 100))
    /** Music of your own under the screensaver (Glassio's music folder, the TV's music), and its volume (#63). */
    var saverMusic: Boolean get() = b("saverMusic", false); set(v) = putB("saverMusic", v)
    var saverMusicVolume: Int get() = i("saverMusicVolume", 30); set(v) = putI("saverMusicVolume", v.coerceIn(10, 100))
    var saverDate: Boolean get() = b("saverDate", true); set(v) = putB("saverDate", v)
    var saverWeather: Boolean get() = b("saverWeather", true); set(v) = putB("saverWeather", v)
    /** The place the video shows (Apple, Amazon and community videos have one). */
    var saverPlace: Boolean get() = b("saverPlace", false); set(v) = putB("saverPlace", v)
    var saverSys: Boolean get() = b("saverSys", false); set(v) = putB("saverSys", v)
    /** apple (clock in a corner, small text) | netflix (lines appear one by one at the top left, like the notes before a film) */
    var saverStyle: String get() = s("saverStyle", "apple"); set(v) = putS("saverStyle", v)
    /** bl | br | tl | tr | move (another corner with every video) */
    var saverPos: String get() = s("saverPos", "move"); set(v) = putS("saverPos", v)
    var saverSize: Float get() = f("saverSize", 1.0f); set(v) = putF("saverSize", v.coerceIn(0.6f, 1.8f))
    /** Seconds the info stays after each new video (0 = always). */
    var saverShowSec: Int get() = i("saverShowSec", 10); set(v) = putI("saverShowSec", v.coerceAtLeast(0))
    /** Netflix style: the lines go away a few seconds after the last one came in. */
    var saverNetflixHide: Boolean get() = b("saverNetflixHide", true); set(v) = putB("saverNetflixHide", v)
    /** Netflix style: the bar before each line — "red", "white", "black" or "off". */
    var saverBar: String get() = s("saverBar", "black"); set(v) = putS("saverBar", v)
    /** How far and how strong the glow is (0.4 … 1.6). */
    var glowSize: Float get() = f("glowSize", 0.8f); set(v) { putF("glowSize", v.coerceIn(0.3f, 1.6f)); com.glasslauncher.tv.ui.Glow.amount = v.coerceIn(0.3f, 1.6f) }
    /** Dock: on focus the whole tile grows ("tile"), only the icon inside the glass ("icon"), or nothing ("off"). */
    var tileZoom: String get() = s("tileZoom", "icon"); set(v) = putS("tileZoom", v)
    /** A very soft glow around the selected icon / poster: "off", "color" (its own colour) or "white". */
    var glow: String get() = s("glow", "off"); set(v) = putS("glow", v)
    /** Hold Home: "recents", "camera" (live camera over any app), "library", "menu" or "off". */
    /** Hold Home → camera: seconds before the corner camera closes on its own (0 = stays until closed). */
    /** Hold Home → camera: which camera opens (its link; blank = the first one in the list). */
    var cornerCamera: String get() = s("cornerCamera", ""); set(v) = putS("cornerCamera", v)
    /** Hold Home → camera: switch to the next camera every this many seconds (0 = stay on one). */
    var cameraCycleSec: Int get() = i("cameraCycleSec", 5); set(v) = putI("cameraCycleSec", if (v <= 0) 0 else v.coerceIn(5, 600))
    /** Doorbell pop-ups from Home Assistant (port 7979, PiPup's request). */
    var doorbellOn: Boolean get() = b("doorbellOn", true); set(v) = putB("doorbellOn", v)
    var doorbellScale: Float get() = f("doorbellScale", 1.0f); set(v) = putF("doorbellScale", v.coerceIn(0.6f, 1.6f))
    var doorbellText: Boolean get() = b("doorbellText", true); set(v) = putB("doorbellText", v)
    /** Optional: the doorbell pop-up only for requests carrying this (header X-Glassio-Token, or ?token=). Empty: anyone at home. */
    var doorbellToken: String get() = s("doorbellToken", ""); set(v) = putS("doorbellToken", v.trim())
    /** The pop-up's ready-made words (title to message) in Glassio's language, until others are chosen. */
    val doorbellWords: Pair<String, String> get() = DOORBELL_WORDS[langNow] ?: (I18n.tr("Front door") to I18n.tr("Someone is at the door"))
    var doorbellTitle: String get() = s("doorbellTitle", doorbellWords.first); set(v) = putS("doorbellTitle", v)
    var doorbellMessage: String get() = s("doorbellMessage", doorbellWords.second); set(v) = putS("doorbellMessage", v)
    /** The doorbell's camera: a saved camera's link, or "" = the one Home Assistant sends. */
    var doorbellCamera: String get() = s("doorbellCamera", ""); set(v) = putS("doorbellCamera", v)
    /** Doorbell: go round the cameras every this many seconds (0 = stay on the doorbell camera). */
    var doorbellCycleSec: Int get() = i("doorbellCycleSec", 0); set(v) = putI("doorbellCycleSec", if (v <= 0) 0 else v.coerceIn(5, 600))
    /** Hold Home → camera: its size (1 = a third of the screen wide). */
    var cameraScale: Float get() = f("cameraScale", 1.0f); set(v) = putF("cameraScale", v.coerceIn(0.6f, 1.6f))
    /** auto | software | hardware: how the cameras' video is decoded (see CamPlayer). */
    var cameraDecoder: String get() = s("cameraDecoder", "auto"); set(v) = putS("cameraDecoder", v)
    /** Multi-view: up to four cameras in one row. The cameras (links) in it; empty = the first four. */
    var multiCams: List<String> get() = list("multiCams"); set(v) = putList("multiCams", v.take(4))
    var multiScale: Float get() = f("multiScale", 1.4f); set(v) = putF("multiScale", v.coerceIn(0.6f, 1.4f))
    /** The menu's Camera opens the cameras page (the whole screen) straight away, not the live card. */
    var cameraMenuFull: Boolean get() = b("cameraMenuFull", false); set(v) = putB("cameraMenuFull", v)
    /** The cameras page: the selected camera's sound plays by itself (only one at a time). */
    var cameraSoundFollows: Boolean get() = b("cameraSoundFollows", false); set(v) = putB("cameraSoundFollows", v)
    /** Multi-view's order: "auto" (one row when it fits at that size, else two by two), "row", "grid" (two by two). */
    var multiLayout: String get() = s("multiLayout", "auto"); set(v) = putS("multiLayout", v)
    /** Seconds it stays (0 = until closed). */
    /** Multi-view picture: "auto" (the cameras' full streams where the TV decodes in hardware), "high", "light". */
    var multiQuality: String get() = s("multiQuality", "high"); set(v) = putS("multiQuality", v)
    var multiSec: Int get() = i("multiSec", 30); set(v) = putI("multiSec", v.coerceIn(0, 600))
    /** On the screensaver: ▲ brings the multi-view up from the bottom. */
    var saverMultiCam: Boolean get() = b("saverMultiCam", true); set(v) = putB("saverMultiCam", v)
    /** Remote buttons (any app): multi-view and the corner camera. 0 = none. */
    var multiKey: Int get() = i("multiKey", 0); set(v) = putI("multiKey", v)
    var cornerKey: Int get() = i("cornerKey", 0); set(v) = putI("cornerKey", v)
    /** Remote buttons that open an app, the Apps folder, the recent apps or an input ([RemoteMap]). */
    var keyMaps: List<String> get() = list("keyMaps"); set(v) = putList("keyMaps", v)
    /** "raw button id=package": the app the TV itself opens for a raw button ([RawKeys]), closed when it is pressed. */
    var rawLaunches: List<String> get() = list("rawLaunches"); set(v) = putList("rawLaunches", v)
    /** A held volume button keeps changing the volume: its steps after the first are made by Glassio, the remote read through TV access ([RawKeys], #155). */
    var volumeHold: Boolean get() = b("volumeHold", false); set(v) = putB("volumeHold", v)
    var doorbellChime: Boolean get() = b("doorbellChime", true); set(v) = putB("doorbellChime", v)
    /** Doorbell straight from Home Assistant (no automation): its link, a long-lived token, and the sensor to watch. */
    var haUrl: String get() = s("haUrl", ""); set(v) = putS("haUrl", v.trim().trimEnd('/'))
    var haToken: String get() = s("haToken", ""); set(v) = putS("haToken", v.trim())
    /** Nuvio Legacy's playback sent to Home Assistant as it happens (event "glassio_nuvio"). */
    var nuvioPush: Boolean get() = b("nuvioPush", false); set(v) = putB("nuvioPush", v)
    /** The key Home Assistant sends with Nuvio's controls (X-Relay-Token), port 9091. */
    var nuvioToken: String get() = s("nuvioToken", ""); set(v) = putS("nuvioToken", v.trim())
    /** Home Assistant's devices ([com.glasslauncher.tv.net.HaHome]): the ones on the menu's Home page (entity ids, in order). */
    var haFavs: List<String> get() = list("haFavs"); set(v) = putList("haFavs", v)
    /** The menu's Home row. */
    var menuHa: Boolean get() = b("menuHa", false); set(v) = putB("menuHa", v)
    /** A card when one of these changes: "entity id<TAB>name to show" lines. */
    var haAlerts: List<String> get() = list("haAlerts"); set(v) = putList("haAlerts", v)
    var haAlertsOn: Boolean get() = b("haAlertsOn", true); set(v) = putB("haAlertsOn", v)
    var haAlertSec: Int get() = i("haAlertSec", 10); set(v) = putI("haAlertSec", v.coerceIn(5, 60))
    var haAlertChime: Boolean get() = b("haAlertChime", true); set(v) = putB("haAlertChime", v)
    /** Every alert's sound (Home Assistant, the doorbell, matches, prayer): its loudness 10-100, quiet hours "off" or "22-7"
     *  (no sound then but for alarms), and the card read out (the TV's own voice). The TV's ("ha" prefix). */
    var haAlertVolume: Int get() = i("haAlertVolume", 80); set(v) = putI("haAlertVolume", v.coerceIn(10, 100))
    var haAlertQuiet: String get() = s("haAlertQuiet", "off"); set(v) = putS("haAlertQuiet", v)
    var haAlertSpeak: Boolean get() = b("haAlertSpeak", false); set(v) = putB("haAlertSpeak", v)
    /** Home Assistant's event glassio_notify shows a card on this TV. */
    var haNotify: Boolean get() = b("haNotify", true); set(v) = putB("haNotify", v)
    /** The picture such a card names ("image") on it too. */
    var haPicture: Boolean get() = b("haPicture", true); set(v) = putB("haPicture", v)
    /** Home Assistant's event glassio_command runs one of the remote buttons' jobs on this TV. */
    var haCommands: Boolean get() = b("haCommands", false); set(v) = putB("haCommands", v)
    /** This TV is a device in Home Assistant (its Mobile App integration): sensors of what it shows and plays, and notify.mobile_app_<tv>. Turned on by linking with the QR code. */
    var haDevice: Boolean get() = b("haDevice", false); set(v) = putB("haDevice", v)
    /** What plays on the TV as a live notification on the phones chosen ([haPhones]: Home Assistant's notify.mobile_app_… names). */
    var haLive: Boolean get() = b("haLive", false); set(v) = putB("haLive", v)
    var haPhones: List<String> get() = list("haPhones"); set(v) = putList("haPhones", v)
    /** "media": songs and anything with a length (films, episodes, videos); "all": whatever an app reports as playing. */
    var haLiveWhat: String get() = s("haLiveWhat", "media"); set(v) = putS("haLiveWhat", v)
    /** The picture of what plays (a film's poster, a song's artwork) goes with the phones' notification. */
    /** A tap on the phones' notification opens the TV's remote ([com.glasslauncher.tv.net.TvRemote]). */
    var haLiveRemote: Boolean get() = b("haLiveRemote", true); set(v) = putB("haLiveRemote", v)
    /** The live notification takes the picture's own colour (an iPhone draws no picture in it). */
    var haLiveColor: Boolean get() = b("haLiveColor", true); set(v) = putB("haLiveColor", v)
    /** The TV's remote as a dashboard inside Home Assistant ([com.glasslauncher.tv.net.HaDash]). */
    var haDash: Boolean get() = b("haDash", true); set(v) = putB("haDash", v)
    /** Which of the dashboard's views a tap opens: "auto" (the touch pad by http, the buttons by https), "touch", "buttons". */
    var haRemoteView: String get() = s("haRemoteView", "auto"); set(v) = putS("haRemoteView", v)
    /** Play / Trailer / settings buttons over a wallpaper plugin's picture of a film or series ([com.glasslauncher.tv.ui.PluginButtons]). */
    var pluginButtons: Boolean get() = b("pluginButtons", true); set(v) = putB("pluginButtons", v)
    /** Among those buttons: the one that opens the plugin's own settings, and the arrow to the next picture (his ask: each on or off). */
    var pluginSettingsBtn: Boolean get() = b("pluginSettingsBtn", false); set(v) = putB("pluginSettingsBtn", v)
    var pluginNextBtn: Boolean get() = b("pluginNextBtn", true); set(v) = putB("pluginNextBtn", v)
    /** The same two buttons over the other backgrounds of your own (any Photos source, Videos): his ask. Off: as before. */
    var bgButtons: Boolean get() = b("bgButtons", true); set(v) = putB("bgButtons", v)
    var haLiveArt: Boolean get() = b("haLiveArt", true); set(v) = putB("haLiveArt", v)
    var haDoorbellEntity: String get() = s("haDoorbellEntity", ""); set(v) = putS("haDoorbellEntity", v.trim())
    var doorbellSec: Int get() = i("doorbellSec", 20); set(v) = putI("doorbellSec", v.coerceIn(5, 300))
    var cameraCornerSec: Int get() = i("cameraCornerSec", 30); set(v) = putI("cameraCornerSec", v.coerceIn(0, 600))
    var homeLong: String get() = s("homeLong", "recents"); set(v) = putS("homeLong", v)
    /** Ask before removing a title from the Library. */
    var libraryConfirm: Boolean get() = b("libraryConfirm", true); set(v) = putB("libraryConfirm", v)
    /** Background video: a new one when each ends (else the same one loops). */
    var bgShuffle: Boolean get() = b("bgShuffle", true); set(v) = putB("bgShuffle", v)
    /** Screensaver as background: "1080" (light behind the glass) or "saver" (the screensaver's quality and its saved videos). */
    var bgAerialQuality: String get() = s("bgAerialQuality", "1080"); set(v) = putS("bgAerialQuality", v)
    /** Background "Photos": where they come from (mine = the backgrounds folder, bing, wallhaven, unsplash). */
    var photoSource: String get() = s("photoSource", "bing").let { if (it == "wallhaven") "commons" else if (it == "reddit") "bing" else it }; set(v) = putS("photoSource", v)
    /** What the photos show (Wallhaven and Unsplash search for it). */
    var photoTopic: String get() = s("photoTopic", "mountains"); set(v) = putS("photoTopic", v)
    /** A new photo every this many seconds (0 = keep the one on screen). */
    var photoEvery: Int get() = i("photoEvery", 60); set(v) = putI("photoEvery", if (v <= 0) 0 else v.coerceIn(30, 86_400))
    /** Photos in a random order (else in the source's order). */
    var photoShuffle: Boolean get() = b("photoShuffle", true); set(v) = putB("photoShuffle", v)
    /** Pexels' own API key (pexels.com/api, free): its videos in the screensaver's collections. The TV's. */
    var pexelsKey: String get() = s("pexelsKey", ""); set(v) = putS("pexelsKey", v.trim())
    var pexelsQuery: String get() = s("pexelsQuery", "aerial"); set(v) = putS("pexelsQuery", v.trim())
    /** Pixabay's free videos (pixabay.com/api): the person's own key; the words are [pexelsQuery], one setting for both. */
    var pixabayKey: String get() = s("pixabayKey", ""); set(v) = putS("pixabayKey", v.trim())
    /**
     * The Wi-Fi widget's QR code for guests (EB, #73): the network's name ("" = the one this TV is on), its password and
     * its kind ("WPA", "WEP", "nopass"). The TV's own, never synced; the password a secret in backups.
     */
    var wifiQrName: String get() = s("wifiQrName", ""); set(v) = putS("wifiQrName", v.trim().take(32))
    var wifiQrPass: String get() = s("wifiQrPass", ""); set(v) = putS("wifiQrPass", v.trim().take(64))
    var wifiQrSec: String get() = s("wifiQrSec", "WPA"); set(v) = putS("wifiQrSec", v)
    /** The person's own Gemini key, for *Your own widget* (GitHub build; the TV's, a secret in backups, never synced). */
    // (Only what a request's header can carry: a pasted key can hold an unseen character or a line break, and the
    // library's complaint about it would quote the key.)
    var geminiKey: String get() = s("geminiKey", ""); set(v) { putS("geminiKey", v.filter { it in '!'..'~' }); AiWidget.keySaved() }
    /** The Matches widget's own keys (optional): football-data.org and API-Football, for leagues ESPN doesn't carry. The TV's. */
    var footballDataKey: String get() = s("footballDataKey", ""); set(v) = putS("footballDataKey", v.trim())
    /** What the Widgets icon in the dock shows when selected: "board" (OK opens the board, as before) or "row" (#73: the
     *  widgets in a row above the dock, like an app's rows; OK still opens the board). */
    var widgetsDockPage: String get() = s("widgetsDockPage", "row"); set(v) = putS("widgetsDockPage", v)
    /** The widgets pinned on the home screen change by themselves: two of the board's at random, every N minutes (0: off). */
    var widgetsPinShuffle: Int get() = i("widgetsPinShuffle", 0); set(v) = putI("widgetsPinShuffle", v)
    /** The row above the dock has its own widgets (set once from the board's). */
    var widgetsRowInit: Boolean get() = b("widgetsRowInit", false); set(v) = putB("widgetsRowInit", v)
    /** The Widgets remote button outside Glassio shows the widgets over the app in front (#73) instead of opening Glassio. */
    var widgetsOverApps: Boolean get() = b("widgetsOverApps", true); set(v) = putB("widgetsOverApps", v)
    /** ▶ at the widgets board's right edge goes back to the home screen (#73). */
    var widgetsEdgeExit: Boolean get() = b("widgetsEdgeExit", false); set(v) = putB("widgetsEdgeExit", v)
    /** Touch on a tablet: "auto" (a touchscreen that isn't a TV), "on", "off" (read at start: Touch.decide). */
    var touchMode: String get() = s("touchMode", "auto"); set(v) = putS("touchMode", v)
    /** A mouse's pointer resting on a dock app or the carousel selects it (his ask, with an air mouse). */
    var mouseHover: Boolean get() = b("mouseHover", true); set(v) = putB("mouseHover", v)
    /** A mouse at the screen's edges on the home screen: up the menu, down the dock's rows then the Library, the sides move the dock. */
    var mouseEdges: Boolean get() = b("mouseEdges", true); set(v) = putB("mouseEdges", v)
    /** A mouse's wheel moves the selection like the remote's arrows. */
    var mouseWheel: Boolean get() = b("mouseWheel", true); set(v) = putB("mouseWheel", v)
    /** Typing started with a mouse's click opens Glassio's own keyboard (the TV's takes only the remote; GlassKeys). */
    var mouseKeyboard: Boolean get() = b("mouseKeyboard", true); set(v) = putB("mouseKeyboard", v)
    /** The letters Glassio's keyboard showed last: "latin", "ar", "fa", "ru"; "" = those of Glassio's language. */
    var mouseKeyboardLayout: String get() = s("mouseKeyboardLayout", ""); set(v) = putS("mouseKeyboardLayout", v)
    /** The widgets' lettering: "apple" (Inter spaced by size, figures of one width) or "plain" (as before). */
    var widgetsType: String get() = s("widgetsType", "apple"); set(v) = putS("widgetsType", v)
    /** The widgets' row at the bottom of the screensaver (EB, #73). */
    var widgetsOnSaver: Boolean get() = b("widgetsOnSaver", false); set(v) = putB("widgetsOnSaver", v)
    /** A game OK'd in the widgets over another app is played there, over it (EB, #73); off: Glassio opens on it. */
    var widgetsGamesOver: Boolean get() = b("widgetsGamesOver", true); set(v) = putB("widgetsGamesOver", v)
    /** The widgets' row over every app of the dock, not only its own icon (a Reddit ask; off: as before). */
    var widgetsRowAlways: Boolean get() = b("widgetsRowAlways", false); set(v) = putB("widgetsRowAlways", v)
    /** ▶ past the dock's last app opens the widgets' board (EB, #73). Off unless turned on (his word, 2026-12-05; it was on). */
    var widgetsEdgeEnter: Boolean get() = b("widgetsEdgeEnter", false); set(v) = putB("widgetsEdgeEnter", v)
    /** ◀ past the dock's first app opens the widgets' board (EB, #73: both ends). Off unless turned on. */
    var widgetsEdgeEnterLeft: Boolean get() = b("widgetsEdgeEnterLeft", false); set(v) = putB("widgetsEdgeEnterLeft", v)
    var apiFootballKey: String get() = s("apiFootballKey", ""); set(v) = putS("apiFootballKey", v.trim())
    /** The screensaver starts with the video the aerial background is showing, and the background goes on with the one the screensaver ended on. */
    var saverSameVideo: Boolean get() = b("saverSameVideo", false); set(v) = putB("saverSameVideo", v)
    /** The screensaver drawn on the home screen itself (no screen of its own): see HomeSaver. */
    // (One player is Glassio's own screensaver: turned on while the type is the TV's screensaver app, which is another
    // process and never plays on the home screen, the type becomes Videos. Before, the row was hidden then and the
    // phone page's switch did nothing: #40.)
    var saverInHome: Boolean get() = b("saverInHome", true); set(v) { putB("saverInHome", v); if (v && saverMode == "system") saverMode = "aerial" }
    /** YouTube links of My videos left out for now (kept in the list, not played). */
    var saverYtOff: List<String> get() = list("saverYtOff"); set(v) = putList("saverYtOff", v)
    /** A TV with less than 3 GB of memory (an onn 4K Pro, a Chromecast HD): what saves memory is on from the start there. */
    private val smallTv by lazy {
        runCatching {
            val mi = android.app.ActivityManager.MemoryInfo().also { (ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
            mi.totalMem < 3L * 1024 * 1024 * 1024
        }.getOrDefault(false)
    }
    /** The background video is let go while Glassio is away (another app, the screensaver), taken again on return. */
    var bgLetGo: Boolean get() = b("bgLetGo", smallTv); set(v) = putB("bgLetGo", v)
    /** An app's single row sits right above the dock (the large clock stays in view) instead of in the middle. */
    var channelsLow: Boolean get() = b("channelsLow", false); set(v) = putB("channelsLow", v)
    var unsplashKey: String get() = s("unsplashKey", ""); set(v) = putS("unsplashKey", v.trim())
    /** Favourite photos: "file name<TAB>place<TAB>credit" lines, each a copy kept in files/photo-favs (the TV's: the
     *  files are on this TV). Photos from → *Favourite photos* (`favs`) plays only them. */
    var photoFavs: List<String> get() = list("photoFavs"); set(v) = putList("photoFavs", v)
    /** The photo source before *Only favourites* was turned on, to go back to. */
    var photoSourceWas: String get() = s("photoSourceWas", ""); set(v) = putS("photoSourceWas", v)
    /** The photo on screen (url, place, credit), so it comes back at once after a restart. */
    var photoLast: String get() = sp("photoLast").getString("photoLast", "") ?: ""; set(v) { sp("photoLast").edit().putString("photoLast", v).apply() }
    /** Your own background: the place / title of the video or photo, like the screensaver. */
    var bgInfo: Boolean get() = b("bgInfo", false); set(v) = putB("bgInfo", v)
    var bgInfoPos: String get() = s("bgInfoPos", "tl"); set(v) = putS("bgInfoPos", v)
    /** Shown for this many seconds after each change (0 = always). */
    var bgInfoSec: Int get() = i("bgInfoSec", 0); set(v) = putI("bgInfoSec", v.coerceIn(0, 600))
    /** What [bgInfoSec] was before the menu's *Clock style* made the info stay for a small clock (0: nothing to put back). */
    var bgInfoSecWas: Int get() = i("bgInfoSecWas", 0); set(v) = putI("bgInfoSecWas", v.coerceIn(0, 600))
    /** Your own background: a large clock in the middle, like a phone's lock screen. */
    var bgClock: Boolean get() = b("bgClock", false); set(v) = putB("bgClock", v)
    /** Your own background: Continue Watching as small glass cards above the dock (off: nothing there, as before). */
    var bgContinue: Boolean get() = b("bgContinue", false); set(v) = putB("bgContinue", v)
    /** With the cards on: an app's own "Continue watching" row shows as cards too, instead of its rows (but the apps in [bgContinueAppsOff]). */
    var bgContinueApps: Boolean get() = b("bgContinueApps", true); set(v) = putB("bgContinueApps", v)
    var bgContinueAppsOff: List<String> get() = list("bgContinueAppsOff"); set(v) = putList("bgContinueAppsOff", v)
    var bgContinueCount: Int get() = i("bgContinueCount", 3).coerceIn(1, 4); set(v) = putI("bgContinueCount", v.coerceIn(1, 4))
    var bgClockSize: Float get() = f("bgClockSize", 0.8f); set(v) = putF("bgClockSize", v.coerceIn(0.6f, 1.6f))
    /** Depth effect: on a photo, what's in front (a mountain, a person) covers the large clock. */
    var bgDepth: Boolean get() = b("bgDepth", true); set(v) = putB("bgDepth", v)
    /** The depth effect as it runs: never on a weak TV (Performance, Lite, Auto's light preset): its model takes memory
     *  a TV of 1-2 GB doesn't have (his ask, after #85). */
    val depthNow: Boolean get() = bgDepth && !lean
    /** Sharp corners for the menu, the dock and the icons (no rounding). */
    var squareCorners: Boolean get() = b("squareCorners", false); set(v) = putB("squareCorners", v)
    /** Large clock: "theme" (glass numerals in the glass themes, black on Black on white) or "white". */
    var bgClockStyle: String get() = s("bgClockStyle", "still"); set(v) = putS("bgClockStyle", v)
    /** The large clock's digits in every look: tall and narrow like Still Glass's (off: the wide ones it had). */
    var bgClockTall: Boolean get() = b("bgClockTall", true); set(v) = putB("bgClockTall", v)
    /** The large clock as an analog one (hands and hour marks, nothing behind them): over your background, and on the screensaver. */
    var bgClockAnalog: Boolean get() = b("bgClockAnalog", false); set(v) = putB("bgClockAnalog", v)
    var saverClockAnalog: Boolean get() = b("saverClockAnalog", false); set(v) = putB("saverClockAnalog", v)
    /** Where the analog clock stands: "move" (on the screensaver another place with each video, like Apple's; over the
     *  background the middle), "middle" (the large clock's place), "left" or "right" (at the side, the same height). */
    var bgClockAnalogPos: String get() = s("bgClockAnalogPos", "move"); set(v) = putS("bgClockAnalogPos", v)
    /** How much of the picture the large clock's glass digits show, 10–100 % (lower: clearer glass, mostly its rim). */
    var bgClockGlass: Int get() = i("bgClockGlass", 10); set(v) = putI("bgClockGlass", v.coerceIn(10, 100))
    /** The large clock's date in white, whatever the time's look. */
    var bgClockDateWhite: Boolean get() = b("bgClockDateWhite", true); set(v) = putB("bgClockDateWhite", v)
    /** The large clock on the screensaver too (Down shows / hides it). */
    var saverBigClock: Boolean get() = b("saverBigClock", false); set(v) = putB("saverBigClock", v)
    /** Lock & release on the screensaver: hold OK on a video to keep it (and again to let it go). */
    var saverLock: Boolean get() = b("saverLock", false); set(v) = putB("saverLock", v)
    /** The screensaver's large clock was left shown (true) or hidden (▲ on the remote). */
    var saverClockShown: Boolean get() = b("saverClockShown", false); set(v) = putB("saverClockShown", v)
    /** The music island at the top of the home screen too (when Music mode is off). */
    var islandHome: Boolean get() = b("islandHome", true); set(v) = putB("islandHome", v)
    /** The locked videos (their ids). */
    var saverLocked: List<String> get() = list("saverLocked"); set(v) = putList("saverLocked", v)
    /** Videos never shown again, as "id<TAB>title" (hold OK on one in the screensaver, with *Hold OK asks*). */
    var saverHidden: List<String> get() = list("saverHidden"); set(v) = putList("saverHidden", v)
    /** Hold OK on a screensaver video: off = locks it (as always), on = a small menu: keep it, or never show it again. */
    var saverHoldMenu: Boolean get() = b("saverHoldMenu", true); set(v) = putB("saverHoldMenu", v)
    /** Only the locked videos play (when there are some). */
    var saverLockedOnly: Boolean get() = b("saverLockedOnly", false); set(v) = putB("saverLockedOnly", v)
    /** Large clock: moved up (negative) or down, as a part of the screen's height. */
    var bgClockOffset: Float get() = f("bgClockOffset", -0.1f); set(v) = putF("bgClockOffset", v.coerceIn(-0.2f, 0.3f))
    /** My video / My picture: go round the others in the folder (else the chosen one stays). */
    var bgVideoShuffle: Boolean get() = b("bgVideoShuffle", false); set(v) = putB("bgVideoShuffle", v)
    /**
     * Videos as the background (one choice since "My video" and "Screensaver" were merged): "all" the videos of the
     * library (the collections and My videos, as the screensaver has them) or only "mine" (My videos: the folder,
     * the links, YouTube). "One video" is bgMode "video" (the chosen one, looping).
     */
    var bgVideos: String get() = s("bgVideos", "all"); set(v) = putS("bgVideos", v)

    /**
     * Once: "My video" with *Shuffle my videos* (the folder's videos one after another) is "Videos · My videos" now.
     * "My video" without it stays as it is ("One video").
     */
    /**
     * Balanced and Quality left *Where* as Performance or Lite had set it ("Only on the carousel"): the slides then stood
     * still while the dock was selected, with nothing chosen by the person (his report). Once, at the start: put back
     * where a mode other than those two is in use, unless the person set it.
     */
    fun fixAutoplayWhere() {
        if (b("autoplayWhereFixed", false)) return
        // (Not on Custom: chosen there by hand, before choices were kept apart in perfOwn.)
        if (heroAutoplayWhere == "carousel" && perfMode in setOf("quality", "balanced", "auto") && "heroAutoplayWhere" !in perfOwn &&
            !(perfMode == "auto" && deviceTier() == "performance")) {
            heroAutoplayWhere = "always"; Glog.i("Carousel: slides change on their own again with the dock selected (left by a lighter mode)")
        }
        putB("autoplayWhereFixed", true)
    }

    fun mergeVideos() {
        val k = "videosMerged"
        if (sp(k).getBoolean(k, false)) return
        if (bgMode == "video" && bgVideoShuffle) { bgVideos = "mine"; bgMode = "aerial" }
        sp(k).edit().putBoolean(k, true).apply()
    }
    var bgImageShuffle: Boolean get() = b("bgImageShuffle", false); set(v) = putB("bgImageShuffle", v)
    /** App lock: your own reminder under the digits (anything, the code itself too), and whether it shows. */
    var lockHintOn: Boolean get() = b("lockHintOn", false); set(v) = putB("lockHintOn", v)
    var lockHint: String get() = s("lockHint", ""); set(v) = putS("lockHint", v)
    /** The info over your background, like the screensaver's: style, which lines, corner, how long. */
    var bgInfoStyle: String get() = s("bgInfoStyle", "netflix"); set(v) = putS("bgInfoStyle", v)
    var bgInfoClock: Boolean get() = b("bgInfoClock", false); set(v) = putB("bgInfoClock", v)
    var bgInfoDate: Boolean get() = b("bgInfoDate", false); set(v) = putB("bgInfoDate", v)
    var bgInfoWeather: Boolean get() = b("bgInfoWeather", false); set(v) = putB("bgInfoWeather", v)
    /** Pictures kept on the TV for the Photos background (oldest go first), in MB. */
    var photoCacheMb: Int get() = i("photoCacheMb", 1024); set(v) = putI("photoCacheMb", v.coerceIn(100, 8192))
    /** Apps that ask for the 4-digit code when opened from Glassio. */
    var lockedApps: List<String> get() = list("lockedApps"); set(v) = putList("lockedApps", v)
    // Channels (Settings → Channels): an app's rows (Continue watching, New…) in the carousel's place while it is selected.
    var channelsOn: Boolean get() = b("channelsOn", true); set(v) = putB("channelsOn", v)
    /** Rows shown at once (1 or 2); the others come in with Up / Down. */
    var channelsRows: Int get() = i("channelsRows", 2).coerceIn(1, 2); set(v) = putI("channelsRows", v.coerceIn(1, 2))
    /** Cards that fit across a row at first (wide cards; posters are narrower, so more of them show). */
    var channelsCards: Int get() = i("channelsCards", 3); set(v) = putI("channelsCards", v.coerceIn(3, 8))
    /** The selected card's soft light, like the Library's: off, white or in the card's own colour. */
    var channelsGlow: String get() = s("channelsGlow", "color"); set(v) = putS("channelsGlow", v)
    /** Behind the rows: the Library's grey page, or the selected card's picture blurred (like the music page). */
    var channelsBg: String get() = s("channelsBg", "blur"); set(v) = putS("channelsBg", v)
    /** The page behind the music apps, an idle player and the inputs: "grey", "glassio" (Glassio's soft lights) or "carousel" (the carousel's picture, blurred). */
    var stagePageBg: String get() = s("stagePageBg", "carousel"); set(v) = putS("stagePageBg", v)

    // ---- Search (Settings → Continue Watching & Library → Search). Off: nothing of it exists anywhere.
    var searchOn: Boolean get() = b("searchOn", true); set(v) = putB("searchOn", v)
    /** Its icon in the dock (the search bar comes up in the carousel's place while it is selected). */
    var searchDock: Boolean get() = b("searchDock", true); set(v) = putB("searchDock", v)
    var searchMovies: Boolean get() = b("searchMovies", true); set(v) = putB("searchMovies", v)
    var searchSeries: Boolean get() = b("searchSeries", true); set(v) = putB("searchSeries", v)
    /**
     * OK on a title: "list" (where to watch it), "first" (the first place in the list's order, at once), or one
     * app's key (a service's package, or NuvioLaunch's key: "legacy", "stremio" …): straight into that app, the
     * list when it can't open the title.
     */
    var searchOk: String get() = s("searchOk", "list"); set(v) = putS("searchOk", v)
    /** The streaming services' apps in the list (Netflix, Apple TV …), and the ones left out (packages). */
    var searchServices: Boolean get() = b("searchServices", true); set(v) = putB("searchServices", v)
    var searchServicesOff: List<String> get() = list("searchServicesOff"); set(v) = putList("searchServicesOff", v)
    /** Nuvio, its forks and Stremio in the list, and the ones left out (NuvioLaunch's keys: "legacy", "stremio" …). */
    var searchPlayers: Boolean get() = b("searchPlayers", true); set(v) = putB("searchPlayers", v)
    var searchPlayersOff: List<String> get() = list("searchPlayersOff"); set(v) = putList("searchPlayersOff", v)
    /** A Nuvio app from the search: its page for the title (false) or playing at once where the app can (true). */
    /** Play starts the title itself ([BestSource]): the best source for this TV in Stremio, a Nuvio app's own pick; off: its page opens. */
    var playAtOnce: Boolean get() = b("playAtOnce", true); set(v) = putB("playAtOnce", v)
    /** What the internet line gave when it was last measured, in Mbit/s (0: never). The TV's. */
    var lineMbps: Int get() = i("lineMbps", 0); set(v) = putI("lineMbps", v)
    /** What it gave in its weaker moments (four fifths of the time it was more), and when it was measured (hours since 1970). */
    var lineLowMbps: Int get() = i("lineLowMbps", 0); set(v) = putI("lineLowMbps", v)
    var lineAt: Int get() = i("lineAt", 0); set(v) = putI("lineAt", v)
    /** The best source: suited to this TV (its screen, its decoders, its line), and the line measured by itself once a week. */
    var srcFit: Boolean get() = b("srcFit", true); set(v) = putB("srcFit", v)
    var srcLineAuto: Boolean get() = b("srcLineAuto", true); set(v) = putB("srcLineAuto", v)
    /** What comes first among the sources ([SourceRank.Rules.first]): "best", "small" or "addon". */
    var srcFirst: String get() = s("srcFirst", "best"); set(v) = putS("srcFirst", v)
    /** The sound's language asked for among the sources ("": the title's own): its code in [I18n.LANGS]. */
    var srcTongue: String get() = s("srcTongue", ""); set(v) = putS("srcTongue", v)
    /** With [playAtOnce]: Play shows the title's sources and the person picks one (Stremio plays it), in place of the best one starting by itself. */
    var playChoose: Boolean get() = b("playChoose", false); set(v) = putB("playChoose", v)
    /** With [playAtOnce]: the app a title opens in picks the source by its own rules; Glassio looks for none (his ask 2026-12-15). */
    var playApp: Boolean get() = b("playApp", false); set(v) = putB("playApp", v)
    /** *What Play does*, in one word: "page" (the title's page opens), "best" (its best source starts), "app" (the app's own pick starts) or "choose". */
    var playDoes: String get() = if (!playAtOnce) "page" else if (playChoose) "choose" else if (playApp) "app" else "best"; set(v) { playAtOnce = v != "page"; playChoose = v == "choose"; playApp = v == "app" }
    var searchNuvioPlay: Boolean get() = b("searchNuvioPlay", true); set(v) = putB("searchNuvioPlay", v)
    /** Only titles that one of the services' apps on this TV has. */
    var searchMine: Boolean get() = b("searchMine", false); set(v) = putB("searchMine", v)
    /** A film or series in the search: "poster" (tall) or "card" (wide, its backdrop). The name and the rest are inside the picture either way. */
    var searchShape: String get() = s("searchShape", "poster"); set(v) = putS("searchShape", v)
    /** The bar starts empty each time the search is opened (true), or keeps what was typed last. */
    var searchFresh: Boolean get() = b("searchFresh", true); set(v) = putB("searchFresh", v)
    /** Before anything is typed: what is popular this week (needs the TMDB token). */
    // (Off from the start on a small TV: the search page comes up lighter, with nothing until you type.)
    var searchTrending: Boolean get() = b("searchTrending", !smallTv); set(v) = putB("searchTrending", v)
    /** A title's rating, the number alone, faint, in its line with the year and Film / Series. */
    var searchRating: Boolean get() = b("searchRating", true); set(v) = putB("searchRating", v)
    /** The selected title's details beside its row's name: the carousel's line of facts and its best source's badges (his ask 2026-12-15). */
    var searchInfo: Boolean get() = b("searchInfo", true); set(v) = putB("searchInfo", v)
    /** In the list of places: "services" first (default) or the Nuvio apps and Stremio first ("players"). */
    var searchOrder: String get() = s("searchOrder", "players"); set(v) = putS("searchOrder", v)
    /** Videos from YouTube under the titles, and the app one opens in: "auto" (SmartTube when it is there, else YouTube) or a package. */
    var searchYoutube: Boolean get() = b("searchYoutube", true); set(v) = putB("searchYoutube", v)
    var searchYoutubeApp: String get() = s("searchYoutubeApp", "auto"); set(v) = putS("searchYoutubeApp", v)
    /** Songs: SoundCloud's tracks and a way into Spotify's own search; the apps left out ("spotify", "soundcloud"). */
    var searchMusic: Boolean get() = b("searchMusic", true); set(v) = putB("searchMusic", v)
    var searchCardSize: String get() = s("searchCardSize", "large"); set(v) = putS("searchCardSize", v)
    var searchFirstRow: String get() = s("searchFirstRow", "titles"); set(v) = putS("searchFirstRow", v)
    var searchMore: Boolean get() = b("searchMore", true); set(v) = putB("searchMore", v)
    var searchStay: Boolean get() = b("searchStay", false); set(v) = putB("searchStay", v)
    var searchMusicStay: Boolean get() = b("searchMusicStay", true); set(v) = putB("searchMusicStay", v)
    var searchMusicOff: List<String> get() = list("searchMusicOff"); set(v) = putList("searchMusicOff", v)
    /** A Search row in the side menu. */
    var menuSearch: Boolean get() = b("menuSearch", false); set(v) = putB("menuSearch", v)
    /** "Manage from phone" in the side menu: the phone page's QR code in two presses (#33). */
    var menuPhone: Boolean get() = b("menuPhone", false); set(v) = putB("menuPhone", v)
    /** *Sleep timer* in the side menu: OK goes to the next time (15 min … 2 h, then off). */
    var menuSleep: Boolean get() = b("menuSleep", true); set(v) = putB("menuSleep", v)
    /** The menu's *All apps* row: the Apps folder, every app on the TV (a Reddit ask, as in Projectivy). */
    var menuApps: Boolean get() = b("menuApps", false); set(v) = putB("menuApps", v)
    /** The menu's *VPN* row (on / off and its country) and *Clean and speed up* row. */
    var menuVpn: Boolean get() = b("menuVpn", false); set(v) = putB("menuVpn", v)
    var menuClean: Boolean get() = b("menuClean", false); set(v) = putB("menuClean", v)
    /** Ask Glassio in the menu (GitHub build, only with a Gemini key). */
    var menuAsk: Boolean get() = b("menuAsk", false); set(v) = putB("menuAsk", v)
    /** Gemini's helpers (GitHub build, only with a Gemini key): the search by description, Picked for you in the
     *  Library, a line on a finished match's alert. */
    var searchAi: Boolean get() = b("searchAi", true); set(v) = putB("searchAi", v)
    var libraryAi: Boolean get() = b("libraryAi", true); set(v) = putB("libraryAi", v)
    var matchesAi: Boolean get() = b("matchesAi", true); set(v) = putB("matchesAi", v)
    /** The words searched before (newest first, one a line), and whether they are kept at all. */
    var searchRecent: Boolean get() = b("searchRecent", true); set(v) = putB("searchRecent", v)
    var searchHistory: List<String> get() = list("searchHistory"); set(v) = putList("searchHistory", v)
    /** Stremio from the search: "list" (the add-ons' sources, chosen here), "first" (the first that fits the rules), "page" (its own page). */
    var stremioSources: String get() = s("stremioSources", "list"); set(v) = putS("stremioSources", v)
    /** The rules for Stremio's sources: 0 = any, else 2160 / 1080 / 720 (that quality first, then the nearest below). */
    var stremioQuality: Int get() = i("stremioQuality", 0); set(v) = putI("stremioQuality", v)
    /** Largest file in GB, 0 = no limit. */
    var stremioMaxGb: Int get() = i("stremioMaxGb", 0); set(v) = putI("stremioMaxGb", v)
    /** "any", "prefer" or "avoid" HDR / Dolby Vision. */
    var stremioHdr: String get() = s("stremioHdr", "prefer"); set(v) = putS("stremioHdr", v)
    var stremioNoCam: Boolean get() = b("stremioNoCam", true); set(v) = putB("stremioNoCam", v)
    /** Torrents among the sources. Off by default: Stremio on a TV plays them only with its streaming server running (seen: connection refused without it). */
    var stremioP2p: Boolean get() = b("stremioP2p", false); set(v) = putB("stremioP2p", v)
    /** Add-ons whose sources are left out (their manifest addresses). */
    var stremioAddonsOff: List<String> get() = list("stremioAddonsOff"); set(v) = putList("stremioAddonsOff", v)
    /** Up to three rows one above the other ("stack"), or one row in the middle that Up / Down switch ("single"). */
    var channelsLayout: String get() = s("channelsLayout", "single"); set(v) = putS("channelsLayout", v)
    var channelsGlowSize: Float get() = f("channelsGlowSize", 0.3f); set(v) = putF("channelsGlowSize", v.coerceIn(0.3f, 1.6f))
    /** The app's name over the rows: white, or in its icon's colour ("icon"). */
    var channelsLabel: String get() = s("channelsLabel", "icon"); set(v) = putS("channelsLabel", v)
    /** Hue: the lights take the colour of the card selected in the rows. */
    var channelsHue: Boolean get() = b("channelsHue", false); set(v) = putB("channelsHue", v)
    /** The music app that played last (the TV's own Play button brings that one back). */
    var musicLastPkg: String get() = s("musicLastPkg", ""); set(v) = putS("musicLastPkg", v)
    /** Music apps that show their rows (like other apps) when selected in the dock, instead of their player. */
    var channelsMusicRowApps: List<String> get() = list("channelsMusicRowApps"); set(v) = putList("channelsMusicRowApps", v)
    /** One Inputs icon in the dock: the TV's inputs above it (like the Music icon's music apps). */
    /** The Store icon in the dock (Get apps' apps as cards; GitHub build). */
    var storeDock: Boolean get() = b("storeDock", true); set(v) = putB("storeDock", v)
    var inputsIcon: Boolean get() = b("inputsIcon", false); set(v) = putB("inputsIcon", v)
    /** Inputs left out of the Inputs icon's page, and its order (ids as "input:…"). */
    var inputsHidden: List<String> get() = list("inputsHidden"); set(v) = putList("inputsHidden", v)
    var inputsOrder: List<String> get() = list("inputsOrder"); set(v) = putList("inputsOrder", v)
    /** The island: a song name too long for it scrolls by (else it is shortened with "…"). */
    var islandMarquee: Boolean get() = b("islandMarquee", true); set(v) = putB("islandMarquee", v)
    /** The open island: the time, the date and the weather beside the bars (above the song when its name is long). */
    var islandOpenInfo: Boolean get() = b("islandOpenInfo", true); set(v) = putB("islandOpenInfo", v)
    /** The open island: a name too long for it scrolls by, as in the small island (off: shortened with …). */
    var islandOpenMarquee: Boolean get() = b("islandOpenMarquee", true); set(v) = putB("islandOpenMarquee", v)
    /** Seconds a paused song stays in the island before it goes (0 at once, -1 never; #49). */
    /** After a crash, its report goes without asking (off: the next start asks, with the report to read first). */
    // (Never by itself any more, his ask 2026-12-05: after a crash the next start asks, as it did by default.)
    var crashAutoSend: Boolean get() = false; set(v) = putB("crashAutoSend", v)
    /**
     * An HEVC video failed to decode on this TV (#40, #53: a Fire TV's green screensaver): from then on the background
     * and the screensaver play only H.264 files here (Amazon's collection, HEVC only, is left out). The TV's own; set
     * back from Settings → Background & screensaver (*HEVC videos*).
     */
    var hevcFailed: Boolean get() = b("hevcFailed", false); set(v) = putB("hevcFailed", v)
    var islandPausedSec: Int get() = i("islandPausedSec", 20); set(v) = putI("islandPausedSec", v)
    /**
     * The shuffle button (player, island, menu) has a second press: the song playing starts again when it ends
     * (off → shuffle → this song again → off). Off: the button only turns shuffle on and off, as before.
     */
    var shuffleRepeat: Boolean get() = b("shuffleRepeat", true); set(v) = putB("shuffleRepeat", v)
    /**
     * A song's words beside the player, in time with it (see data/Lyrics.kt). Off until asked for: the song's name
     * and artist go to LRCLIB to find them. The player's lyrics button and Settings → Music & app rows set it.
     */
    var lyricsOn: Boolean get() = b("lyricsOn", true); set(v) = putB("lyricsOn", v)
    /** A YouTube app's video shows as its song and artist (the title's "Artist - Song", without "(Official Video)"), #140. */
    var ytSongNames: Boolean get() = b("ytSongNames", true); set(v) = putB("ytSongNames", v)
    /** With Lyrics on: the words also show over the video screensaver while a song plays (not the posters or trailers). */
    var lyricsSaver: Boolean get() = b("lyricsSaver", true); set(v) = putB("lyricsSaver", v)
    /** The lyrics sources switched off (keys of Lyrics.SOURCES, with commas; empty = all are asked). */
    var lyricsSourcesOff: String get() = s("lyricsSourcesOff", ""); set(v) = putS("lyricsSourcesOff", v)
    /** The lyrics' translation under each line, by Gemini (GitHub build; only with a Gemini key, so on by default). */
    var lyricsTranslate: Boolean get() = b("lyricsTranslate", true); set(v) = putB("lyricsTranslate", v)
    /** The language the lyrics are put into ("" = Glassio's own). */
    var lyricsTranslateTo: String get() = s("lyricsTranslateTo", ""); set(v) = putS("lyricsTranslateTo", v)
    /** (Subreddit wallpapers, removed in 4.7.3: the two keys stay so a backup still restores; nothing reads them. A saved source "reddit" reads as Bing.) */
    var photoSubreddit: String get() = s("photoSubreddit", "EarthPorn"); set(v) = putS("photoSubreddit", v.trim())
    var redditAppId: String get() = s("redditAppId", ""); set(v) = putS("redditAppId", v.trim())
    /** With your own background: no shade along the left side (the carousel keeps it, its text needs it). */
    var sideShadeOff: Boolean get() = b("sideShadeOff", true); set(v) = putB("sideShadeOff", v)
    /** The carousel's dark shades (left, behind the title and buttons, and bottom, above the dock): "on" or "off". */
    var carouselShade: String get() = s("carouselShade", "on"); set(v) = putS("carouselShade", v)
    /** Backups carry the sign-ins and keys (to move them to another TV). Off: they stay on each TV. */
    var backupSignIns: Boolean get() = b("backupSignIns", true); set(v) = putB("backupSignIns", v)
    /** How bright the blurred card behind the rows is, in % (100: as it was). */
    var channelsBlurBri: Int get() = i("channelsBlurBri", 150); set(v) = putI("channelsBlurBri", v.coerceIn(50, 150))
    /** A music app selected with nothing playing: its player (its icon and Play). Off: its rows, or the carousel. */
    var musicIdleOn: Boolean get() = b("musicIdleOn", true); set(v) = putB("musicIdleOn", v)
    /** Music apps without that idle player (when it is on for the others). */
    var musicIdleOffApps: List<String> get() = list("musicIdleOffApps"); set(v) = putList("musicIdleOffApps", v)
    /** Apps whose rows don't show. */
    var channelsOffApps: List<String> get() = list("channelsOffApps"); set(v) = putList("channelsOffApps", v)
    /** "app=other app" lines: the dock app shows the other app's rows (its own: "app=app"). See Channels.sourceOf. */
    var channelsFrom: List<String> get() = list("channelsFrom"); set(v) = putList("channelsFrom", v)
    /** Rows that don't show ("package|name"), and your order of the rows. */
    var channelsHidden: List<String> get() = list("channelsHidden"); set(v) = putList("channelsHidden", v)
    var channelsOrder: List<String> get() = list("channelsOrder"); set(v) = putList("channelsOrder", v)
    var lockCode: String get() = s("lockCode", "0000"); set(v) = putS("lockCode", v.filter { it.isDigit() }.take(4).padStart(4, '0'))

    /** Existing installs skip the first-run setup (it is for new TVs). */
    fun firstRun() { if (!dev.contains("setupDone")) putB("setupDone", dev.all.size > 8) }

    /** Testing over adb (see DevHooks): key=value — true/false, a number, or text; lists with \n. */
    /** QA: a setting as if it was never saved (its default again). */
    fun debugUnset(k: String) { val sp = sp(k); if (sp.contains(k)) { sp.edit().remove(k).apply(); wrote(k) } }

    fun debugSet(kv: String) {
        val k = kv.substringBefore('='); val v = kv.substringAfter('=')
        when {
            v == "true" || v == "false" -> putB(k, v == "true")
            v.toIntOrNull() != null && !k.endsWith("Pick") -> putI(k, v.toInt())
            v.toFloatOrNull() != null && v.contains('.') -> putF(k, v.toFloat())
            else -> putS(k, v.replace("\\n", "\n"))
        }
    }

    // ---- System
    var interceptHome: Boolean get() = b("interceptHome", true); set(v) = putB("interceptHome", v)
    /** The play build: the person read what the accessibility service is for and agreed (it does nothing before). */
    var a11yConsent: Boolean get() = b("a11yConsent", false); set(v) = putB("a11yConsent", v)
    /** The play build showed what its accessibility service is for on the home screen once (agreed or not). */
    var a11yAsked: Boolean get() = b("a11yAsked", false); set(v) = putB("a11yAsked", v)
    /** Opens Glassio when the TV starts (needs the "display over other apps" right, given over ADB). */
    var bootStart: Boolean get() = b("bootStart", true); set(v) = putB("bootStart", v)
    /** Manage from phone: minutes the page stays on after you leave that screen (0 = stops at once). */
    var phoneMinutes: Int get() = i("phoneMinutes", 180); set(v) = putI("phoneMinutes", v.coerceIn(0, 720))
    /** The phone page always on, with the same address and code (a web app on the phone's home screen keeps working). On by default (his choice). */
    var phoneAlways: Boolean get() = b("phoneAlways", true); set(v) = putB("phoneAlways", v)
    /** Settings' search shows the phone page's QR code while nothing is typed (#33). */
    var searchPhoneQr: Boolean get() = b("searchPhoneQr", true); set(v) = putB("searchPhoneQr", v)
    /** App language, a key of I18n.LANGS. */
    /**
     * Glassio's language: the TV's own when it is one of Glassio's and none was chosen (his ask: "auto", the default),
     * else the one chosen. [lang] is what is saved ("auto" or a code), [langNow] the language in use.
     */
    var lang: String get() = s("lang", "auto"); set(v) { putS("lang", v); I18n.lang = langNow }
    val langNow: String get() = lang.let { if (it == "auto") I18n.deviceLang() else it }
    /** The first-run setup was finished (or skipped with Later). */
    var setupDone: Boolean get() = b("setupDone", false); set(v) = putB("setupDone", v)
    /** The What's new tour last seen (WhatsNew.ID). */
    var tourSeen: Int get() = i("tourSeen", 0); set(v) = putI("tourSeen", v)
}

/** The city in the TV's time zone's name ("America/New_York" → "New York"), or "" for zones without one (UTC). */
fun zoneCity(zone: String = java.util.TimeZone.getDefault().id): String =
    zone.takeIf { '/' in it && !it.startsWith("Etc/") }?.substringAfterLast('/')?.replace('_', ' ').orEmpty()
