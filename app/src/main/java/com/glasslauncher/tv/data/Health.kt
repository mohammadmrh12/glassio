package com.glasslauncher.tv.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.glasslauncher.tv.GlassApp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Glassio watching, repairing and reporting itself (his plan of 2026-11-30, built after "ادمج النظام الذكي"):
 *
 *  1. **Measures** (both builds, read only): a watch on the main thread (stuck for 5 s: its stack is kept), why
 *     Android ended Glassio last time (`ApplicationExitInfo`: ANR, native crash, low memory), memory once a minute,
 *     frame times by place (while something moves and at rest, [frame]), video errors ([MediaLog]).
 *  2. **Reports without a crash**: each problem once per version and signature ([offer]); the home screen asks first,
 *     with *Always* and *Never* (`autoReports`); sent with the kind, so the relay labels it `auto-error`.
 *  3. **Repairs**: the checks on Settings → System → *Health* ([checks]) with a fix each (the GitHub build through
 *     the TV's shell, the Play build opens the TV's own page), and **safe mode** after two crashes within a minute
 *     of starting ([startCheck]): the carousel as the background, no One player, the changes of the last minutes
 *     before the first crash undone, a note with *Back to normal*. Never turns back on what the person turned off.
 *  4. **Self-tuning** (GitHub build only, Auto or Lite, `selfTune`): when moves are slow for a while, one step down
 *     a ladder of performance settings ([LADDER]), measured again and undone when it didn't help, a step back up
 *     after days of smoothness. Never a setting the person set ([Settings.perfOwn]). Kept in the TV's own `tuned`
 *     file (never in a backup or a sync), listed on *What Glassio adjusted* with *Put it back*.
 *
 * Costs nothing to see: no frame is drawn for it, its watch wakes once a second, memory once a minute; TV access is
 * only ever used when a fix is asked for.
 */
object Health {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("health", Context.MODE_PRIVATE)
    private fun tunedPrefs(ctx: Context) = ctx.getSharedPreferences("tuned", Context.MODE_PRIVATE)
    private fun version() = com.glasslauncher.tv.BuildConfig.VERSION_NAME

    // ---- Events (in memory, for the Health page) ----

    class Event(val at: Long, val kind: String, val title: String, val detail: String)
    val events = mutableStateListOf<Event>()
    fun event(kind: String, title: String, detail: String = "") {
        val e = Event(System.currentTimeMillis(), kind, title, detail)
        android.os.Handler(android.os.Looper.getMainLooper()).post { events.add(0, e); while (events.size > 40) events.removeAt(events.lastIndex) }
        Glog.i("Health: $title" + if (detail.isNotBlank()) " · " + detail.lineSequence().first().take(220) else "")
    }

    // ---- Reports without a crash ----

    /** A problem to report: its kind (the relay's list), a title (the issue's), what was found, a signature; [items]: the
     *  problems in it (a day's digest), as the relay counts them per TV. */
    class Offer(val kind: String, val title: String, val detail: String, val signature: String, val items: String = "")
    val offers = mutableStateListOf<Offer>()

    fun signature(kind: String, key: String): String =
        java.security.MessageDigest.getInstance("SHA-1").digest("$kind|$key".toByteArray()).joinToString("") { "%02x".format(it) }.take(12)

    // (The most serious first: the digest's kind and order.)
    private val SEVERITY = listOf("safemode", "anr", "native", "oom", "lowmem", "stall", "video", "repair", "focus")

    /**
     * A problem found: kept with the day's others and reported together (his ask: one report a day, not one per
     * problem). The same problem again only counts up. Never with *Never*; a problem already in a report of this version
     * is not reported again. Nothing here while the screen draws: a few lines in a file.
     */
    fun offer(ctx: Context, kind: String, title: String, detail: String, key: String) {
        val st = (ctx.applicationContext as? GlassApp)?.settings ?: return
        if (st.autoReports == "never") return
        val sig = signature(kind, key)
        val p = prefs(ctx)
        synchronized(this) {
            val list = pending(ctx)
            val now = System.currentTimeMillis()
            val have = list.firstOrNull { it.optString("s") == sig }
            if (have != null) { have.put("n", have.optInt("n", 1) + 1).put("l", now); savePending(ctx, list); return }
            // (Already in a report that reached the relay, for this version: not again.)
            if (p.getBoolean("sent:${version()}:$sig", false)) return
            // (More than eight different ones in a day: the least serious makes room for a more serious one, and what
            // has no room is counted and said in the report; never silently lost.)
            if (list.size >= 8) {
                fun rank(k: String) = SEVERITY.indexOf(k).let { if (it < 0) 99 else it }
                val least = list.maxWith(compareBy<JSONObject> { rank(it.optString("k")) }.thenBy { -it.optInt("n", 1) })
                if (rank(kind) >= rank(least.optString("k"))) { p.edit().putInt("digestMore", p.getInt("digestMore", 0) + 1).apply(); return }
                list.remove(least); p.edit().putInt("digestMore", p.getInt("digestMore", 0) + least.optInt("n", 1)).apply()
            }
            list += JSONObject().put("v", version()).put("s", sig).put("k", kind).put("t", title.take(120)).put("d", detail.take(2500)).put("f", now).put("l", now).put("n", 1)
            savePending(ctx, list)
        }
        release(ctx)
    }

    // (Only this version's: a problem kept from before an update is the old build's (its signature too), and would be
    // counted as the new version's.)
    private fun pending(ctx: Context): MutableList<JSONObject> = runCatching {
        val a = JSONArray(prefs(ctx).getString("digest", "[]")); (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("v") == version() }.toMutableList()
    }.getOrDefault(mutableListOf())
    private fun savePending(ctx: Context, l: List<JSONObject>) = prefs(ctx).edit().putString("digest", JSONArray(l).toString()).apply()

    /**
     * The day's problems as one report, when it is time: ten minutes after the first (what comes with it, a stall
     * before an ANR, goes in the same report), and a day after the last report.
     */
    /** QA (`digest_now`): the day's report goes now, whatever the waits say. */
    fun releaseNow(ctx: Context) { prefs(ctx).edit().putLong("digestAt", 0L).putLong("digestTried", 0L).apply(); release(ctx, force = true) }

