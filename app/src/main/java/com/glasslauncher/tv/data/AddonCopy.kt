package com.glasslauncher.tv.data

import com.glasslauncher.tv.GlassApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/**
 * Copies add-ons from one place to another (his ask 2026-12-15): between the profiles of the Nuvio account, from Nuvio to
 * Stremio and back, and between the Stremio accounts of Glassio's profiles. Nuvio's plugins too, between its profiles (Stremio
 * has none). Only what the other place doesn't have is added: nothing there is changed or taken out. No address is ever
 * logged: it often carries the person's own key of a service.
 */
object AddonCopy {
    /** "nuvio:<profile>" or "stremio:<profile>" (the sign-in of that one of Glassio's profiles). */
    class Place(val key: String, val name: String) {
        val profile = key.substringAfter(':').toInt()
        val stremio get() = key.startsWith("stremio")
    }

    /** [base]: the address as Nuvio keeps it. [row]: as its place keeps it. */
    class Addon(val base: String, val name: String, val plugin: Boolean, val on: Boolean, val row: JSONObject? = null) {
        /** To show: never with the "user:password@" some addresses carry. */
        val host get() = base.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
    }

    /** The places signed in to here. Another profile kept behind a PIN isn't one of them: its add-ons may be what the PIN is for. */
    fun places(app: GlassApp): List<Place> {
        val me = Profiles.active(app); val nv = app.library.nuvio
        val known = Profiles.known(app).ifEmpty { listOf(Profiles.Info(nv.profile, nv.profileName.ifBlank { "Profile ${nv.profile}" })) }.filter { it.id == me || !ProfilePin.has(app, it.id) }
        // (U+2060 before a person's own word: it isn't one of Glassio's to translate, see HaHome.raw.)
        fun of(l: List<Profiles.Info>, kind: String, name: String) = l.map { Place("$kind:${it.id}", if (l.size < 2) name else "$name · \u2060${it.name}") }
        return of(if (nv.connected) known else emptyList(), "nuvio", "Nuvio") + of(known.filter { Stremio(app, it.id).connected }, "stremio", "Stremio")
    }

    /** The address without its "/manifest.json" (what follows a "?" stays), as Nuvio keeps and compares it. */
    internal fun base(url: String): String {
        val u = url.trim().let { if (it.startsWith("stremio://", true)) "https://" + it.drop(10) else it }
        val path = u.substringBefore('?').trimEnd('/')
        return (if (path.endsWith("/manifest.json", true)) path.dropLast(14).trimEnd('/') else path) + u.drop(u.substringBefore('?').length)
    }
    internal fun manifest(base: String): String = base.substringBefore('?') + "/manifest.json" + base.drop(base.substringBefore('?').length)

    /** What [have] has that [there] hasn't, each once. Stremio's own streaming server ("127.0.0.1") is nowhere else. */
    internal fun missing(have: List<Addon>, there: List<Addon>): List<Addon> {
        fun id(a: Addon) = "${a.plugin}|${a.base.lowercase()}"
        val seen = there.mapTo(HashSet(), ::id)
        return have.filter { it.base.startsWith("http", true) && it.host.substringBefore(':') !in setOf("127.0.0.1", "localhost") && seen.add(id(it)) }
    }

    private fun read(app: GlassApp, p: Place, plugins: Boolean): List<Addon> =
        if (p.stremio) Stremio(app, p.profile).collection().map { Addon(base(it.optString("transportUrl")), it.optJSONObject("manifest")?.optString("name").orEmpty(), false, true, it) }
        else app.library.nuvio.let { nv ->
            fun of(kind: String, plugin: Boolean) = nv.rows(kind, p.profile).map { Addon(if (plugin) it.optString("url").trim() else base(it.optString("url")), if (it.isNull("name")) "" else it.optString("name"), plugin, it.optBoolean("enabled", true), it) }
            of("addons", false) + if (plugins) of("plugins", true) else emptyList()
        }

    /** [new]: can be copied. [there]: how many of them the other place has. [left]: what is left out, in words. */
    class Found(val new: List<Addon>, val there: Int, val left: List<String>)

    /** Blocking for what it reads; an error says in words what couldn't be read. */
    suspend fun compare(app: GlassApp, from: Place, to: Place): Found = coroutineScope {
        val both = !from.stremio && !to.stremio
        val a = async(Dispatchers.IO) { read(app, from, both) }; val b = async(Dispatchers.IO) { read(app, to, both) }
        val have = missing(a.await(), emptyList()); val there = b.await()
        val left = ArrayList<String>()
        var new = missing(have, there)
        val same = have.size - new.size
        // (A profile that uses the main one's add-ons shows nothing of its own: added there they would never be seen.)
        if (!to.stremio) for ((kind, plugin, words) in listOf(Triple("addons", false, "That profile uses the main profile's add-ons: a switch in Nuvio"), Triple("plugins", true, "That profile uses the main profile's plugins: a switch in Nuvio")))
            if (app.library.nuvio.usesMain(kind, to.profile) && new.any { it.plugin == plugin }) { new = new.filter { it.plugin != plugin }; left += words }
        if (to.stremio) new = new.filter { it.on }
        // Nuvio keeps only an address: the name is in the add-on's own manifest, which Stremio also wants whole.
        val silent = java.util.Collections.synchronizedList(ArrayList<String>())
        val named = new.map { x -> async(Dispatchers.IO) {
            if (x.plugin || from.stremio) x else {
                val m = runCatching { app.http.json(manifest(x.base), 3600_000L) }.getOrNull()
                val name = x.name.ifBlank { m?.optString("name").orEmpty() }.ifBlank { x.host }
                if (to.stremio && (m == null || !fits(m.optString("id"), m.optString("version"), m.optString("name"), m.optJSONArray("types") != null, m.optJSONArray("resources") != null))) { silent += name; null }
                else Addon(x.base, name, false, x.on, if (to.stremio) JSONObject().put("transportUrl", manifest(x.base)).put("manifest", m) else x.row)
            }
        } }.awaitAll().filterNotNull()
        if (silent.isNotEmpty()) left += I18n.say("Left out, no right answer from them: {n}", silent.joinToString(", "))
        Glog.i("Add-ons: ${from.key} has ${have.size}, ${to.key} ${there.size}: ${named.size} new")
        Found(named, same, left)
    }

    /** A manifest Stremio's apps can read: with one they can't, they would read none of the account's add-ons. */
    internal fun fits(id: String, version: String, name: String, types: Boolean, resources: Boolean) =
        id.isNotBlank() && name.isNotBlank() && types && resources && Regex("(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)([-+][0-9A-Za-z.+-]+)?").matches(version)

    /** Blocking. Adds [what] (from [compare]) to [to]; how many went in. What came there meanwhile isn't added twice (pressed again while one runs: it waits its turn). */
    @Synchronized fun copy(app: GlassApp, to: Place, what: List<Addon>): Int {
        val new = missing(what, read(app, to, what.any { it.plugin }))
        if (to.stremio) { if (new.isNotEmpty()) Stremio(app, to.profile).addAddons(new.map { JSONObject().put("transportUrl", manifest(it.base)).put("manifest", it.row!!.getJSONObject("manifest")) }) }
        else for (plugin in listOf(false, true)) app.library.nuvio.addRows(if (plugin) "plugins" else "addons", to.profile, new.filter { it.plugin == plugin }.map { x ->
            if (plugin) x.row!! else JSONObject().put("url", x.base).put("enabled", x.on).put("name", x.row?.opt("name") ?: JSONObject.NULL) })
        Glog.i("Add-ons: ${new.size} added to ${to.key}")
        return new.size
    }
}
