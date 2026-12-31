package com.glasslauncher.tv.data

import android.content.Context

/**
 * The TV's own facts for a problem report, nothing personal: memory, storage, what its video decoders can do, which app
 * is its home and its screensaver, whether Glassio's Home button service and TV access work, the other Glassio build,
 * where Glassio came from. The reports of #40 (a green screensaver) and #46 (two home screens taking turns) needed
 * exactly these and had none of them.
 */
object DeviceFacts {
    private fun gb(b: Long) = "%.1f GB".format(java.util.Locale.US, b / 1_073_741_824.0)

    /** A thread's kind from its name: the letters it starts with ("Binder:4321_2" → "Binder", "pool-3-thread-1" → "pool"). A name cut from an address (OkHttp names a thread after its link) is never shown. */
    private fun threadKind(name: String): String = name.trim().let { n ->
        if ('.' in n || '/' in n) "(address)" else n.takeWhile { it.isLetter() || it == '-' || it == '_' || it == ':' }.trimEnd('-', '_', ':').ifEmpty { "?" } }
    /** Threads by kind, the most first: "DefaultDispatch ×64, OkHttp ×12 · 9 other kinds". */
    fun threadKinds(names: List<String>, top: Int = 12): String {
        val by = names.groupingBy(::threadKind).eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        return by.take(top).joinToString(", ") { it.key + " ×" + it.value } + if (by.size > top) " · " + (by.size - top) + " other kinds" else ""
    }
    /**
     * What the process holds now, for the crash file and Health (#156: "pthread_create failed" says a thread couldn't be made, never why):
     * every thread by kind (the native ones too), address space, mappings, open files, the TV's free memory, how long it ran, where.
     * Counts, sizes and thread kinds only. Starts no thread.
     */
    fun processFacts(ctx: Context): String = runCatching {
        val names = java.io.File("/proc/self/task").list().orEmpty().map { runCatching { java.io.File("/proc/self/task/$it/comm").readText() }.getOrDefault("?") }
        val status = runCatching { java.io.File("/proc/self/status").readLines() }.getOrDefault(emptyList())
        fun mb(key: String) = status.firstOrNull { it.startsWith("$key:") }?.filter { it.isDigit() }?.toLongOrNull()?.div(1024) ?: -1
        val space = runCatching { java.io.File("/proc/self/maps").useLines { mapFacts(it) } }.getOrNull()
        val files = java.io.File("/proc/self/fd").list()?.size ?: -1
        val mi = android.app.ActivityManager.MemoryInfo().also { ctx.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(it) }
        val up = (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) / 60_000
        "threads " + names.size + ": " + threadKinds(names) + "\n" +
            "address space " + mb("VmSize") + " MB (" + (if (android.os.Process.is64Bit()) 64 else 32) + "-bit) · in memory " + mb("VmRSS") + " MB · mappings " + (space?.first ?: -1) + " · open files " + files +
            " · TV free " + mi.availMem / 1048576 + " MB · ran " + up / 60 + " h " + up % 60 + " min · at " + Health.place +
            (space?.let { "\n" + it.second + " · kernel " + System.getProperty("os.arch") } ?: "")
    }.getOrElse { "(not read: " + it.javaClass.simpleName + ")" }

    /**
     * How many mappings, and what fills the address space: the largest kinds and the largest free piece. A thread needs 1 MB in one piece:
     * a 32-bit Glassio with less than that left can't start one ("pthread_create failed", #156, #162).
     */
    internal fun mapFacts(lines: Sequence<String>): Pair<Int, String> {
        var n = 0; var end = -1L; var gap = 0L
        val kinds = HashMap<String, Long>(); val gaps = Regex(" +")
        for (l in lines) {
            val dash = l.indexOf('-'); val sp = l.indexOf(' ')
            if (dash < 1 || sp < dash) continue
            val a = l.substring(0, dash).toLongOrNull(16) ?: continue; val b = l.substring(dash + 1, sp).toLongOrNull(16) ?: continue
            n++
            if (end in 0 until a) gap = maxOf(gap, a - end)
            end = b
            val name = l.split(gaps, 6).getOrElse(5) { "" }.trim()
            val kind = when { name.isEmpty() -> "unnamed"; name.startsWith("/dev/") -> name.removePrefix("/dev/").substringBefore('/').substringBefore(' '); name.startsWith("[anon:") -> name.removePrefix("[anon:").substringBefore(']').substringBefore(" (").take(24)
                name.startsWith("/") -> "files"; else -> name.trim('[', ']').take(24) }
            kinds[kind] = (kinds[kind] ?: 0L) + (b - a)
        }
        return n to "largest free piece ${gap / 1048576} MB · filled by " + kinds.entries.sortedByDescending { it.value }.take(7).joinToString { "${it.key} ${it.value / 1048576}" } + " MB"
    }