    fun release(ctx: Context, force: Boolean = false) {
        val o: Offer = synchronized(this) {
            val list = pending(ctx)
            if (list.isEmpty()) return
            val now = System.currentTimeMillis()
            val p = prefs(ctx)
            if (!force && (now - list.minOf { it.optLong("f") } < 10 * 60_000L || now - p.getLong("digestAt", 0L) < 20 * 3_600_000L)) return
            // (Not again while one is up or on its way; an hour after one that didn't go (no network, the relay down).)
            if (offers.isNotEmpty() || now - p.getLong("digestTried", 0L) < 3_600_000L) return
            p.edit().putLong("digestTried", now).apply()
            val more = p.getInt("digestMore", 0)
            val sorted = list.sortedBy { SEVERITY.indexOf(it.optString("k")).let { i -> if (i < 0) 99 else i } }
            val hm = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.ENGLISH)
            val detail = buildString {
                // (The frames first: the relay keeps the first 4,000 characters.)
                append("Frames while moving, by screen: ").append(framesSummary()).append("\n\n")
                val room = (3200 / sorted.size).coerceAtLeast(450)
                sorted.forEach { j ->
                    append("■ ").append(j.optString("t")).append(" (").append(j.optString("k")).append(", ×").append(j.optInt("n", 1))
                        .append(", ").append(hm.format(java.util.Date(j.optLong("f")))).append(if (j.optInt("n", 1) > 1) " – " + hm.format(java.util.Date(j.optLong("l"))) else "").append(")\n")
                    append(j.optString("d").take(room)).append("\n\n")
                }
                if (more > 0) append("And ").append(more).append(" more reports of other problems, not listed.")
            }
            val items = JSONArray(sorted.map { JSONObject().put("sig", it.optString("s")).put("kind", it.optString("k")).put("title", it.optString("t")).put("count", it.optInt("n", 1)) }).toString()
            val first = sorted.first()
            val title = if (sorted.size == 1) first.optString("t") else "${sorted.size} problems: " + sorted.joinToString("; ") { it.optString("t") }.take(150)
            // (Kept until it reaches the relay: digestSent clears what went. Cancelled, it waits for tomorrow.)
            Offer(first.optString("k"), title, detail, first.optString("s"), items)
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post { if (offers.none { it.signature == o.signature }) offers.add(o) }
    }

