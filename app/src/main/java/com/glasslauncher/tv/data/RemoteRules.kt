package com.glasslauncher.tv.data

import android.content.Context
import com.glasslauncher.tv.GlassApp
import org.json.JSONObject

/**
 * Settings changed for a kind of TV, without a new release (his ask): a few rules built in, and more read once a day
 * from `config/rules.json` in Glassio's repository (only that file is asked for; nothing about the TV goes out). A rule
 * says which TVs it is for (maker, model, Android, memory, Glassio's version, the build) and which settings it sets.
 *
 * Each rule is applied once on a TV, listed in *What Glassio adjusted* (Settings → System → Health) with *Put it back*;
 * put back, that rule never comes again there. A setting the person already set themselves, or one a rule or the
 * self-tuning changed before, is left alone. Nothing here runs while the screen draws: once at start (late), then daily.
 */
object RemoteRules {
    private const val URL = "https://raw.githubusercontent.com/mohammadmrh12/glassio/main/config/rules.json"

    /** Built in: the ones that must work without the network. */
    private val BUILT_IN = """
        {"rules": [
          {"id": "ram1gb-lighter", "name": "A lighter home screen for a TV with 1 GB of memory",
           "when": {"ramMaxMb": 1200}, "set": {"heroAutoplay": false, "refraction": 0}}
        ]}
    """.trimIndent()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("rules", Context.MODE_PRIVATE)

    /**
     * The only settings a rule may set, each with the values it may take: the look's and speed's, never an account, a key,
     * a consent, reports, updates or anything that sends or deletes (a bad file in the repository must not reach those).
     */
    internal val ALLOWED: Map<String, (Any) -> Boolean> = mapOf(
        "heroAutoplay" to { v -> v is Boolean },
        "heroAutoplayWhere" to { v -> v == "always" || v == "carousel" },
        "refraction" to { v -> v is Number && v.toInt() in 0..40 },
        "videoGlass" to { v -> v == "bent" || v == "clear" },
        // (The values each setting really takes: its own setter's, Settings.kt.)
        "glassRes" to { v -> v is Number && v.toInt() in listOf(480, 720) },
        "imageQuality" to { v -> v in listOf("high", "hd", "max") },
        "prefetchDepth" to { v -> v is Number && v.toInt() in 1..8 },
        "transitionMs" to { v -> v is Number && v.toInt() in 150..1500 },
        "saverQuality" to { v -> v is String && com.glasslauncher.tv.saver.AerialSource.QUALITIES.any { it.first == v } },
        "bgAerialQuality" to { v -> v == "1080" || v == "saver" },
        "widgetsMotion" to { v -> v in listOf("all", "selected", "off") },
        "bgLetGo" to { v -> v is Boolean },
        "skinColor" to { v -> v == "none" },
    )
    private const val MAX_FILE = 32 * 1024
    /** The performance modes' own settings: written by the mode at every start, so a saved value there is the mode's,
     *  not the person's (only `perfOwn` is theirs). A rule holds them against the mode (`held`, Settings.applyMode). */
    internal val PRESET = setOf("imageQuality", "prefetchDepth", "transitionMs", "refraction", "glassRes", "saverQuality", "heroAutoplayWhere")
    /** Settings a rule holds now (the modes leave them alone). */
    fun held(ctx: Context): Set<String> = prefs(ctx).getStringSet("held", emptySet()).orEmpty()
    fun release(ctx: Context, key: String) { prefs(ctx).edit().putStringSet("held", held(ctx) - key).apply() }

    /** Put back by the person: never applied again on this TV. */
    fun declined(ctx: Context, id: String) { prefs(ctx).edit().putBoolean("no:$id", true).apply() }

    fun start(app: GlassApp) = Bg.io("glass-rules") {
        // (Late, after the start's own work; then once a day.)
        kotlinx.coroutines.delay(90_000)
        while (true) {
            val remote = runCatching { app.http.text(URL, 23 * 3_600_000L, accept = "application/json, text/plain").also { check(it.length <= MAX_FILE) { "too big" } } }
                .onFailure { Glog.i("Rules for this TV: none read (${it.javaClass.simpleName})") }.getOrNull()
            val rules = parse(BUILT_IN) + (remote?.let { parse(it) } ?: emptyList())
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { apply(app, rules) }
            kotlinx.coroutines.delay(24 * 3_600_000L)
        }
    }

    class Rule(val id: String, val name: String, val whenTv: JSONObject, val set: JSONObject)

