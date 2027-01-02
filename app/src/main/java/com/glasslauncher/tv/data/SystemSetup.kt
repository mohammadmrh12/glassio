package com.glasslauncher.tv.data

import android.content.Context
import android.content.Intent

/**
 * The TV-side settings Glassio needs, set through the TV's own debugging connection (ADB, [LocalShell]):
 * the Home button service, Glassio as the home app and as the TV screensaver, and starting with the TV.
 * Used by the setup's System step (Settings → System has the same switches one by one).
 */
object SystemSetup {
    /**
     * Glassio's *Starts after* made the TV's own time too, while Glassio is the TV's screensaver (his report: 10 min chosen
     * in the menu, the screensaver came after 30 s: the TV's own time was 30 s, and the home screen starts a little before
     * the TV's so that the TV never starts its own over it, so the shorter one always won). The TV's is set 8 s later than
     * Glassio's, the home screen's head start. Through TV access (a TV setting an app can't write); Off leaves the TV's.
     */
    @Volatile private var saverJob: kotlinx.coroutines.Job? = null
    fun matchTvSaver(app: com.glasslauncher.tv.GlassApp) {
        if (app.settings.idleSeconds <= 0 || !ourSaver(app) || !LocalShell.worked(app)) return
        // (One write, of the time chosen last: quick presses of the row each started their own and could land out of order.)
        saverJob?.cancel()
        saverJob = Bg.io("glass-saver-time") {
            kotlinx.coroutines.delay(600)
            val secs = app.settings.idleSeconds
            if (secs <= 0 || !ourSaver(app)) return@io
            val want = secs * 1000L + 8_000L
            val now = runCatching { android.provider.Settings.System.getInt(app.contentResolver, "screen_off_timeout").toLong() }.getOrDefault(0L)
            if (now == want) return@io
            LocalShell.run(app, "settings put system screen_off_timeout $want").onSuccess { Glog.i("Screensaver: the TV's own time set to ${want / 1000} s (was ${now / 1000} s)") }
                .onFailure { Glog.w("Screensaver: the TV's own time", it) }
        }
    }

    /**
     * This very build is the TV's screensaver, and it is on. By package name, whole: "com.glasslauncher.tv" is the start of
     * the Play build's "com.glasslauncher.tv.play" too.
     */
    fun ourSaver(ctx: Context): Boolean = runCatching {
        val cr = ctx.contentResolver
        android.provider.Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 1 && isOurs(ctx, android.provider.Settings.Secure.getString(cr, "screensaver_components").orEmpty())
    }.getOrDefault(false)

    /** [comp] (the TV's screensaver_components) names this build's own dream. */
    fun isOurs(ctx: Context, comp: String) = comp.split(',').any { it.trim().substringBefore('/') == ctx.packageName }
    private fun pkg(ctx: Context) = ctx.packageName

    /** Goes up when the TV's screensaver was changed from here (Settings' rows name it). */
    val saverRev = androidx.compose.runtime.mutableIntStateOf(0)
    /** What was the TV's screensaver before Glassio ("before"; "" = it was off), and what [saverFollowsType] gave it back to ("gave"). The TV's: never in a backup or a sync. */
    private fun saverFile(ctx: Context) = ctx.getSharedPreferences("tv_saver", Context.MODE_PRIVATE)
    private fun tvSaver(ctx: Context) = runCatching { android.provider.Settings.Secure.getString(ctx.contentResolver, "screensaver_components") }.getOrNull().orEmpty()
    private fun tvSaverOn(ctx: Context) = runCatching { android.provider.Settings.Secure.getInt(ctx.contentResolver, "screensaver_enabled", 1) == 1 }.getOrDefault(true)