    /** The digest reached the relay: what was in it goes, each marked sent for this version, and the next waits a day. */
    fun digestSent(ctx: Context, o: Offer) {
        val sigs = runCatching { JSONArray(o.items).let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("sig") } } }.getOrDefault(listOf(o.signature)).toSet()
        synchronized(this) {
            val p = prefs(ctx); val e = p.edit()
            sigs.forEach { e.putBoolean("sent:${version()}:$it", true) }
            e.putLong("digestAt", System.currentTimeMillis()).putInt("digestMore", 0).apply()
            savePending(ctx, pending(ctx).filter { it.optString("s") !in sigs })
        }
    }
    /** Shown and not sent (Cancel, Not now): kept, asked again tomorrow. */
    fun digestLater(ctx: Context) { prefs(ctx).edit().putLong("digestAt", System.currentTimeMillis()).apply() }
    /** *Never*: nothing kept. */
    fun digestDrop(ctx: Context) { synchronized(this) { savePending(ctx, emptyList()); prefs(ctx).edit().putInt("digestMore", 0).apply() } }

    /** How the screens moved since Glassio started: the share of slow frames while something moved, and the worst. */
    fun framesSummary(): String = frames.entries.filter { it.value.moving >= 60 }.sortedByDescending { it.value.moving }
        .joinToString(" · ") { (place, f) -> "$place ${f.movingSlow * 100 / f.moving.coerceAtLeast(1)}% slow of ${f.moving}, worst ${f.worstMs} ms" }
        .ifBlank { "too few moves to tell" }

    /** [offer] from code without a context (the app's own). */
    fun offerApp(kind: String, title: String, detail: String, key: String) { appCtx?.let { offer(it, kind, title, detail, key) } }

    // ---- The main thread's watch ----

    @Volatile private var pong = android.os.SystemClock.uptimeMillis()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    // (A ping is waiting on the main thread since [sentAt]; cleared when it runs.)
    private val waiting = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var sentAt = 0L
    private val ping = Runnable { pong = android.os.SystemClock.uptimeMillis(); waiting.set(false) }
    @Volatile var stalls = 0; private set

    private fun watchMain(app: GlassApp) = Bg.io("glass-health") {
        var reported = false
        var summary = ""
        val am = app.getSystemService(android.app.ActivityManager::class.java)
        while (true) {
            kotlinx.coroutines.delay(1_000)
            // Where Glassio is, kept by Android with its exit record: an ANR or a native crash read at the next start
            // says on which screen it happened (setProcessStateSummary, 128 bytes at most).
            if (android.os.Build.VERSION.SDK_INT >= 30) { val s = "at=$place".take(120); if (s != summary) { summary = s; runCatching { am.setProcessStateSummary(s.toByteArray()) } } }
            val now = android.os.SystemClock.uptimeMillis()
            // A new ping whenever none is waiting: the late one is measured from when it was sent, never from the
            // last answer (this thread itself running late, at a busy start, read as a stuck screen and then never
            // posted again).
            if (!waiting.get()) { reported = false; waiting.set(true); sentAt = now; main.post(ping); continue }
            val late = now - sentAt
            if (late >= 5_000 && !reported) {
                reported = true; stalls++
                val stack = android.os.Looper.getMainLooper().thread.stackTrace
                val text = stack.take(40).joinToString("\n") { "  at $it" }
                val key = stack.firstOrNull { it.className.startsWith("com.glasslauncher") }?.let { "${it.className}.${it.methodName}" } ?: stack.firstOrNull()?.toString().orEmpty()
                // (The log line carries the first line only: the system's frame it was in, then Glassio's own frame that
                // led there, which is what says where to look (#149's log had "Bitmap.nativeCreate" and nothing else).)
                val own = stack.firstOrNull { it.className.startsWith("com.glasslauncher") || it.className.length <= 4 }
                event("stall", "The screen stopped answering for ${late / 1000} s", (if (own != null && own !== stack.firstOrNull()) "  at ${stack.firstOrNull()} ← $own\n" else "") + text)
                // (Kept on disk too: when Android then closes Glassio (an ANR), its own trace of the main thread may be
                // missing (#66), and this is all that says where it was stuck.)
                runCatching { stallFile(app).writeText("${System.currentTimeMillis()}\n$place\n${late / 1000}\n$text") }
                // (Not offered when only the system's own code is in it (#90: a Fire TV short of memory, the window
                // manager answering a finished frame 5 s late): nothing in Glassio to change. Kept in the log.)
                if (!systemOnly(stack)) offer(app, "stall", "The screen stopped answering for a few seconds", "Main thread stuck for ${late / 1000} s:\n$text", key)
                if (isGpuHang(stack.firstOrNull()?.toString().orEmpty())) gpuHung(app, "The screen waited ${late / 1000} s for the GPU")
            }
        }
    }

    /** A stack with nothing but the system's code in it (Android, Java, the TV maker's framework). */
    internal fun systemOnly(stack: Array<StackTraceElement>): Boolean = stack.isNotEmpty() && stack.all { f ->
        SYSTEM_CODE.any { f.className.startsWith(it) } }
    private val SYSTEM_CODE = listOf("android.", "java.", "javax.", "dalvik.", "libcore.", "sun.", "com.android.", "amazon.", "com.amazon.", "jdk.internal.")

    /** The main thread's block of an ANR trace (its line starts with `"main" `), or "". */
    internal fun mainThreadOf(trace: String): String =
        Regex("(?m)^\"main\" .*").find(trace)?.let { m -> trace.substring(m.range.first).substringBefore("\n\n") }.orEmpty().take(2500)
    private fun stallFile(ctx: Context) = java.io.File(ctx.filesDir, "last-stall.txt")
    /** The stuck main thread Glassio's own watch saw in the [within] ms before [at], or null; the file is used once. */
    private fun stallBefore(ctx: Context, at: Long, within: Long = 120_000): String? {
        val f = stallFile(ctx)
        val l = runCatching { f.readText() }.getOrNull()?.split('\n', limit = 4) ?: return null
        runCatching { f.delete() }
        val t = l.getOrNull(0)?.toLongOrNull() ?: return null
        if (at - t !in 0..within) return null
        return "(Glassio's own watch, ${(at - t) / 1000} s before: stuck ${l.getOrNull(2)} s at ${l.getOrNull(1)})\n" + l.getOrNull(3).orEmpty().take(2500)
    }

    /**
     * A TV with little memory set to keep many pictures ready (Quality, or Custom at the large caches): more than it
     * can hold, and Glassio may stop answering (#66: a 2.3 GB TV on Quality, 0.5 GB free, an ANR). Null when fine.
     */
    fun heavyForThisTv(ctx: Context, st: com.glasslauncher.tv.data.Settings): String? {
        val total = runCatching { android.app.ActivityManager.MemoryInfo().also { ctx.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }.totalMem }.getOrDefault(0L)
        if (total <= 0L || total >= 3L * 1024 * 1024 * 1024) return null
        val heavy = st.perfMode == "quality" || (st.perfMode == "custom" && st.memTier >= 2 && st.prefetchDepth > 3)
        // (4K videos on the screensaver or behind: a weak TV's GPU hung on them, #67 #68.)
        val video4k = st.saverQuality.startsWith("4K") || (st.bgMode == "aerial" && st.bgAerialQuality == "saver" && st.saverQuality.startsWith("4K"))
        val gb = "%.1f GB".format(total / 1073741824.0)
        val mode = I18n.tr(if (st.perfMode == "quality") "Quality" else "Custom with large caches")
        return if (!heavy && !video4k) null else listOfNotNull(I18n.say("This TV has {n} of memory", gb), if (heavy) I18n.say("Performance is on {n}", mode) else null,
            if (video4k) I18n.tr("The videos are 4K") else null).joinToString(" · ")
    }

    // ---- Why Android ended Glassio last time ----

    private fun readExits(app: GlassApp) = Bg.io("glass-health-exits") {
        if (android.os.Build.VERSION.SDK_INT < 30) return@io
        val am = app.getSystemService(android.app.ActivityManager::class.java)
        val p = prefs(app)
        val seen = p.getLong("exitsSeen", 0L)
        // (Only what happened since this version was installed: at the first start of a new version every exit Android
        // still kept was read as new, and a crash of a week before came up as a report, his TCL and #66-#68.)
        val installed = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val list = runCatching { am.getHistoricalProcessExitReasons(app.packageName, 0, 10) }.getOrNull().orEmpty().filter { it.timestamp > maxOf(seen, installed) }
        if (list.isEmpty()) return@io
        p.edit().putLong("exitsSeen", list.maxOf { it.timestamp }).apply()
        for (x in list.sortedBy { it.timestamp }) {
          // (When it happened, and the version then: a report says whether it is about this version.)
          val whenAt = " · " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(x.timestamp)) + " on " + com.glasslauncher.tv.BuildConfig.VERSION_NAME
          val where = whenAt + runCatching { x.processStateSummary?.let { String(it) } }.getOrNull().orEmpty().let { if (it.isBlank()) "" else " · $it" } +
            (heavyForThisTv(app, app.settings)?.let { " · $it" } ?: "")
          // Closed for memory or for not answering on a TV set heavier than it holds: a word on the screen, once (#66).
          if (x.reason == android.app.ApplicationExitInfo.REASON_ANR || x.reason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY) heavyForThisTv(app, app.settings)?.let {
              if (!p.getBoolean("heavyTold", false)) { p.edit().putBoolean("heavyTold", true).apply()
                  main.postDelayed({ com.glasslauncher.tv.Notice.toast(app, com.glasslauncher.tv.data.I18n.tr("Glassio ran short of memory on this TV: Settings → System → Health → Settings for this TV")) }, 6000) }
          }
          when (x.reason) {
            android.app.ApplicationExitInfo.REASON_ANR -> {
                // The main thread's part of the trace (the rest is every other thread).
                val trace = runCatching { x.traceInputStream?.bufferedReader()?.use { r -> r.readText().take(60_000) } }.getOrNull().orEmpty()
                // (No trace from Android (some TVs give none, #66): what Glassio's own watch saw just before, if anything.)
                // (The main thread's own block: its line starts with "main" (#69 took another thread's `group="main"`,
                // a download in the background, for it).
                val mainPart = mainThreadOf(trace).ifBlank { stallBefore(app, x.timestamp).orEmpty() }
                val key = Regex("at (com\\.glasslauncher[^(]+)").find(mainPart)?.groupValues?.get(1) ?: x.description.orEmpty().take(60)
                event("anr", "Glassio didn't answer (ANR)$where", x.description.orEmpty() + "\n" + mainPart)
                offer(app, "anr", "Glassio didn't answer and Android closed it (ANR)$where", "${x.description.orEmpty()}\n\n$mainPart", key)
                if (isGpuHang(x.description.orEmpty()) || isGpuHang(mainPart.lineSequence().firstOrNull { it.trimStart().startsWith("at ") }.orEmpty())) gpuHung(app, "Android closed Glassio: the GPU hung")
            }
            android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> {
                event("native", "Glassio closed in native code$where", x.description.orEmpty())
                offer(app, "native", "Glassio closed in native code (a decoder or the GPU)$where", x.description.orEmpty() + "\n" + DeviceFacts.line(app), x.description.orEmpty().take(80))
            }
            android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> {
                // Closed while on screen (or just behind a window): a problem. Closed in the background, Android making
                // room for the app in use: what it does with any app on a small TV, not counted (#71: 0-83 MB, behind).
                // (Foreground or visible only: with the Home button service bound, a Glassio behind another app is a
                // "foreground service" (125), which is no "on screen".)
                val seen = x.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
                    x.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
                event("lowmem", "Android closed Glassio for memory" + (if (seen) "" else " (in the background)") + where, "PSS ${x.pss / 1024} MB")
                val n = if (seen) (p.getInt("lowmem", 0) + 1).also { p.edit().putInt("lowmem", it).apply() } else 0
                if (n >= 3) offer(app, "lowmem", "Android keeps closing Glassio for memory", "Closed for memory $n times · last PSS ${x.pss / 1024} MB, RSS ${x.rss / 1024} MB\n" +
                    "The minute before: ${p.getString("memParts", "").orEmpty().ifBlank { "not known" }}\n" + DeviceFacts.line(app), "lowmem")
            }
            android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> event("cpu", "Android closed Glassio for using too much$where", x.description.orEmpty())
            else -> {}
          }
        }
    }

    // ---- Memory, once a minute ----

    class Mem(val at: Long, val pssMb: Int, val javaMb: Int, val nativeMb: Int, val freeMb: Int, val low: Boolean)
    val memory = java.util.concurrent.ConcurrentLinkedDeque<Mem>()

    private fun watchMemory(app: GlassApp) = Bg.io("glass-health-mem") {
        val am = app.getSystemService(android.app.ActivityManager::class.java)
        var lowSeen = false; var manySeen = false
        while (true) {
            val rt = Runtime.getRuntime()
            val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val pss = (android.os.Debug.getPss() / 1024).toInt()
            val m = Mem(System.currentTimeMillis(), pss, ((rt.totalMemory() - rt.freeMemory()) / 1048576).toInt(),
                (android.os.Debug.getNativeHeapAllocatedSize() / 1048576).toInt(), (mi.availMem / 1048576).toInt(), mi.lowMemory)
            memory.addFirst(m); while (memory.size > 60) memory.pollLast()
            // What Glassio's memory is made of, kept on disk each minute: a report after Android closed Glassio for memory
            // says what held it the minute before (#85: a TV of 1.5 GB, closed 7 times, nothing to go by).
            val parts = memParts(app)
            prefs(app).edit().putString("memParts", "${java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(java.util.Date())} $parts").apply()
            // (Far more threads than Glassio has (60-80 on the Streamer): which ones, said once, before Android refuses the next one, #156.)
            if (!manySeen && Thread.activeCount() > 250) { manySeen = true; Glog.w("Health: Glassio holds many threads · " + DeviceFacts.processFacts(app).substringBefore('\n')) }
            // (The day's problems go out when it is time: checked once a minute.)
            release(app)
            runCatching { DeviceFacts.lineWatch(app) }.onFailure { Glog.w("Line speed", it) }
            if (mi.lowMemory && !lowSeen) { lowSeen = true; event("lowmem", "The TV is low on memory", "${m.freeMb} MB free, Glassio ${m.pssMb} MB · $parts") } else if (!mi.lowMemory) lowSeen = false
            kotlinx.coroutines.delay(60_000)
        }
    }

    /** Glassio's memory by part, in one line: the pictures' caches, the page pictures and glass copies, the depth model,
     *  Java / native / graphics, threads, the widgets and live cameras. Only sizes and counts. */
    /** The last minute's note of what Glassio held, with its time ([memParts]): for the crash file. */
    fun lastParts(ctx: Context): String = prefs(ctx).getString("memParts", "").orEmpty()
    fun memParts(app: GlassApp): String = runCatching {
        val mb = { b: Long -> "${b / 1048576}" }
        val mc = runCatching { coil3.SingletonImageLoader.get(app).memoryCache }.getOrNull()
        val (pages, pageBytes) = com.glasslauncher.tv.ui.BakeCache.bytes()
        val dm = android.os.Debug.MemoryInfo().also { android.os.Debug.getMemoryInfo(it) }
        val gfx = dm.getMemoryStat("summary.graphics")?.toLongOrNull()?.let { it / 1024 } ?: -1
        val java = dm.getMemoryStat("summary.java-heap")?.toLongOrNull()?.let { it / 1024 } ?: -1
        val nat = dm.getMemoryStat("summary.native-heap")?.toLongOrNull()?.let { it / 1024 } ?: -1
        val w = com.glasslauncher.tv.ui.Widgets.list(app.settings)
        val depthAgo = com.glasslauncher.tv.ui.Depth.lastRunAt.let { if (it == 0L) "never" else "${(System.currentTimeMillis() - it) / 60_000} min ago" }
        "pictures ${mc?.let { mb(it.size) } ?: "?"}/${mc?.let { mb(it.maxSize) } ?: "?"} MB · pages $pages (${mb(pageBytes)} MB) · glass ${mb(com.glasslauncher.tv.ui.GlassCache.bytes())} MB" +
            " · depth model ran $depthAgo · java $java native $nat graphics $gfx MB · threads ${Thread.activeCount()}" +
            " · widgets ${w.size} (cameras ${w.count { it.kind == "camera" }}) · tier ${app.settings.memTier} ${app.settings.perfMode}"
    }.getOrElse { "(${it.javaClass.simpleName})" }

    // ---- Frames, by place ----

    /** Where the screen is (set by MainActivity / the home screen): home, settings, library, saver. */
    @Volatile var place = "home"
    /** The last key (frames within 1.5 s of one count as "while something moves"). */
    @Volatile var keyAt = 0L
    class Frames { @Volatile var all = 0; @Volatile var slow = 0; @Volatile var moving = 0; @Volatile var movingSlow = 0; @Volatile var worstMs = 0 }
    val frames = java.util.concurrent.ConcurrentHashMap<String, Frames>()
    // The self-tuning's window: moving frames on the home screen.
    @Volatile private var winAll = 0
    @Volatile private var winSlow = 0

    /** One frame drawn, [ms] long (from FrameMetrics, on its own thread). */
    fun frame(ms: Float) {
        val f = frames.getOrPut(place) { Frames() }
        val slow = ms > 34f
        val moving = android.os.SystemClock.uptimeMillis() - keyAt < 1_500
        f.all++; if (slow) f.slow++
        if (moving) { f.moving++; if (slow) f.movingSlow++; if (place == "home") { winAll++; if (slow) winSlow++ } }
        if (ms > f.worstMs) f.worstMs = ms.toInt()
    }

    // ---- Safe mode ----

    @Volatile var safeMode = mutableStateOf(false)

    /** From the uncaught-exception handler: a crash in the first minute of a start counts towards safe mode. */
    fun crashed(ctx: Context) {
        val up = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()
        if (up > 60_000) return
        val p = prefs(ctx)
        val times = p.getString("early", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() } + System.currentTimeMillis()
        p.edit().putString("early", times.takeLast(4).joinToString(",")).commit()
    }

    /** At start, after the settings: two early crashes within 15 minutes → safe mode. */
    fun startCheck(app: GlassApp) {
        val p = prefs(app)
        safeMode.value = p.getBoolean("safe", false)
        val times = p.getString("early", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        val now = System.currentTimeMillis()
        val recent = times.filter { now - it < 15 * 60_000L }
        if (recent.size < 2 || safeMode.value) return
        val st = app.settings
        val first = recent.min()
        // What changed in the minutes before the first crash (a look, a background that doesn't play here…).
        val undo = changes(app).filter { it.at in (first - 5 * 60_000L)..first && it.key !in NOT_UNDONE && !NOT_UNDONE_PREFIX.any { x -> it.key.startsWith(x) } }
        p.edit().putBoolean("safe", true).putString("early", "").putString("safeWas", JSONObject()
            .put("bgMode", st.bgMode).put("saverInHome", st.saverInHome).toString())
            .putString("safeUndid", undo.joinToString("\n") { it.key }).commit()
        undo.reversed().forEach { st.restoreRaw(it.key, it.old) }
        st.bgMode = "carousel"; st.saverInHome = false
        safeMode.value = true
        event("safemode", "Safe mode: Glassio closed twice right after starting", "Undone: " + undo.joinToString(", ") { it.key }.ifBlank { "nothing" })
        val crash = runCatching { java.io.File(app.filesDir, "last-crash.txt").readText().take(2500) }.getOrNull().orEmpty()
        offer(app, "safemode", "Glassio closed twice right after starting (safe mode)", "Undone: ${undo.joinToString(", ") { it.key }.ifBlank { "nothing" }}\n\n$crash", Report.signatureOf(crash).ifBlank { "safemode" })
    }

    /** What safe mode undid (for its note). */
    fun safeUndid(ctx: Context): List<String> = prefs(ctx).getString("safeUndid", "").orEmpty().lines().filter { it.isNotBlank() }

    /** *Back to normal*: the background and One player as they were (the undone changes stay undone). */
    fun leaveSafeMode(app: GlassApp) {
        val p = prefs(app)
        runCatching { JSONObject(p.getString("safeWas", "{}")!!) }.getOrNull()?.let { j ->
            j.optString("bgMode").takeIf { it.isNotBlank() }?.let { app.settings.bgMode = it }
            if (j.has("saverInHome")) app.settings.saverInHome = j.optBoolean("saverInHome")
        }
        p.edit().putBoolean("safe", false).remove("safeWas").apply()
        safeMode.value = false
        event("safemode", "Back to normal after safe mode")
    }
    fun stayInSafeMode(app: GlassApp) { prefs(app).edit().putBoolean("safe", false).apply(); safeMode.value = false }

    // The last changes of settings (for safe mode), kept in the TV's own file.
    class Change(val key: String, val old: String, val at: Long)
    private val NOT_UNDONE = setOf("tourSeen", "settingsNewFor", "settingsNewSeen", "widgets", "menuRowOrder", "perfOwn", "hevcFailed", "photoFavs", "settingsLastCat", "libraryTab")
    private val NOT_UNDONE_PREFIX = listOf("settingsLast", "lastRow", "qa")
    /** A setting safe mode may undo (the others aren't noted at all). */
    fun undoable(k: String) = k !in NOT_UNDONE && NOT_UNDONE_PREFIX.none { k.startsWith(it) }
    private val changeLock = Any()
    @Volatile private var appCtx: Context? = null
    fun ctxOrNull(): Context? = appCtx
    /** From [Settings]: [key] is about to change from [old] (its stored form, "" when it wasn't stored). */
    fun noteChange(key: String, old: String) {
        val ctx = appCtx ?: return
        synchronized(changeLock) {
            val p = prefs(ctx)
            val arr = runCatching { JSONArray(p.getString("changes", "[]")) }.getOrDefault(JSONArray())
            val keep = JSONArray()
            for (i in maxOf(0, arr.length() - 19) until arr.length()) keep.put(arr.get(i))
            keep.put(JSONObject().put("k", key).put("o", old).put("t", System.currentTimeMillis()))
            p.edit().putString("changes", keep.toString()).apply()
        }
    }
    private fun changes(ctx: Context): List<Change> = runCatching {
        val arr = JSONArray(prefs(ctx).getString("changes", "[]")); (0 until arr.length()).map { arr.getJSONObject(it).let { j -> Change(j.getString("k"), j.getString("o"), j.getLong("t")) } }
    }.getOrDefault(emptyList())

    // ---- Repairs counted (a repair needed again and again is a problem to report) ----

    fun repaired(ctx: Context, what: String, detail: String = "") {
        event("repair", "Repaired: $what", detail)
        val p = prefs(ctx); val day = System.currentTimeMillis() / 86_400_000L
        val k = "rep:$what"; val was = p.getString(k, "").orEmpty().split(':')
        val n = if (was.getOrNull(0)?.toLongOrNull() == day) (was.getOrNull(1)?.toIntOrNull() ?: 0) + 1 else 1
        p.edit().putString(k, "$day:$n").apply()
        if (n == 2) offer(ctx, "repair", "Glassio had to repair the same thing twice in a day: $what", detail + "\n" + DeviceFacts.line(ctx), what)
    }

    // ---- Start ----

    fun start(app: GlassApp) {
        // (Sent marks of older versions are of no use: dropped once at the start.)
        Bg.io("glass-health-old") { prefs(app).let { p -> val old = p.all.keys.filter { it.startsWith("sent:") && !it.startsWith("sent:${version()}:") }
            if (old.isNotEmpty()) p.edit().apply { old.forEach { remove(it) } }.apply() } }
        appCtx = app
        watchMain(app)
        readExits(app)
        watchMemory(app)
        if (!Store.PLAY) watchTuning(app)
    }

    // ---- The checks (Settings → System → Health) ----

    /** ok | problem | off (the person's choice: never turned on by Glassio) | info. */
    class Check(val title: String, val state: String, val detail: String, val fixLabel: String = "", val fix: (() -> String)? = null)

    /** Blocking; off the main thread. Never makes a TV-access connection itself (that's what a fix is for). */
    fun checks(app: GlassApp): List<Check> = buildList {
        val st = app.settings
        val shell = LocalShell
        // The Home button service.
        val svcOn = SystemSetup.homeKeyOn(app)
        val svcRuns = com.glasslauncher.tv.HomeKeyService.instance != null
        add(when {
            svcOn && svcRuns -> Check("Home button service", "ok", "On and running")
            svcOn -> Check("Home button service", "problem", "Switched on in the TV's settings but not running (the TV stopped it)",
                if (Store.PLAY) "Open the TV's page" else "Start it again") {
                if (!Store.PLAY && SystemSetup.enableHomeKey(app)) { repaired(app, "Home button service"); "Started again" }
                else { SystemSetup.openTvSettings(app, android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS); "The TV's page is open" } }
            else -> Check("Home button service", "off", "Off: Home opens the TV's own home. Turn it on in Settings → System if you want it")
        })
        // TV access (the TV's own adb).
        val worked = shell.worked(app)
        add(when {
            shell.promptUp || shell.asking() -> Check("TV access (ADB)", "problem", "The TV's \"Allow USB debugging?\" window is waiting for an answer: answer it on the TV")
            shell.declined -> Check("TV access (ADB)", "off", "Not allowed on the TV (Cancel was pressed)", "Ask again") { shell.retryNow(); if (SystemSetup.adb(app, ask = true)) "TV access works" else "The TV didn't allow it" }
            worked -> Check("TV access (ADB)", "ok", "Works (it is only used when needed)", "Test it") { if (SystemSetup.adb(app, ask = false)) "TV access works" else { shell.retryNow(); "The TV didn't answer: tried again later by itself" } }
            !SystemSetup.developerOn(app) -> Check("TV access (ADB)", "off", "Developer options or USB debugging are off on the TV")
            else -> Check("TV access (ADB)", "info", "Never used yet", "Try it") { if (SystemSetup.adb(app, ask = true)) "TV access works" else "The TV didn't allow it" }
        })
        if (!worked) add(Check("What needs TV access", "info", "Recent apps, the TV's inputs, buttons the TV keeps for itself, Close the app in front, CPU in the menu, starting Glassio's own compile"))
        // Notification access (the music island and player).
        if (st.musicOn) {
            val access = com.glasslauncher.tv.data.NowPlaying.hasAccess(app)
            add(when {
                access && com.glasslauncher.tv.data.NowPlaying.track.value == null -> Check("Notification access (music)", "info", "Allowed. No song is playing now", "Connect again") {
                    android.service.notification.NotificationListenerService.requestRebind(android.content.ComponentName(app, com.glasslauncher.tv.data.MusicListener::class.java)); repaired(app, "notification access"); "Asked Android to connect it again" }
                access -> Check("Notification access (music)", "ok", "Allowed and connected")
                else -> Check("Notification access (music)", "off", "Not allowed: the island and the player can't see songs", if (Store.PLAY) "Open the TV's page" else "Allow it") {
                    if (!Store.PLAY && com.glasslauncher.tv.data.NowPlaying.grant(app)) "Allowed" else { SystemSetup.openTvSettings(app, "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"); "The TV's page is open" } }
            })
        }
        // The home app and the screensaver.
        add(if (SystemSetup.isHomeApp(app)) Check("Default home app", "ok", "Glassio")
            else Check("Default home app", "off", "Another app is the TV's home: the Home button service takes Home to Glassio", if (Store.PLAY) "" else "Make Glassio the home app") { if (SystemSetup.makeHomeApp(app)) "Glassio is the home app" else "The TV didn't allow it" })
        if (com.glasslauncher.tv.saver.HomeSaver.wanted(st)) add(if (SystemSetup.isScreensaver(app)) Check("TV's screensaver", "ok", "Glassio's")
            else Check("TV's screensaver", "info", "Another app is the TV's screensaver (One player still shows on the home screen)"))
        // Opening with the TV (needs "Display over other apps").
        if (st.bootStart) add(if (android.provider.Settings.canDrawOverlays(app)) Check("Open Glassio when the TV starts", "ok", "Allowed")
            else Check("Open Glassio when the TV starts", "problem", "\"Display over other apps\" is off, so the TV can't open Glassio at start", if (Store.PLAY) "Open the TV's page" else "Allow it") {
                if (!Store.PLAY && LocalShell.run(app, "appops set ${app.packageName} SYSTEM_ALERT_WINDOW allow").isSuccess) { repaired(app, "display over other apps"); "Allowed" }
                else { SystemSetup.openTvSettings(app, android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION); "The TV's page is open" } })
        // The phone page.
        if (st.phoneAlways) add(if (com.glasslauncher.tv.net.PhoneHost.byName(app) != null) Check("Manage from phone", "ok", "Its page is up")
            else Check("Manage from phone", "problem", "Its page should always be up and isn't", "Start it") { if (com.glasslauncher.tv.net.PhoneHost.start(app) != null) { repaired(app, "phone page"); "Started" } else "No network" })
        // Home Assistant.
        if (st.haUrl.isNotBlank()) { val s0 = com.glasslauncher.tv.net.HaWatch.status
            add(Check("Home Assistant", if (s0 == "Connected" || s0 == "Not set up") "ok" else if ("token" in s0.lowercase()) "problem" else "info", s0)) }
        // Storage and memory.
        val free = runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes / 1048576 }.getOrDefault(-1L)
        add(if (free in 0..499) Check("Storage", "problem", "Only $free MB free on the TV", "Empty Glassio's caches") { app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }; repaired(app, "storage"); "Caches emptied" }
            else Check("Storage", "ok", if (free >= 0) "${free / 1024} GB free" else "Unknown"))
        // Settings heavier than this TV holds: back to what fits it (#66).
        heavyForThisTv(app, st)?.let { why -> add(Check("Settings for this TV", "problem", why + " · " + I18n.tr("More pictures kept ready than it can hold, and Glassio may stop answering"),
            "Use Recommended for this TV") {
                st.recommendedMode()
                // (Auto keeps 4K videos on a TV of 2.6-3 GB: they go to 1080p here, kept as chosen.)
                if (st.saverQuality.startsWith("4K")) { st.saverQuality = "1080-SDR"; st.ownPerf("saverQuality") }
                "Recommended for this TV is on" }) }
        memory.peekFirst()?.let { m -> add(Check("RAM", if (m.low) "problem" else "ok", "Glassio ${m.pssMb} MB · the TV has ${m.freeMb} MB free" + if (m.low) " · Memory is low" else "")) }
        add(Check("Background work", if (Bg.failures > 0) "info" else "ok", if (Bg.failures > 0) "${Bg.failures} jobs stopped with an error since Glassio started (in the log)" else "No errors"))
        if (stalls > 0) add(Check("The screen answering", "problem", "Stopped answering for 5 s or more $stalls times since Glassio started"))
    }

    // ---- Self-tuning (GitHub build) ----

    /** One step each, in this order: things ready ahead, the glass copies, the pictures, the blur, the slides. */
    class Step(val key: String, val name: String, val down: (Settings) -> String?, val read: (Settings) -> String, val write: (Settings, String) -> Unit)
    val LADDER = listOf(
        Step("prefetchDepth", "Slides prepared ahead", { s -> if (s.prefetchDepth > 3) "3" else if (s.prefetchDepth > 2) "2" else null }, { "${it.prefetchDepth}" }, { s, v -> s.prefetchDepth = v.toInt() }),
        // (Never taken as a step down by the tuning: only by gpuHung, when the TV's graphics hung over a video.)
        Step("videoGlass", "Glass over the video", { null }, { it.videoGlass }, { s, v -> s.videoGlass = v }),
        Step("glassRes", "Glass copies", { s -> if (s.glassRes > 480) "480" else null }, { "${it.glassRes}" }, { s, v -> s.glassRes = v.toInt() }),
        Step("imageQuality", "Picture quality", { s -> if (s.imageQuality == "max") "high" else null }, { it.imageQuality }, { s, v -> s.imageQuality = v }),
        // (Not the glass blur: it is a look chosen per profile, not a performance setting the person can mark as theirs.)
        Step("transitionMs", "Slide length", { s -> if (s.transitionMs > 600) "600" else null }, { "${it.transitionMs}" }, { s, v -> s.transitionMs = v.toInt() }),
    )
    /** A step taken: what it changed, from what, when, how slow moves were before, and whether it is still on trial. */
    /** [rule]: made by a rule for this TV (RemoteRules: its id), [name] what it says; [old] is then the stored form. */
    class Tuned(val key: String, val old: String, val new: String, val at: Long, val slowBefore: Float, val trial: Boolean, val rule: String = "", val name: String = "", val profile: Int = 0)
    fun tuned(ctx: Context): List<Tuned> = runCatching {
        val arr = JSONArray(tunedPrefs(ctx).getString("steps", "[]"))
        (0 until arr.length()).map { arr.getJSONObject(it).let { j -> Tuned(j.getString("k"), j.getString("o"), j.getString("n"), j.getLong("t"), j.getDouble("b").toFloat(), j.optBoolean("trial"), j.optString("r"), j.optString("m"), j.optInt("p")) } }
    }.getOrDefault(emptyList())
    internal fun saveTuned(ctx: Context, l: List<Tuned>) = tunedPrefs(ctx).edit().putString("steps", JSONArray().apply {
        l.forEach { put(JSONObject().put("k", it.key).put("o", it.old).put("n", it.new).put("t", it.at).put("b", it.slowBefore.toDouble()).put("trial", it.trial).put("r", it.rule).put("m", it.name).put("p", it.profile)) } }.toString()).apply()

    /** Can it adjust now: GitHub build, the switch on, Auto or Lite. */
    fun tunes(st: Settings) = !Store.PLAY && st.selfTune && (st.perfMode == "auto" || st.perfMode == "lite")

    private fun watchTuning(app: GlassApp) = Bg.io("glass-tune") {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            val st = app.settings
            if (!tunes(st) || winAll < 600) continue
            val slow = winSlow.toFloat() / winAll
            winAll = 0; winSlow = 0
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { tuneOnce(app, slow) }
        }
    }

    /** One evaluation with the share of slow frames while moving on the home screen ([slow], 0..1). */
    internal fun tuneOnce(app: GlassApp, slow: Float) = synchronized(tuneLock) { tuneOnceLocked(app, slow) }
    private fun tuneOnceLocked(app: GlassApp, slow: Float) {
        val st = app.settings
        // Not in the first 15 minutes after an install or update: the new build runs in the interpreter until it is
        // compiled, every frame is slow then, and a step taken then looked like it helped once the compile landed.
        val updated = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        if (System.currentTimeMillis() - updated < 15 * 60_000L && slow > 0f) return
        // (The GPU's change (gpuHung) is not a step of this ladder: left aside, kept in front of the steps.)
        val all = tuned(app)
        // (Rules' changes are no steps either: kept as they are.)
        val gpu = all.filter { it.key == "videoGlass" || it.rule.isNotEmpty() }
        val l = all.filter { it.key != "videoGlass" && it.rule.isEmpty() }.toMutableList()
        val trial = l.lastOrNull()?.takeIf { it.trial }
        val now = System.currentTimeMillis()
        when {
            // A step on trial: kept when moves got clearly smoother, else undone.
            trial != null -> {
                val step = LADDER.firstOrNull { it.key == trial.key }
                if (slow <= trial.slowBefore * 0.85f) {
                    l[l.lastIndex] = Tuned(trial.key, trial.old, trial.new, trial.at, trial.slowBefore, false)
                    event("tune", "Kept: ${step?.name ?: trial.key} ${trial.old} → ${trial.new}", "Slow frames while moving ${pct(trial.slowBefore)} → ${pct(slow)}")
                } else {
                    if (trial.key !in st.perfOwn) step?.write?.invoke(st, trial.old)
                    l.removeAt(l.lastIndex)
                    event("tune", "Undone: ${step?.name ?: trial.key} (no smoother)", "${pct(trial.slowBefore)} → ${pct(slow)}")
                }
            }
            // Moves slow for this long: the next step down.
            slow > 0.20f -> {
                val step = LADDER.firstOrNull { it.key !in st.perfOwn && l.none { t -> t.key == it.key } && it.down(st) != null } ?: return
                val old = step.read(st); val new = step.down(st) ?: return
                step.write(st, new)
                l += Tuned(step.key, old, new, now, slow, true)
                event("tune", "Adjusted: ${step.name} $old → $new", "Slow frames while moving: ${pct(slow)}")
            }
            // Smooth for three days since the last step kept: one step back up.
            slow < 0.06f && l.isNotEmpty() && now - l.last().at > 3 * 86_400_000L -> {
                val t = l.removeAt(l.lastIndex)
                if (t.key !in st.perfOwn) LADDER.firstOrNull { it.key == t.key }?.write?.invoke(st, t.old)
                event("tune", "Back up: ${LADDER.firstOrNull { it.key == t.key }?.name ?: t.key} ${t.new} → ${t.old}", "Smooth for days: ${pct(slow)} slow")
            }
            else -> return
        }
        saveTuned(app, gpu + l)
    }

    /** *Put it back*: the step undone, and that setting becomes the person's own (never adjusted again). */
    /** The list's one lock: the self-tuning, a rule and *Put it back* each read, change and save it. */
    internal val tuneLock = Any()

    /** [at]: that very entry (a rule's and a step's change of the same setting are two rows). */
    fun putBack(app: GlassApp, key: String, at: Long = -1L) = synchronized(tuneLock) { putBackLocked(app, key, at) }
    private fun putBackLocked(app: GlassApp, key: String, at: Long) {
        val l = tuned(app).toMutableList(); val i = l.indexOfLast { it.key == key && (at < 0 || it.at == at) }; if (i < 0) return
        val t = l.removeAt(i)
        // A rule's change: the setting as it was, and that rule never again on this TV.
        if (t.rule.isNotEmpty()) {
            // (Only in the profile it was made in, and only while it is still the rule's value: set since by the person,
            // it stays as they set it.)
            if (t.profile == Profiles.active(app) && shown(app.settings.rawOf(key)) == t.new) app.settings.restoreRaw(key, t.old)
            RemoteRules.release(app, key)
            RemoteRules.declined(app, t.rule)
            saveTuned(app, l); event("tune", "Put back by you: ${t.name.ifBlank { key }}"); return
        }
        LADDER.firstOrNull { it.key == key }?.write?.invoke(app.settings, t.old)
        // (The glass over the video is no performance key: never counted as one set by the person.)
        if (key == "videoGlass") prefs(app).edit().putBoolean("gpuKeepBent", true).apply() else app.settings.ownPerf(key)
        saveTuned(app, l)
        event("tune", "Put back by you: ${LADDER.firstOrNull { it.key == key }?.name ?: key}")
    }

    fun pct(f: Float) = "${(f * 100).toInt()} %"
    /** *Put it back* was pressed on the GPU's change: the glass over the video stays bent, also for a rule. */
    fun keepsBent(ctx: Context) = prefs(ctx).getBoolean("gpuKeepBent", false)
    /** A value as shown in the list: a rule's stored form without its kind ("b:true" → "true", "" → "default"). */
    fun shown(v: String) = if (v.isEmpty()) "default" else if (v.length > 2 && v[1] == ':' && v[0] in "bifs") v.drop(2) else v

    /**
     * The TV's graphics hung (an ANR "GPU hang" / "stuck fence", or the screen stuck waiting for a frame to be drawn) with
     * a video behind bending glass: the glass over the video becomes See-through, which copies nothing of the video (the
     * heaviest drawing there, #81 #82 on an onn 4K Pro). Once; listed in *What Glassio adjusted* with *Put it back*
     * (then never again). A word on the screen says so.
     */
    fun gpuHung(app: GlassApp, why: String) = main.post {
        val st = app.settings
        if (st.videoGlass != "bent" || st.bgMode !in setOf("video", "aerial")) return@post
        if (prefs(app).getBoolean("gpuKeepBent", false) || tuned(app).any { it.key == "videoGlass" }) return@post
        st.videoGlass = "clear"
        saveTuned(app, listOf(Tuned("videoGlass", "bent", "clear", System.currentTimeMillis(), 0f, false)) + tuned(app))
        event("tune", "Adjusted: Glass over the video bent → see-through", why)
        // (The Play build has no *What Glassio adjusted*: it says where the setting itself is.)
        com.glasslauncher.tv.Notice.toast(app, com.glasslauncher.tv.data.I18n.tr(if (Store.PLAY) "The TV's graphics stalled over the video: the glass over it is now See-through (Settings → Background & screensaver → Glass over the video)"
            else "The TV's graphics stalled over the video: the glass over it is now See-through (Settings → System → Health)"))
    }
    /** QA: undoes [gpuHung] as if it never happened (not as the person's own choice). */
    fun gpuUndoQa(app: GlassApp) = main.post {
        val l = tuned(app); val t = l.lastOrNull { it.key == "videoGlass" } ?: return@post
        app.settings.videoGlass = t.old; saveTuned(app, l - t); prefs(app).edit().remove("gpuKeepBent").apply()
    }
    /** An ANR's words or a stuck main thread's top that mean the GPU, not Glassio's own code. */
    internal fun isGpuHang(text: String) = text.contains("GPU hang", true) || text.contains("stuck fence", true) ||
        text.trimStart().removePrefix("at ").startsWith("android.graphics.HardwareRenderer.nSyncAndDrawFrame")
}