    internal fun parse(text: String): List<Rule> = runCatching {
        val arr = JSONObject(text).optJSONArray("rules") ?: return@runCatching emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.matches(Regex("[a-z0-9._-]{3,60}")) } ?: return@mapNotNull null
            // (No conditions, or a misspelt "when": never a rule for every TV.)
            val w = o.optJSONObject("when")?.takeIf { it.length() > 0 } ?: return@mapNotNull null
            Rule(id, o.optString("name").ifBlank { id }.take(120), w, o.optJSONObject("set") ?: return@mapNotNull null)
        }
    }.getOrDefault(emptyList())

    /** What a rule's "when" is checked against. */
    class Tv(val maker: String, val model: String, val sdk: Int, val ramMb: Long, val code: Int, val build: String)

    fun tvNow(ctx: Context) = Tv(android.os.Build.MANUFACTURER.orEmpty(), android.os.Build.MODEL.orEmpty(), android.os.Build.VERSION.SDK_INT,
        runCatching { android.app.ActivityManager.MemoryInfo().also { ctx.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }.totalMem / (1024 * 1024) }.getOrDefault(0L),
        com.glasslauncher.tv.BuildConfig.VERSION_CODE, if (Store.PLAY) "play" else "github")

    /** Every condition of [w] holds for [tv] (an unknown condition never does: a newer file's rule waits for a newer Glassio). */
    internal fun matches(w: JSONObject, tv: Tv): Boolean {
        fun list(k: String) = w.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it).lowercase() } } ?: w.optString(k).takeIf { it.isNotBlank() }?.let { listOf(it.lowercase()) }
        for (k in w.keys()) when (k) {
            "maker" -> if (list(k)?.contains(tv.maker.lowercase()) != true) return false
            "model" -> if (list(k)?.any { tv.model.lowercase().startsWith(it) } != true) return false
            "sdkMin" -> if (tv.sdk < w.optInt(k)) return false
            "sdkMax" -> if (tv.sdk > w.optInt(k)) return false
            "ramMaxMb" -> if (tv.ramMb <= 0 || tv.ramMb > w.optLong(k)) return false
            "ramMinMb" -> if (tv.ramMb < w.optLong(k)) return false
            "codeMin" -> if (tv.code < w.optInt(k)) return false
            "codeMax" -> if (tv.code > w.optInt(k)) return false
            "build" -> if (w.optString(k) != tv.build) return false
            else -> return false
        }
        return true
    }

    private fun apply(app: GlassApp, rules: List<Rule>) = synchronized(Health.tuneLock) { applyLocked(app, rules) }
    private fun applyLocked(app: GlassApp, rules: List<Rule>) {
        val st = app.settings
        val p = prefs(app)
        val tv = tvNow(app)
        var done = Health.tuned(app)
        val named = ArrayList<String>()
        // (Per profile: a profile's own look settings are its own, so each profile gets a rule once, when it is used.)
        val prof = Profiles.active(app)
        for (r in rules.distinctBy { it.id }) {
            if (p.getBoolean("done:${r.id}:$prof", false) || p.getBoolean("no:${r.id}", false) || !matches(r.whenTv, tv)) continue
            val made = ArrayList<Health.Tuned>()
            for (k in r.set.keys()) {
                val v = r.set.opt(k) ?: continue
                // (Only the allowed settings and values.)
                if (v == JSONObject.NULL || ALLOWED[k]?.invoke(v) != true) continue
                // (What the person set themselves stays: any saved value, or for a mode's setting one they marked theirs;
                // so does what something else already changed for this TV in this profile.)
                val old = st.rawOf(k)
                if ((k !in PRESET && old.isNotEmpty()) || k in st.perfOwn || done.any { it.key == k && it.profile == prof }) continue
                if (k == "videoGlass" && Health.keepsBent(app)) continue
                // (Each written on its own: one that fails leaves the others and is not counted.)
                if (runCatching { st.writeTyped(k, v) }.isFailure) { runCatching { st.restoreRaw(k, old) }; continue }
                if (k in PRESET) p.edit().putStringSet("held", held(app) + k).apply()
                made += Health.Tuned(k, old, v.toString(), System.currentTimeMillis(), 0f, false, r.id, r.name, prof)
            }
            p.edit().putBoolean("done:${r.id}:$prof", true).apply()
            if (made.isEmpty()) continue
            done = made + done
            Health.saveTuned(app, done)
            Health.event("tune", "For this TV: ${r.name}", made.joinToString(", ") { "${it.key} → ${it.new}" })
            named += r.name
        }
        if (named.isNotEmpty()) android.widget.Toast.makeText(app, I18n.tr("Set for this TV: ") + named.joinToString("; ") +
            I18n.tr(if (Store.PLAY) "" else " (Settings → System → Health)"), android.widget.Toast.LENGTH_LONG).show()
    }
}