    /**
     * The TV's screensaver is again the one from before Glassio, else the TV's own default; false when neither is on this TV
     * (or the TV didn't take it). [offToo]: false as well when the TV had it off before. Blocking.
     */
    fun giveSaverBack(ctx: Context, offToo: Boolean = false): Boolean {
        val before = saverFile(ctx).getString("before", null)
        if (offToo && before == "") return false
        val here = ctx.packageManager.queryIntentServices(Intent(android.service.dreams.DreamService.SERVICE_INTERFACE), 0)
            .map { android.content.ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }.filter { it.packageName != ctx.packageName }
        val res = android.content.res.Resources.getSystem()
        val to = listOf(
            before,
            runCatching { res.getString(res.getIdentifier("config_dreamsDefaultComponent", "string", "android")) }.getOrNull(),
            runCatching { android.provider.Settings.Secure.getString(ctx.contentResolver, "screensaver_default_component") }.getOrNull(),
        ).firstNotNullOfOrNull { c -> c?.let { android.content.ComponentName.unflattenFromString(it.substringBefore(',').trim()) }?.takeIf { it in here } }
        if (to == null) { Glog.i("Screensaver: no other one on this TV to give it back to"); return false }
        val name = to.flattenToString()
        if (secureOk(ctx)) runCatching {
            android.provider.Settings.Secure.putString(ctx.contentResolver, "screensaver_components", name)
            android.provider.Settings.Secure.putInt(ctx.contentResolver, "screensaver_enabled", 1)
        }
        if (tvSaver(ctx) != name || !tvSaverOn(ctx)) LocalShell.run(ctx, "settings put secure screensaver_components '$name' && settings put secure screensaver_enabled 1")
        saverRev.intValue++
        return (tvSaver(ctx) == name && tvSaverOn(ctx)).also { Glog.i("Screensaver: given back to ${to.packageName}${if (it) "" else ", but the TV didn't take it"}") }
    }

    /**
     * The type *The TV's screensaver app* while the TV's screensaver is Glassio itself brought Glassio's videos up again (#172):
     * the TV gets its own back, and Glassio takes it again when another type is chosen after that. Asked at the start and at
     * every change of the type, a moment later: the row passes over the types one by one.
     */
    @Volatile private var typeJob: kotlinx.coroutines.Job? = null
    fun saverFollowsType(app: com.glasslauncher.tv.GlassApp) {
        typeJob?.cancel()
        typeJob = Bg.io("glass-saver-type") {
            kotlinx.coroutines.delay(2_500)
            if (!secureOk(app) && !LocalShell.worked(app)) return@io
            val f = saverFile(app)
            if (app.settings.saverMode == "system") {
                if (ourSaver(app) && giveSaverBack(app)) f.edit().putString("gave", tvSaver(app)).apply()
            } else f.getString("gave", null)?.let { gave ->
                f.edit().remove("gave").apply()
                if (tvSaverOn(app) && tvSaver(app) == gave) makeScreensaver(app)
            }
        }
    }

    /** Glassio may use the TV's debugging connection (asks "Allow USB debugging?" on the TV the first time). Blocking. */
    fun adb(ctx: Context, ask: Boolean = true): Boolean = (if (ask) LocalShell.ask(ctx) else LocalShell.run(ctx, "echo ok")).getOrNull()?.contains("ok") == true

    fun developerOn(ctx: Context): Boolean = runCatching {
        android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 &&
            android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.ADB_ENABLED, 0) == 1
    }.getOrDefault(false)

    /**
     * Fire TV: apps may no longer use the TV's own ADB (Fire OS 7.6.6.9 / 8.1.0.3 and later; computers and phones still
     * may), so Glassio can't be allowed there (#14). A computer gives Glassio the right to change the TV's settings
     * instead ([FIRE_TV_COMMANDS]), and Glassio then turns its services on by itself.
     */
    fun isFireTv(): Boolean = android.os.Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

    /** QA: the Fire TV way of opening the TV's settings, on any TV (`--ez fire_settings_test true`, dev key; until a restart). */
    @Volatile var fireSettingsTest = false

    /**
     * Opens one of the TV's own settings screens ([action]); false when none opened. Fire TV (#29): the plain Settings
     * action goes to Amazon's `CTSDummySettingsHandler`, which starts Amazon's home (`HomeActivity_vNext`) as a HOME start
     * with Settings as a panel inside it: with Glassio as the home app that start came to Glassio (it "restarted" and
     * Settings never showed). There Amazon's own Settings screen is opened by name instead, as other launchers do
     * (`MainSettingsActivity` on Fire OS 8, `SettingsActivity` before), whenever the action would end at such a stand-in.
     */
    fun openTvSettings(ctx: Context, action: String): Boolean {
        fun start(i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (isFireTv() || fireSettingsTest) {
            val to = runCatching { ctx.packageManager.resolveActivity(Intent(action), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo }.getOrNull()
            val standIn = action == android.provider.Settings.ACTION_SETTINGS || to == null || to.packageName == ctx.packageName ||
                to.name.contains("CTSDummy") || to.name.contains("FallbackHome")
            Glog.i("TV settings $action → ${to?.packageName}/${to?.name}")
            // (Which of Amazon's settings screens this Fire OS has, for a problem report: #29, a Fire Stick on
            // Fire OS 8.1.8.5 still came back to Glassio.)
            runCatching {
                val names = listOf("com.amazon.tv.launcher", "com.amazon.tv.settings.v2").flatMap { p ->
                    runCatching { ctx.packageManager.getPackageInfo(p, android.content.pm.PackageManager.GET_ACTIVITIES).activities.orEmpty()
                        .filter { it.exported && it.name.contains("Settings", true) }.map { p.substringAfterLast('.') + ":" + it.name.substringAfterLast('.') } }.getOrDefault(emptyList())
                }
                Glog.i("TV settings: Fire OS ${android.os.Build.VERSION.INCREMENTAL} · ${android.os.Build.MODEL} · exported: ${names.take(12).joinToString()}")
            }
            if (standIn) for (c in listOf("com.amazon.tv.launcher/.ui.MainSettingsActivity", "com.amazon.tv.launcher/.ui.SettingsActivity"))
                if (start(Intent().setComponent(android.content.ComponentName.unflattenFromString(c)))) { Glog.i("TV settings: Fire TV's $c"); return true }
                else Glog.i("TV settings: $c didn't open")
        }
        return start(Intent(action))
    }

    /** What to type on a computer (ADB) once, for a Fire TV. */
    const val FIRE_TV_COMMANDS = "adb shell pm grant com.glasslauncher.tv android.permission.WRITE_SECURE_SETTINGS  ·  " +
        "adb shell appops set com.glasslauncher.tv SYSTEM_ALERT_WINDOW allow"

    /** Glassio may change the TV's secure settings itself (given once from a computer, or over its own ADB). */
    fun secureOk(ctx: Context): Boolean = !Store.PLAY &&
        ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun homeKeyOn(ctx: Context): Boolean = runCatching {
        android.provider.Settings.Secure.getString(ctx.contentResolver, "enabled_accessibility_services").orEmpty()
            .contains("${pkg(ctx)}/com.glasslauncher.tv.HomeKeyService")
    }.getOrDefault(false)

    /** Turns on the Home button service. Blocking. */
    fun enableHomeKey(ctx: Context): Boolean {
        // The play build: only the person turns the service on, in the TV's Accessibility settings.
        if (Store.PLAY) return homeKeyOn(ctx)
        val svc = "${pkg(ctx)}/com.glasslauncher.tv.HomeKeyService"
        // Without ADB (Fire TV): the right to change the secure settings is enough.
        if (secureOk(ctx)) runCatching {
            val cr = ctx.contentResolver
            val parts = android.provider.Settings.Secure.getString(cr, "enabled_accessibility_services").orEmpty().split(':').filter { it.isNotBlank() }
            if (svc !in parts) android.provider.Settings.Secure.putString(cr, "enabled_accessibility_services", (parts + svc).joinToString(":"))
            android.provider.Settings.Secure.putString(cr, "accessibility_enabled", "1")
            if (homeKeyOn(ctx)) return true
        }.onFailure { Glog.w("System setup: accessibility service", it) }
        val cmd = "cur=\$(settings get secure enabled_accessibility_services); " +
            "case \"\$cur\" in *$svc*) ;; null|'') settings put secure enabled_accessibility_services $svc ;; " +
            "*) settings put secure enabled_accessibility_services \"\$cur:$svc\" ;; esac; " +
            "settings put secure accessibility_enabled 1; appops set ${pkg(ctx)} ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null; " +
            "pm grant ${pkg(ctx)} android.permission.WRITE_SECURE_SETTINGS 2>/dev/null; true"
        LocalShell.run(ctx, cmd)
        return homeKeyOn(ctx)
    }

    fun isHomeApp(ctx: Context): Boolean {
        // Google TV keeps answering a Home intent with its own launcher even when Glassio holds the home role (set
        // here): the role is what counts (the check showed "not set" while it was).
        if (android.os.Build.VERSION.SDK_INT >= 29) runCatching {
            if (ctx.getSystemService(android.app.role.RoleManager::class.java)?.isRoleHeld(android.app.role.RoleManager.ROLE_HOME) == true) return true
        }
        return runCatching {
            ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == pkg(ctx)
        }.getOrDefault(false)
    }

    /** Glassio as the TV's home app (the Home button then lands here too). Blocking. */
    fun makeHomeApp(ctx: Context): Boolean {
        LocalShell.run(ctx, "cmd package set-home-activity ${pkg(ctx)}/com.glasslauncher.tv.MainActivity >/dev/null 2>&1; true")
        return isHomeApp(ctx)
    }

    fun isScreensaver(ctx: Context): Boolean = runCatching {
        val cr = ctx.contentResolver
        android.provider.Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 1 &&
            isOurs(ctx, android.provider.Settings.Secure.getString(cr, "screensaver_components").orEmpty())
    }.getOrDefault(false)

    /** Glassio as the TV screensaver (in every app), as Settings → Screensaver does it. Blocking. */
    fun makeScreensaver(ctx: Context): Boolean {
        val dream = "${pkg(ctx)}/com.glasslauncher.tv.saver.GlassDreamService"
        val now = tvSaver(ctx)
        if (now.isNotBlank() && !isOurs(ctx, now)) saverFile(ctx).edit().putString("before", if (tvSaverOn(ctx)) now else "").apply()
        // (Glassio's own screensaver can't show "the TV's": the two would hand over to each other.)
        (ctx.applicationContext as? com.glasslauncher.tv.GlassApp)?.settings?.let { if (it.saverMode == "system") it.saverMode = "aerial" }
        if (secureOk(ctx)) runCatching {
            val cr = ctx.contentResolver
            android.provider.Settings.Secure.putString(cr, "screensaver_components", dream)
            android.provider.Settings.Secure.putInt(cr, "screensaver_enabled", 1)
            android.provider.Settings.Secure.putInt(cr, "screensaver_activate_on_sleep", 1)
        }.onFailure { Glog.w("System setup: screensaver", it) }
        LocalShell.run(ctx, "settings put secure screensaver_components $dream && settings put secure screensaver_enabled 1 && settings put secure screensaver_activate_on_sleep 1; " +
            "t=\$(settings get system screen_off_timeout); sl=\$(settings get secure sleep_timeout); case \$sl in ''|null|-1|0) sl=1800000;; esac; " +
            "if [ \"\$t\" -ge \"\$sl\" ] 2>/dev/null || [ \"\$t\" -ge 1800000 ] 2>/dev/null; then settings put system screen_off_timeout 300000; fi; " +
            "device_config put attention_manager_service keep_screen_on_enabled false 2>/dev/null; true")
        saverRev.intValue++
        return isScreensaver(ctx)
    }

    /** Glassio opens when the TV starts. Blocking. */
    fun startWithTv(ctx: Context, st: Settings): Boolean {
        st.bootStart = true
        if (Store.PLAY) return android.provider.Settings.canDrawOverlays(ctx)
        return LocalShell.run(ctx, "appops set ${pkg(ctx)} SYSTEM_ALERT_WINDOW allow; true").isSuccess
    }
}