    fun line(ctx: Context): String = runCatching {
        val pm = ctx.packageManager
        val am = ctx.getSystemService(android.app.ActivityManager::class.java)
        val mi = android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val pss = android.os.Debug.getPss() / 1024
        val free = runCatching { android.os.StatFs(ctx.filesDir.path).availableBytes }.getOrDefault(0L)
        val home = runCatching { pm.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull() ?: "?"
        val cr = ctx.contentResolver
        val saverOn = runCatching { android.provider.Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 1 }.getOrDefault(false)
        val saver = if (!saverOn) "off" else runCatching { android.provider.Settings.Secure.getString(cr, "screensaver_components") }.getOrNull().orEmpty().substringBefore(',').substringBefore('/').ifBlank { "none" }
        val other = listOf("com.glasslauncher.tv", "com.glasslauncher.tv.play").filter { it != ctx.packageName && NuvioLaunch.installed(ctx, it) }
        val from = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(ctx.packageName).installingPackageName
            else @Suppress("DEPRECATION") pm.getInstallerPackageName(ctx.packageName)
        }.getOrNull() ?: "sideloaded"
        listOf(
            "ram ${gb(mi.totalMem)} (free ${gb(mi.availMem)}, Glassio ${pss} MB, ${if (android.os.Process.is64Bit()) 64 else 32}-bit)",
            "storage free ${gb(free)}",
            "video ${decoders()}",
            "plays ${plays(ctx)}",
            "home app $home",
            "TV screensaver $saver",
            "Home button service " + (if (com.glasslauncher.tv.HomeKeyService.instance != null) "on" else "off"),
            "TV access " + (if (LocalShell.worked(ctx)) "works" else "not set"),
            "other Glassio " + (other.joinToString().ifBlank { "none" }),
            "from $from",
        ).joinToString(" · ")
    }.getOrElse { "(not read: ${it.javaClass.simpleName})" }

    @Volatile private var playsKept: String? = null

