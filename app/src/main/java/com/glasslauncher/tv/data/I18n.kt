package com.glasslauncher.tv.data

/**
 * App language (System → Language). English is the source. Each other language has its words in two places: the
 * small table below (written by hand, it comes first) and `assets/i18n/<code>.tsv` (every text of the screens:
 * "English<TAB>translation" a line, a line break written as \n), read when the language is chosen. Whatever is
 * in neither stays in English: a sentence put together from parts (a number, a name inside it) most of all.
 *
 * The screens need no call of their own: `ui.Text` looks every text up here.
 */
object I18n {
    /** Set once by the app: the language's file is read from its assets. Without it (unit tests) only the table counts. */
    @Volatile var assets: android.content.res.AssetManager? = null
    @Volatile var lang: String = "en"
        // (The words are read first and the language set after: another thread (the phone page's) asking between the two
        // got the new language's table with the old one's words, and kept it.)
        set(v) { val was = field; load(v); field = v; synchronized(built) { built.clear() }; if (was != v) rev.intValue++ }
    /**
     * The locale for a date written in words (the large clock's, the menu's, the screensaver's, the island's, the top
     * bar's): the days' and months' names in Glassio's language, with Western digits. They were English in every
     * language (#58: "the day of the week and month appear in English even though I have Glassio in Spanish").
     */
    val dateLocale: java.util.Locale get() = if (lang == "en" || lang.isBlank()) java.util.Locale.ENGLISH else runCatching { java.util.Locale.forLanguageTag("$lang-u-nu-latn") }.getOrDefault(java.util.Locale.ENGLISH)
    /**
     * A date in words with each part where the language has it. [pattern] is how English is written here: Japanese has the
     * month first, Spanish "de" before it, Arabic a comma of its own.
     */
    fun date(pattern: String, at: java.util.Date = java.util.Date(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val l = dateLocale
        val p = if (l == java.util.Locale.ENGLISH) pattern else android.text.format.DateFormat.getBestDateTimePattern(l, pattern.filter { it.isLetter() })
        return java.text.SimpleDateFormat(p, l).apply { timeZone = zone }.format(at)
    }
    /** Read from the right: Arabic and Persian. */
    val rtl: Boolean get() = lang == "ar" || lang == "fa"
    /** Counts the changes of language: a text on screen reads it, so it is drawn again in the new language at once. */
    val rev = androidx.compose.runtime.mutableIntStateOf(0)

    /** Code → its own name, in the order the setting cycles through. */
    val LANGS = linkedMapOf(
        "en" to "English", "ar" to "العربية", "fa" to "فارسی", "tr" to "Türkçe", "fr" to "Français",
        "es" to "Español", "de" to "Deutsch", "ru" to "Русский", "pt" to "Português",
        "it" to "Italiano", "ja" to "日本語", "hi" to "हिन्दी", "ms" to "Bahasa Melayu",
        // (Swedish: asked for in #136.)
        "sv" to "Svenska", "nl" to "Nederlands",
    )
    /**
     * The language of words from outside (synopses, trailers' subtitles) until one is chosen: the TV's, or Glassio's when
     * one was chosen for it ([chosen]: "auto" or a code), as [among] writes it; English when it isn't there.
     */
    fun textLang(chosen: String, among: Collection<String>, tv: java.util.Locale = android.content.res.Resources.getSystem().configuration.locales[0]): String {
        val l = if (chosen == "auto" || chosen == tv.language) tv else java.util.Locale.forLanguageTag(chosen)
        val code = when (l.language) { "iw" -> "he"; "in" -> "id"; else -> l.language }
        val region = when {
            code == "es" && l.country.isNotEmpty() && l.country != "ES" -> "MX" // (Latin America's Spanish.)
            code == "zh" && (l.script == "Hant" || l.country == "HK" || l.country == "MO") -> "TW"
            else -> l.country
        }
        return listOf("$code-$region", code).firstOrNull { it in among } ?: "en"
    }

    /** The TV's own language, when Glassio has it; else English. */
    fun deviceLang(): String = runCatching { android.content.res.Resources.getSystem().configuration.locales[0].language }.getOrNull()
        ?.let { if (it == "iw") "he" else it }?.takeIf { it in LANGS } ?: "en"
    private val COLS = listOf("ar", "fa", "tr", "fr", "es", "de", "ru", "pt", "it", "ja", "hi", "ms", "sv", "nl")

    /** The chosen language's words from its file, and the language they are for. */
    @Volatile private var words: Map<String, String> = emptyMap()
    @Volatile private var wordsOf = "en"

    /** Reads the language's file (a few hundred KB at most; once, when the app starts or the language changes). */
    private fun load(code: String) {
        val a = assets ?: return
        if (code == wordsOf) return
        words = if (code == "en") emptyMap() else runCatching {
            a.open("i18n/$code.tsv").bufferedReader().useLines { lines -> parse(lines) } +
                // (The GitHub build's own words: Gemini's helpers. The file isn't in the Play build.)
                (if (Store.PLAY) emptyMap() else runCatching { a.open("i18n/$code.github.tsv").bufferedReader().useLines { lines -> parse(lines) } }.getOrDefault(emptyMap()))
        }.onFailure { Glog.w("Language $code", it) }.getOrDefault(emptyMap())
        templates = templatesOf(words)
        synchronized(built) { built.clear() }
        wordsOf = code
    }

    /** Unit tests: the words as if read from a language's file. */
    fun useForTest(w: Map<String, String>) { words = w; templates = templatesOf(w); synchronized(built) { built.clear() } }

    fun parse(lines: Sequence<String>): Map<String, String> {
        val m = HashMap<String, String>(2048)
        for (l in lines) {
            val i = l.indexOf('\t')
            if (i <= 0 || i == l.lastIndex) continue
            m[l.substring(0, i).replace("\\n", "\n")] = l.substring(i + 1).replace("\\n", "\n")
        }
        return m
    }

    private fun find(s: String, col: Int): String? = TABLE[s]?.getOrNull(col)?.takeIf { it.isNotBlank() } ?: words[s]

    /** A word that is [english] on screen and means something else elsewhere (Clear: to empty, no clouds, a kind of glass): the languages know it by [key]. */
    fun tr(key: String, english: String): String = tr(key).let { if (it == key) english else it }

    /** A sentence round [values], each standing where the language has it: say("Signed in as {n}", name). A value that is Glassio's own word comes translated. */
    fun say(s: String, vararg values: String): String = fill(tr(s), values.toList()) ?: s

    fun tr(s: String): String {
        if (lang == "en" || s.isBlank()) return s
        val col = COLS.indexOf(lang).takeIf { it >= 0 } ?: return s
        whole(s, col)?.let { return it }
        // A text put together on the way to the screen ("On · 30 s", "12 videos", "Sign out of Trakt?"): worked out
        // once and kept, since it is asked for again at every drawing.
        if (s.length > 400) return s
        synchronized(built) { if (builtFor != lang) { built.clear(); builtFor = lang }; built[s] }?.let { return it }
        val made = compose(s, col) ?: s
        synchronized(built) { if (built.size >= 800) built.clear(); built[s] = made }
        return made
    }

    /** The text as one key: itself, a row under another ("  · Name"), a link ("→ Name"), or with spaces around it. */
    private fun whole(s: String, col: Int): String? {
        find(s, col)?.let { return it }
        if (s.startsWith("  · ")) find(s.removePrefix("  · "), col)?.let { return "  · $it" }
        if (s.startsWith("→ ")) find(s.removePrefix("→ "), col)?.let { return "→ $it" }
        val t = s.trim()
        if (t.length != s.length && t.isNotEmpty()) find(t, col)?.let { return s.replace(t, it) }
        return null
    }

    private val built = HashMap<String, String>()
    private var builtFor = ""
    private val NUMBER = Regex("\\d+(?:[.,]\\d+)?")

    /** Parts joined with " · " each in turn; then the text with its numbers taken out ("{n} min"); then a sentence around a name. */
    private fun compose(s: String, col: Int): String? {
        if (" · " in s) {
            var any = false
            val parts = s.split(" · ").map { p -> (whole(p, col) ?: inside(p, col))?.also { any = true } ?: p }
            return if (any) parts.joinToString(" · ") else null
        }
        return inside(s, col)
    }

    /** [one] on the words without the spaces around them ("  ·  4 km/h"), which stay. */
    private fun inside(s: String, col: Int): String? = s.trim().let { t -> one(t, col)?.let { s.replace(t, it) } }

    private fun one(s: String, col: Int): String? {
        if (s.isEmpty()) return null
        // Numbers: the key has {n} where each stands, the translation gets them back in the same order.
        val nums = NUMBER.findAll(s).map { it.value }.toList()
        if (nums.isNotEmpty() && nums.size <= 4) find(NUMBER.replace(s, "{n}"), col)?.let { return fill(it, nums) }
        // A name or any other value inside a sentence.
        if (s.length < 6 || ' ' !in s) return null
        for (t in templates) {
            if (!s.startsWith(t.head) || !s.endsWith(t.tail)) continue
            val m = t.rx.matchEntire(s) ?: continue
            val values = m.groupValues.drop(1)
            // (A value at an open end, "Update {n}", "{n} videos", must be one word, or a title like "Update on the war"
            // took it, but for what follows a colon, "Sync failed: …": a name there goes through [say]. The values
            // themselves are names: never translated, "Remove “Home”?" kept its Home.)
            fun long(v: String) = v.any { it.isWhitespace() }
            if (t.head.isBlank() && long(values.first()) || t.tail.isBlank() && !t.colon && long(values.last())) continue
            // (A reason may stand there, "Sync failed: Wrong user name or password": a whole sentence of Glassio's own is translated.)
            return fill(t.out, values.mapIndexed { i, v -> reason(v, col, t.colon && i == values.lastIndex) ?: v })
        }
        // ("Trakt: Can't reach the server": a name of its own, then the reason.)
        return s.indexOf(": ").takeIf { it > 0 }?.let { i -> reason(s.substring(i + 2), col, true)?.let { s.substring(0, i + 2) + it } }
    }

    private fun reason(s: String, col: Int, afterColon: Boolean): String? = if (s.count { it == ' ' } < 2) null else whole(s, col) ?: if (afterColon) one(s, col) else null

    private fun fill(translated: String, values: List<String>): String? {
        val parts = translated.split("{n}")
        if (parts.size != values.size + 1) return null
        return buildString { parts.forEachIndexed { i, p -> append(p); if (i < values.size) append(values[i]) } }
    }

    /** The sentences with a value inside ("Sign out of {n}?"), from the language's file: enough fixed words to be told apart. */
    private class Template(val head: String, val tail: String, val colon: Boolean, val fixed: Int, val rx: Regex, val out: String)
    @Volatile private var templates: List<Template> = emptyList()
    private fun templatesOf(words: Map<String, String>): List<Template> = words.entries.mapNotNull { (k, v) ->
        if ("{n}" !in k) return@mapNotNull null
        val parts = k.split("{n}")
        if (parts.sumOf { p -> p.count { it.isLetter() } } < 5) return@mapNotNull null
        runCatching { Template(parts.first(), parts.last(), parts[parts.size - 2].endsWith(": "), parts.sumOf { it.length }, Regex(parts.joinToString("(.+?)") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL), v) }.getOrNull()
    }.sortedByDescending { it.fixed } // ("Simkl: couldn't read (…)" before "Simkl: …".)

    // English | Arabic | Persian | Turkish | French | Spanish | German | Russian | Portuguese | Italian | Japanese | Hindi | Malay
    private val TABLE: Map<String, List<String>> = """
Settings|الإعدادات|تنظیمات|Ayarlar|Réglages|Ajustes|Einstellungen|Настройки|Ajustes
{n} min|{n} د|{n} دقیقه|{n} dk|{n} min|{n} min|{n} Min.|{n} мин|{n} min|{n} min|{n}分|{n} मिनट|{n} min|{n} min|{n} min
{n} h|{n} س|{n} ساعت|{n} sa|{n} h|{n} h|{n} Std.|{n} ч|{n} h|{n} h|{n}時間|{n} घंटे|{n} j|{n} tim|{n} uur
{n} d|{n} يوم|{n} روز|{n} gün|{n} j|{n} d|{n} T.|{n} дн|{n} d|{n} g|{n}日|{n} दिन|{n} hari|{n} d|{n} d
{n} installed: pick it on the left|ثُبِّت {n}: اختره من اليسار|{n} نصب شد: از سمت چپ انتخابش کنید|{n} yüklendi: soldan seçin|{n} installé : choisissez-le à gauche|{n} instalado: elígelo a la izquierda|{n} installiert: links auswählen|{n} установлен: выберите его слева|{n} instalado: escolha-o à esquerda|{n} installato: sceglilo a sinistra|{n} をインストールしました：左で選んでください|{n} इंस्टॉल हो गया: बाईं ओर से चुनें|{n} dipasang: pilih di sebelah kiri|{n} installerad: välj den till vänster|{n} geïnstalleerd: kies het links
Opens it: go to its sign-in page (its QR), and Glassio approves the code with {n}|يفتحه: اذهب إلى صفحة تسجيل الدخول (رمز QR)، ويوافق Glassio على الرمز بـ {n}|بازش می‌کند: به صفحهٔ ورود آن بروید (QR آن) و Glassio کد را با {n} تأیید می‌کند|Açar: giriş sayfasına gidin (QR'ı), Glassio kodu {n} ile onaylar|L'ouvre : allez à sa page de connexion (son QR), et Glassio approuve le code avec {n}|La abre: ve a su página de inicio de sesión (su QR) y Glassio aprueba el código con {n}|Öffnet sie: geh zu ihrer Anmeldeseite (ihr QR), und Glassio bestätigt den Code mit {n}|Открывает его: перейдите на страницу входа (её QR), и Glassio подтвердит код аккаунтом {n}|Abre-o: vá à página de login (o QR), e o Glassio aprova o código com {n}|La apre: vai alla sua pagina di accesso (il suo QR) e Glassio approva il codice con {n}|開きます：サインインページ（QR）に進むと、Glassio が {n} でコードを承認します|उसे खोलता है: उसके साइन-इन पेज (QR) पर जाएँ, और Glassio कोड {n} से मंज़ूर करता है|Membukanya: pergi ke halaman log masuknya (QR), dan Glassio meluluskan kod dengan {n}|Öppnar den: gå till dess inloggningssida (dess QR), och Glassio godkänner koden med {n}|Opent hem: ga naar de inlogpagina (de QR) en Glassio keurt de code goed met {n}
signed in with your Nuvio account|تم تسجيل الدخول بحساب Nuvio الخاص بك|با حساب Nuvio شما وارد شد|Nuvio hesabınızla oturum açıldı|connectée avec votre compte Nuvio|sesión iniciada con tu cuenta de Nuvio|mit deinem Nuvio-Konto angemeldet|выполнен вход с вашим аккаунтом Nuvio|conectado com a sua conta Nuvio|accesso eseguito con il tuo account Nuvio|Nuvio アカウントでサインインしました|आपके Nuvio खाते से साइन इन हो गया|log masuk dengan akaun Nuvio anda|inloggad med ditt Nuvio-konto|ingelogd met je Nuvio-account
signed in with your Stremio account|تم تسجيل الدخول بحساب Stremio الخاص بك|با حساب Stremio شما وارد شد|Stremio hesabınızla oturum açıldı|connectée avec votre compte Stremio|sesión iniciada con tu cuenta de Stremio|mit deinem Stremio-Konto angemeldet|выполнен вход с вашим аккаунтом Stremio|conectado com a sua conta Stremio|accesso eseguito con il tuo account Stremio|Stremio アカウントでサインインしました|आपके Stremio खाते से साइन इन हो गया|log masuk dengan akaun Stremio anda|inloggad med ditt Stremio-konto|ingelogd met je Stremio-account
no sign-in code seen; open its sign-in page and try again|لم يظهر رمز تسجيل دخول؛ افتح صفحة تسجيل الدخول وحاول مجددًا|کد ورودی دیده نشد؛ صفحهٔ ورودش را باز کنید و دوباره امتحان کنید|giriş kodu görülmedi; giriş sayfasını açıp yeniden deneyin|aucun code de connexion vu ; ouvrez sa page de connexion et réessayez|no se vio ningún código; abre su página de inicio de sesión y vuelve a intentarlo|kein Anmeldecode gesehen; öffne ihre Anmeldeseite und versuch es erneut|код входа не найден; откройте страницу входа и попробуйте снова|nenhum código de login visto; abra a página de login e tente de novo|nessun codice di accesso visto; apri la sua pagina di accesso e riprova|サインインコードが見つかりません。サインインページを開いてもう一度お試しください|कोई साइन-इन कोड नहीं दिखा; उसका साइन-इन पेज खोलें और फिर आज़माएँ|tiada kod log masuk dilihat; buka halaman log masuknya dan cuba lagi|ingen inloggningskod syntes; öppna dess inloggningssida och försök igen|geen inlogcode gezien; open de inlogpagina en probeer opnieuw
{n} is up to date|{n} محدّث|{n} به‌روز است|{n} güncel|{n} est à jour|{n} está actualizado|{n} ist aktuell|{n} — последняя версия|{n} está atualizado|{n} è aggiornato|{n} は最新です|{n} अपडेट है|{n} sudah terkini|{n} är uppdaterad|{n} is up-to-date
{n} updated|تم تحديث {n}|{n} به‌روز شد|{n} güncellendi|{n} mis à jour|{n} actualizado|{n} aktualisiert|{n} обновлён|{n} atualizado|{n} aggiornato|{n} を更新しました|{n} अपडेट हो गया|{n} dikemas kini|{n} uppdaterad|{n} bijgewerkt
No APK in its newest release|لا يوجد APK في أحدث إصدار له|در جدیدترین نسخه‌اش APK نیست|En yeni sürümünde APK yok|Aucun APK dans sa dernière version|No hay APK en su última versión|Kein APK in der neuesten Version|В последней версии нет APK|Nenhum APK na versão mais recente|Nessun APK nell'ultima versione|最新リリースに APK がありません|नवीनतम रिलीज़ में APK नहीं|Tiada APK dalam keluaran terbarunya|Ingen APK i den senaste versionen|Geen APK in de nieuwste versie
{n} is on the TV from Google Play|{n} موجود على التلفاز من Google Play|{n} از Google Play روی تلویزیون است|{n} TV'de Google Play'den yüklü|{n} est sur la TV depuis Google Play|{n} está en la TV desde Google Play|{n} ist aus Google Play auf dem TV|{n} установлен на ТВ из Google Play|{n} está na TV pelo Google Play|{n} è sulla TV da Google Play|{n} は Google Play からテレビに入っています|{n} Google Play से TV पर है|{n} ada pada TV dari Google Play|{n} finns på TV:n från Google Play|{n} staat op de tv vanuit Google Play
Install {n}|تثبيت {n}|نصب {n}|{n} yükle|Installer {n}|Instalar {n}|{n} installieren|Установить {n}|Instalar {n}|Installa {n}|{n} をインストール|{n} इंस्टॉल करें|Pasang {n}|Installera {n}|{n} installeren
Update to {n}|تحديث إلى {n}|به‌روزرسانی به {n}|{n} sürümüne güncelle|Mettre à jour en {n}|Actualizar a {n}|Auf {n} aktualisieren|Обновить до {n}|Atualizar para {n}|Aggiorna a {n}|{n} に更新|{n} पर अपडेट करें|Kemas kini ke {n}|Uppdatera till {n}|Bijwerken naar {n}
on the TV {n}|على التلفاز {n}|روی تلویزیون {n}|TV'de {n}|sur la TV {n}|en la TV {n}|auf dem TV {n}|на ТВ {n}|na TV {n}|sulla TV {n}|テレビ上 {n}|TV पर {n}|pada TV {n}|på TV:n {n}|op de tv {n}
{n} is on the TV now|أصبح {n} على التلفاز|{n} اکنون روی تلویزیون است|{n} artık TV'de|{n} est sur la TV|{n} ya está en la TV|{n} ist jetzt auf dem TV|{n} теперь на ТВ|{n} já está na TV|{n} è ora sulla TV|{n} がテレビに入りました|{n} अब TV पर है|{n} kini pada TV|{n} finns nu på TV:n|{n} staat nu op de tv
The first Nuvio, kept going|Nuvio الأول، مستمر|Nuvio اولیه، همچنان ادامه دارد|İlk Nuvio, sürdürülüyor|Le premier Nuvio, toujours suivi|El primer Nuvio, que sigue|Das erste Nuvio, weitergeführt|Первый Nuvio, продолжается|O primeiro Nuvio, mantido|Il primo Nuvio, ancora curato|最初の Nuvio、継続中|पहला Nuvio, जारी|Nuvio pertama, diteruskan|Första Nuvio, fortsatt|De eerste Nuvio, voortgezet
No APK for this TV in its newest release|لا يوجد APK لهذا التلفاز في أحدث إصدار|در جدیدترین نسخه APK برای این تلویزیون نیست|En yeni sürümde bu TV için APK yok|Aucun APK pour cette TV dans la dernière version|No hay APK para esta TV en la última versión|Kein APK für diesen TV in der neuesten Version|В последней версии нет APK для этого ТВ|Nenhum APK para esta TV na versão mais recente|Nessun APK per questa TV nell'ultima versione|最新リリースにこのテレビ用の APK がありません|नवीनतम रिलीज़ में इस TV के लिए APK नहीं|Tiada APK untuk TV ini dalam keluaran terbaru|Ingen APK för den här TV:n i senaste versionen|Geen APK voor deze tv in de nieuwste versie
The copy on the TV was signed by someone else: uninstall it first|النسخة على التلفاز موقّعة من جهة أخرى: أزلها أولًا|نسخه روی تلویزیون را دیگری امضا کرده: اول آن را حذف کنید|TV'deki kopya başkası tarafından imzalanmış: önce kaldırın|La copie sur la TV est signée par un autre : désinstallez-la d'abord|La copia de la TV la firmó otro: desinstálala primero|Die Kopie auf dem TV ist anders signiert: erst deinstallieren|Копия на ТВ подписана другим: сначала удалите её|A cópia na TV foi assinada por outro: desinstale primeiro|La copia sulla TV è firmata da altri: disinstallala prima|テレビ上のコピーは別の署名です：先にアンインストールしてください|TV पर मौजूद कॉपी किसी और ने साइन की है: पहले उसे हटाएँ|Salinan pada TV ditandatangani pihak lain: nyahpasang dahulu|Kopian på TV:n är signerad av någon annan: avinstallera den först|De versie op de tv is door iemand anders ondertekend: verwijder die eerst
Above {n}|فوق {n}|بالای {n}|{n} üstü|Au-dessus de {n}|Por encima de {n}|Über {n}|Выше {n}|Acima de {n}|Sopra {n}|{n}超|{n} से ऊपर|Melebihi {n}|Över {n}|Boven {n}
Below {n}|تحت {n}|زیر {n}|{n} altı|En dessous de {n}|Por debajo de {n}|Unter {n}|Ниже {n}|Abaixo de {n}|Sotto {n}|{n}未満|{n} से नीचे|Di bawah {n}|Under {n}|Onder {n}
{n} are open|{n} مفتوحة|{n} باز است|{n} açık|{n} ouverts|{n} abiertos|{n} offen|Открыто: {n}|{n} abertos|{n} aperti|{n}か所が開いています|{n} खुले हैं|{n} terbuka|{n} öppna|{n} staan open
under {n}%|تحت {n}%|زیر {n}%|%{n} altında|sous {n} %|por debajo del {n}%|unter {n} %|ниже {n}%|abaixo de {n}%|sotto il {n}%|{n}%未満|{n}% से कम|di bawah {n}%|under {n} %|onder {n}%
{n} under {n}%|{n} تحت {n}%|{n} زیر {n}%|{n} tanesi %{n} altında|{n} sous {n} %|{n} por debajo del {n}%|{n} unter {n} %|{n} ниже {n}%|{n} abaixo de {n}%|{n} sotto il {n}%|{n}件が{n}%未満|{n} {n}% से कम|{n} di bawah {n}%|{n} under {n} %|{n} onder {n}%
Connections|الاتصالات|اتصال‌ها|Bağlantılar|Connexions|Conexiones|Verbindungen|Подключения|Conexões
Catalogs & add-ons|الكتالوجات والإضافات
Add-ons|الإضافات
Carousel catalogs|كتالوجات العرض الدوّار
Catalogs in the carousel|الكتالوجات في العرض الدوّار
In the carousel|في العرض الدوّار
Your add-ons|إضافاتك
Add an add-on|إضافة إضافة جديدة
Add-on|إضافة
No add-ons yet|لا توجد إضافات بعد
Add from my phone (QR)|إضافة من هاتفي (QR)
Add add-on link|إضافة رابط إضافة
Connect to Nuvio|الاتصال بـ Nuvio
Remove add-on|إزالة الإضافة
From your Nuvio account|من حساب Nuvio الخاص بك
Add-ons from my Nuvio account|إضافات من حساب Nuvio الخاص بي
Catalogs from Stremio's add-ons|كتالوجات من إضافات Stremio
Refresh catalogs|تحديث الكتالوجات
Select all catalogs|تحديد كل الكتالوجات
Select none|إلغاء تحديد الكل
Catalogs for apps|كتالوجات التطبيقات
Apps and their catalogs|التطبيقات وكتالوجاتها
Continue Watching in app carousels|متابعة المشاهدة في عروض التطبيقات الدوّارة
Play opens the app|زر التشغيل يفتح التطبيق
Play opens the streaming app|زر التشغيل يفتح تطبيق البث
Find links with JustWatch|البحث عن الروابط عبر JustWatch
Country|الدولة
Accounts & profiles|الحسابات والملفات الشخصية|حساب‌ها و پروفایل‌ها|Hesaplar ve profiller|Comptes et profils|Cuentas y perfiles|Konten & Profile|Аккаунты и профили|Contas e perfis
Continue Watching & Library|متابعة المشاهدة والمكتبة|ادامه تماشا و کتابخانه|İzlemeye devam ve Kitaplık|Reprendre et Bibliothèque|Seguir viendo y Biblioteca|Weiterschauen & Mediathek|Продолжить и Библиотека|Continuar e Biblioteca
Look & menu|المظهر والقائمة|ظاهر و منو|Görünüm ve menü|Apparence et menu|Aspecto y menú|Aussehen & Menü|Вид и меню|Aparência e menu
Look, menu & widgets|المظهر والقائمة والأدوات|ظاهر، منو و ابزارک‌ها|Görünüm, menü ve widget'lar|Apparence, menu et widgets|Aspecto, menú y widgets|Aussehen, Menü & Widgets|Вид, меню и виджеты|Aparência, menu e widgets
Background & screensaver|الخلفية وشاشة التوقف|پس‌زمینه و محافظ صفحه|Arka plan ve ekran koruyucu|Fond et économiseur|Fondo y salvapantallas|Hintergrund & Bildschirmschoner|Фон и заставка|Fundo e proteção de tela
Music & app rows|الموسيقى وصفوف التطبيقات|موسیقی و ردیف برنامه‌ها|Müzik ve uygulama satırları|Musique et rangées d'apps|Música y filas de apps|Musik & App-Reihen|Музыка и ряды приложений|Música e filas de apps
Smart home|المنزل الذكي|خانه هوشمند|Akıllı ev|Maison connectée|Hogar inteligente|Smart Home|Умный дом|Casa inteligente
Other accounts|حسابات أخرى
Profiles|الملفات الشخصية
Profile|الملف الشخصي
At start|عند البدء
Name|الاسم
Picture|الصورة
Keep accounts the same|إبقاء الحسابات متطابقة
Where it comes from|من أين يأتي
Sources|المصادر
Clear the list|مسح القائمة
Library look|مظهر المكتبة
Lists in the Library|القوائم في المكتبة
+ saves to|+ يحفظ في
Library rows|صفوف المكتبة
Platform rows|صفوف المنصات
Services|الخدمات
Slides|الشرائح
What it shows|ما يعرضه
Title & info|العنوان والمعلومات
Buttons|الأزرار
Dots|النقاط
Pictures|الصور
Trailers|الإعلانات التشويقية
Place & size|المكان والحجم
Dock glass|زجاج شريط التطبيقات
Glass style|نمط الزجاج
Arrange apps|ترتيب التطبيقات
Icons|الأيقونات
Install an icon pack|تثبيت حزمة أيقونات
Extra icons|أيقونات إضافية
Inputs|المداخل
Glass|زجاج
Shapes & text|الأشكال والنص
Selection|التحديد
Behind pages|خلف الصفحات
Top bar|الشريط العلوي
Clock & weather|الساعة والطقس
Menu|القائمة
Menu items|عناصر القائمة
TV info|معلومات التلفاز
Photos|الصور
Your pictures & videos|صورك وفيديوهاتك
My pictures & videos|صوري وفيديوهاتي
Screensaver videos as background|فيديوهات شاشة التوقف كخلفية
Over the background|فوق الخلفية
Large clock|ساعة كبيرة
Info over photos|المعلومات فوق الصور
Screensaver · When|شاشة التوقف · التوقيت
Screensaver · What plays|شاشة التوقف · ما يُعرض
Screensaver · Trailers|شاشة التوقف · الإعلانات التشويقية
Screensaver · Videos|شاشة التوقف · الفيديوهات
Screensaver · Locked videos|شاشة التوقف · الفيديوهات المقفلة
Screensaver · On screen|شاشة التوقف · على الشاشة
Screensaver · Also on it|شاشة التوقف · وعليها أيضًا
Collections|المجموعات
My videos|فيديوهاتي
Music|الموسيقى
Music apps|تطبيقات الموسيقى
Music island|جزيرة الموسيقى
Island|الجزيرة
App rows (Channels)|صفوف التطبيقات (القنوات)
Apps with channels|تطبيقات لها قنوات
Page background|خلفية الصفحة
Hue lights|إضاءات Hue
Bridge|الجسر
Lights & areas|الإضاءات والمناطق
Hue colours|ألوان Hue
Hue follows the selection|Hue يتبع التحديد
Hue · Afterwards|Hue · بعد ذلك
Corner camera|كاميرا الزاوية
Multi-view|العرض المتعدد
Doorbell|جرس الباب
Pop-up look|مظهر النافذة المنبثقة
Home Assistant link|رابط Home Assistant
Home button & start|زر Home والتشغيل
Remote buttons|أزرار جهاز التحكم
Other TVs & backups|أجهزة تلفاز أخرى ونسخ احتياطية
Sync between TVs|المزامنة بين أجهزة التلفاز
App lock|قفل التطبيقات
TV|التلفاز
TV access (ADB)|الوصول إلى التلفاز (ADB)
New|جديد|جدید|Yeni|Nouveau|Nuevo|Neu|Новое|Novo
Changed|المُغيَّرة|تغییرکرده|Değişen|Modifié|Cambiado|Geändert|Изменено|Alterado
New settings|إعدادات جديدة
Changed settings|الإعدادات المُغيَّرة
Default|افتراضي
back to|العودة إلى
Back to default|العودة إلى الافتراضي
Go to it|الانتقال إليه
Cancel|إلغاء
On|تشغيل
Off|إيقاف
Mark them all as seen|تعليمها جميعًا كمقروءة
Every setting is as it comes|كل الإعدادات كما هي افتراضيًا
Catalogs|الكتالوجات|کاتالوگ‌ها|Kataloglar|Catalogues|Catálogos|Kataloge|Каталоги|Catálogos
Continue Watching|متابعة المشاهدة|ادامه تماشا|İzlemeye devam et|Reprendre|Seguir viendo|Weiterschauen|Продолжить просмотр|Continuar assistindo
Library|المكتبة|کتابخانه|Kitaplık|Bibliothèque|Biblioteca|Mediathek|Библиотека|Biblioteca
Carousel|العرض الدوّار|کاروسل|Karusel|Carrousel|Carrusel|Karussell|Карусель|Carrossel
Dock & icons|شريط التطبيقات والأيقونات|داک و آیکون‌ها|Dock ve simgeler|Dock et icônes|Dock e iconos|Dock & Symbole|Док и значки|Dock e ícones
Menu & themes|القائمة والسمات|منو و پوسته‌ها|Menü ve temalar|Menu et thèmes|Menú y temas|Menü & Designs|Меню и темы|Menu e temas
Background & glass|الخلفية والزجاج|پس‌زمینه و شیشه|Arka plan ve cam|Fond et verre|Fondo y cristal|Hintergrund & Glas|Фон и стекло|Fundo e vidro
Screensaver|شاشة التوقف|محافظ صفحه|Ekran koruyucu|Économiseur d'écran|Salvapantallas|Bildschirmschoner|Заставка|Protetor de tela
Cameras|الكاميرات|دوربین‌ها|Kameralar|Caméras|Cámaras|Kameras|Камеры|Câmeras
Performance|الأداء|کارایی|Performans|Performances|Rendimiento|Leistung|Производительность|Desempenho
Manage from phone|التحكم عبر الهاتف|مدیریت با گوشی|Telefondan yönet|Gérer depuis le téléphone|Gestionar desde el móvil|Vom Handy verwalten|Управление с телефона|Gerir pelo telemóvel
System|النظام|سیستم|Sistem|Système|Sistema|System|Система|Sistema
About|حول|درباره|Hakkında|À propos|Acerca de|Über|О программе|Sobre
Glassio settings|إعدادات Glassio|تنظیمات Glassio|Glassio ayarları|Réglages Glassio|Ajustes de Glassio|Glassio-Einstellungen|Настройки Glassio|Ajustes do Glassio
Android settings|إعدادات Android|تنظیمات اندروید|Android ayarları|Réglages Android|Ajustes de Android|Android-Einstellungen|Настройки Android|Ajustes do Android
Themes|السمات|پوسته‌ها|Temalar|Thèmes|Temas|Designs|Темы|Temas
Camera|الكاميرا|دوربین|Kamera|Caméra|Cámara|Kamera|Камера|Câmera
Background|الخلفية|پس‌زمینه|Arka plan|Arrière-plan|Fondo|Hintergrund|Фон|Fundo
Wi-Fi|Wi-Fi|وای‌فای|Wi-Fi|Wi-Fi|Wi-Fi|WLAN|Wi-Fi|Wi-Fi
Apps|التطبيقات|برنامه‌ها|Uygulamalar|Apps|Apps|Apps|Приложения|Apps
Hello|مرحبًا|سلام|Merhaba|Bonjour|Hola|Hallo|Привет|Olá
Let's connect and customise your Glassio|لنربط Glassio ونخصصه|بیایید Glassio را وصل و شخصی کنیم|Glassio'nu bağlayıp kişiselleştirelim|Connectons et personnalisons votre Glassio|Conectemos y personalicemos tu Glassio|Lass uns dein Glassio verbinden und anpassen|Давайте подключим и настроим Glassio|Vamos ligar e personalizar o seu Glassio
Get started|ابدأ|شروع|Başla|Commencer|Empezar|Los geht's|Начать|Começar
Restore a backup|استعادة نسخة احتياطية|بازیابی پشتیبان|Yedeği geri yükle|Restaurer une sauvegarde|Restaurar copia|Backup wiederherstellen|Восстановить копию|Restaurar cópia
Later|لاحقًا|بعداً|Sonra|Plus tard|Más tarde|Später|Позже|Mais tarde
Choose a look|اختر مظهرًا|ظاهر را انتخاب کنید|Bir görünüm seç|Choisissez un style|Elige un estilo|Wähle einen Look|Выберите вид|Escolha um visual
Connect|اتصال|اتصال|Bağlan|Connecter|Conectar|Verbinden|Подключить|Ligar
Next|التالي|بعدی|İleri|Suivant|Siguiente|Weiter|Далее|Seguinte
You're all set|كل شيء جاهز|همه چیز آماده است|Her şey hazır|Tout est prêt|Todo listo|Alles bereit|Всё готово|Tudo pronto
Start|ابدأ|شروع|Başla|Démarrer|Empezar|Start|Старт|Iniciar
Back|رجوع|بازگشت|Geri|Retour|Atrás|Zurück|Назад|Voltar
Done|تم|تمام|Bitti|Terminé|Listo|Fertig|Готово|Concluído
Open apps|التطبيقات المفتوحة|برنامه‌های باز|Açık uygulamalar|Apps ouvertes|Apps abiertas|Offene Apps|Открытые приложения|Apps abertas
No apps are open|لا توجد تطبيقات مفتوحة|هیچ برنامه‌ای باز نیست|Açık uygulama yok|Aucune app ouverte|No hay apps abiertas|Keine Apps offen|Нет открытых приложений|Nenhuma app aberta
Language|اللغة|زبان|Dil|Langue|Idioma|Sprache|Язык|Idioma
Theme|السمة|پوسته|Tema|Thème|Tema|Design|Тема|Tema
Picture quality|جودة الصورة|کیفیت تصویر|Resim kalitesi|Qualité d'image|Calidad de imagen|Bildqualität|Качество изображения|Qualidade de imagem
Shuffle all catalogs|ترتيب عشوائي لكل الكتالوجات|ترکیب همه کاتالوگ‌ها|Tüm katalogları karıştır|Mélanger tous les catalogues|Mezclar todos los catálogos|Alle Kataloge mischen|Перемешать все каталоги|Misturar todos os catálogos
Surprise me|فاجئني|غافلگیرم کن|Beni şaşırt|Surprends-moi|Sorpréndeme|Überrasch mich|Удиви меня|Surpreende-me
White logo|شعار أبيض|لوگوی سفید|Beyaz logo|Logo blanc|Logo blanco|Weißes Logo|Белый логотип|Logótipo branco
Back up now|نسخ احتياطي الآن|پشتیبان‌گیری اکنون|Şimdi yedekle|Sauvegarder|Copiar ahora|Jetzt sichern|Создать копию|Fazer cópia agora
Restore backup|استعادة النسخة الاحتياطية|بازیابی پشتیبان|Yedeği geri yükle|Restaurer|Restaurar copia|Wiederherstellen|Восстановить|Restaurar cópia
Hold Home|الضغط المطول على Home|نگه داشتن Home|Home'u basılı tut|Maintenir Home|Mantener Home|Home gedrückt halten|Удерживать Home|Manter Home
Glow|توهج|درخشش|Parıltı|Halo|Brillo|Leuchten|Свечение|Brilho
Icon zoom on focus|تكبير الأيقونة عند التحديد|بزرگ‌نمایی آیکون|Seçilince büyüt|Zoom de l'icône|Zoom del icono|Symbol-Zoom|Увеличение значка|Zoom do ícone
Ask before removing|السؤال قبل الإزالة|پرسیدن قبل از حذف|Kaldırmadan önce sor|Demander avant de retirer|Preguntar antes de quitar|Vor dem Entfernen fragen|Спрашивать перед удалением|Perguntar antes de remover
Menu order|ترتيب القائمة|ترتیب منو|Menü sırası|Ordre du menu|Orden del menú|Menü-Reihenfolge|Порядок меню|Ordem do menu
Open Glassio when the TV starts|فتح Glassio عند تشغيل التلفاز|باز کردن Glassio با روشن شدن تلویزیون|TV açılınca Glassio'yu aç|Ouvrir Glassio au démarrage|Abrir Glassio al encender|Glassio beim Start öffnen|Открывать Glassio при включении|Abrir o Glassio ao ligar
Run setup again|تشغيل الإعداد مرة أخرى|اجرای دوباره راه‌اندازی|Kurulumu yeniden çalıştır|Relancer la configuration|Repetir la configuración|Einrichtung erneut|Повторить настройку|Repetir configuração
Check for updates|التحقق من التحديثات|بررسی به‌روزرسانی|Güncellemeleri denetle|Rechercher des mises à jour|Buscar actualizaciones|Nach Updates suchen|Проверить обновления|Procurar atualizações
""".trim().lines().associate { l -> val p = l.split('|'); p[0] to p.drop(1) }
}