    /** What this TV shows, in the words on a film's box ("4K · Dolby Vision · HDR10 · AV1"): its screen together with its decoders. */
    @Suppress("DEPRECATION") @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun plays(ctx: Context): String = playsKept ?: runCatching {
        val d = ctx.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val codecs = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder && (android.os.Build.VERSION.SDK_INT < 29 || it.isHardwareAccelerated) }
        fun has(mime: String) = codecs.any { c -> c.supportedTypes.any { it.equals(mime, true) } }
        // (Some 4K TVs list only their interface's 1080p mode: Media3 knows where those say their panel's size.)
        val k4 = (d.supportedModes.any { maxOf(it.physicalWidth, it.physicalHeight) >= 3840 } || androidx.media3.common.util.Util.getCurrentDisplayModeSize(ctx, d).x >= 3840) &&
            codecs.any { c -> c.supportedTypes.any { t -> t.startsWith("video/", true) && runCatching { c.getCapabilitiesForType(t).videoCapabilities?.isSizeSupported(3840, 2160) }.getOrNull() == true } }
        val hdr = d.hdrCapabilities?.supportedHdrTypes?.toSet().orEmpty()
        listOfNotNull(if (k4) "4K" else "1080p",
            "Dolby Vision".takeIf { android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdr && has("video/dolby-vision") },
            "HDR10+".takeIf { 4 in hdr }, "HDR10".takeIf { android.view.Display.HdrCapabilities.HDR_TYPE_HDR10 in hdr },
            "AV1".takeIf { has("video/av01") }).joinToString(" · ")
    }.getOrDefault("").also { playsKept = it }

    /**
     * Blocking, five seconds at most: what the line gives, in Mbit/s (0: it couldn't be measured), and what it gives in its weaker
     * moments, which is what a film has to get through. Four downloads at once from Cloudflare's own speed test (no key), 100 MB in
     * all at most: a fast line is known sooner.
     */
    fun lineSpeed(app: com.glasslauncher.tv.GlassApp): Int {
        val got = java.util.concurrent.atomic.AtomicLong(); val over = java.util.concurrent.atomic.AtomicBoolean(); val t0 = android.os.SystemClock.elapsedRealtime()
        fun at() = android.os.SystemClock.elapsedRealtime() - t0
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        repeat(4) { pool.execute { runCatching {
            com.glasslauncher.tv.net.Net.ok.newCall(okhttp3.Request.Builder().url("https://speed.cloudflare.com/__down?bytes=25000000").build()).execute().use { r ->
                check(r.isSuccessful) { "HTTP ${r.code}" }
                val i = r.body!!.byteStream(); val buf = ByteArray(64 * 1024)
                while (at() < 5_000 && !over.get()) { val n = i.read(buf); if (n < 0) break; got.addAndGet(n.toLong()) }
                // (One of them is through: the others alone would look like a slower line.)
                over.set(true)
            }
        }.onFailure { Glog.w("Line speed", it) } } }
        pool.shutdown()
        val parts = ArrayList<Pair<Long, Double>>(); var bytes = 0L; var last = at()
        while (!pool.awaitTermination(250, java.util.concurrent.TimeUnit.MILLISECONDS) && !over.get() && last < 5_000) {
            val b = got.get(); val now = at()
            parts += now to (b - bytes) * 8 / 1000.0 / (now - last).coerceAtLeast(1); bytes = b; last = now
        }
        val (usual, low) = lineOf(parts)
        Glog.i("Line speed: $usual Mbit/s, $low in its weaker moments (${bytes / 1_000_000} MB)")
        if (usual > 0) { app.settings.lineMbps = usual; app.settings.lineLowMbps = low; app.settings.lineAt = (System.currentTimeMillis() / 3600_000).toInt() }
        return usual
    }
    /** From quarter seconds (when, Mbit/s): the middle one, and the one four fifths of them are better than. The first second doesn't count when there is enough after it: a download gets up to speed. */
    internal fun lineOf(parts: List<Pair<Long, Double>>): Pair<Int, Int> {
        val l = (parts.filter { it.first > 1_000 }.takeIf { it.size >= 3 } ?: parts.takeLast(3)).map { it.second }.sorted()
        if (l.isEmpty() || l.last() <= 0.0) return 0 to 0
        return l[l.size / 2].toInt().coerceAtLeast(1) to l[l.size / 5].toInt().coerceAtLeast(1)
    }

    /** What a file may need to play through, and what at most, with a pause now and then, in Mbit/s (0: not measured): three quarters of the weaker moments, nine tenths of the usual. */
    fun lineFor(s: Settings): Pair<Int, Int> = s.lineMbps.let { m -> if (m == 0) 0 to 0 else ((s.lineLowMbps.takeIf { it > 0 } ?: (m * 3 / 4)) * 3 / 4).coerceAtLeast(1) to (m * 9 / 10).coerceAtLeast(1) }

    private var triedAt = 0L
    /** Once a minute ([Health]): the line measured by itself once a week (`srcLineAuto`), while sources are chosen by it, nobody is at the remote, nothing plays and the network isn't a metered one. */
    fun lineWatch(app: com.glasslauncher.tv.GlassApp) {
        val st = app.settings; val now = android.os.SystemClock.elapsedRealtime()
        if (SourceFacts.now.intValue == 0 || !st.srcFit || !st.srcLineAuto || System.currentTimeMillis() / 3600_000 - st.lineAt < 7 * 24 || triedAt != 0L && now - triedAt < 6 * 3600_000L) return
        if (!com.glasslauncher.tv.KeyHub.glassioInFront || com.glasslauncher.tv.saver.HomeSaver.state.value != 0 || android.os.SystemClock.uptimeMillis() - Health.keyAt < 15_000 || NowPlaying.track.value?.playing == true || com.glasslauncher.tv.ui.Trailers.playing.value != null) return
        if (app.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered != false) return
        triedAt = now; lineSpeed(app)
    }

    /** The hardware video decoders: for H.264 and HEVC how many videos at once and whether 4K. */
    private fun decoders(): String {
        val list = runCatching { android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos }.getOrNull() ?: return "?"
        return listOf("video/avc" to "H.264", "video/hevc" to "HEVC").joinToString(", ") { (mime, name) ->
            val hw = list.filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } &&
                (android.os.Build.VERSION.SDK_INT < 29 || it.isHardwareAccelerated) }
            if (hw.isEmpty()) "$name none" else {
                val caps = hw.mapNotNull { runCatching { it.getCapabilitiesForType(mime) }.getOrNull() }
                val most = caps.maxOfOrNull { it.maxSupportedInstances } ?: 0
                val k4 = caps.any { c -> runCatching { c.videoCapabilities?.isSizeSupported(3840, 2160) }.getOrNull() == true }
                "$name ×$most" + if (k4) " 4K" else ""
            }
        }
    }
}
