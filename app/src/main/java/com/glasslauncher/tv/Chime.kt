package com.glasslauncher.tv

import com.glasslauncher.tv.data.Bg
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The alerts' sounds, made on the fly: no sound file, no extra permission. One per kind: the doorbell's "ding-dong", a
 * soft bell for a notification, two quick rising notes for a door, a light tick for motion, three rising notes for
 * someone coming home, and sharp beeps for an alarm. Played at *Alert volume*, the film or song playing lowered under
 * it for that moment, and silent in *Quiet hours* (an alarm still sounds).
 */
object Chime {
    const val DOORBELL = "doorbell"; const val NOTIFY = "notify"; const val DOOR = "door"; const val MOTION = "motion"
    const val ARRIVE = "arrive"; const val ALARM = "alarm"
    val KINDS = listOf(NOTIFY, DOORBELL, DOOR, MOTION, ARRIVE, ALARM)

    /** Its notes (Hz, start in s), how long it lasts (s) and how fast each note fades. */
    private class Sound(val notes: List<Pair<Double, Double>>, val len: Double, val fade: Double)
    private val SOUNDS = mapOf(
        DOORBELL to Sound(listOf(1318.5 to 0.0, 1046.5 to 0.42), 1.6, 3.2),      // E6, then C6
        NOTIFY to Sound(listOf(1568.0 to 0.0), 1.0, 4.0),                        // G6
        DOOR to Sound(listOf(880.0 to 0.0, 1174.7 to 0.13), 0.9, 6.0),           // A5, D6
        MOTION to Sound(listOf(2093.0 to 0.0), 0.35, 14.0),                      // C7, short
        ARRIVE to Sound(listOf(1046.5 to 0.0, 1318.5 to 0.14, 1568.0 to 0.28), 1.3, 4.5),
        ALARM to Sound(listOf(1760.0 to 0.0, 1760.0 to 0.22, 1760.0 to 0.44), 0.8, 11.0),
    )

    /** [hour] falls in the quiet hours [spec] ("22-7": from 22:00 to 07:00, across midnight; "off" never). */
    fun quietAt(spec: String, hour: Int): Boolean {
        val q = spec.split('-').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.size == 2 } ?: return false
        return if (q[0] <= q[1]) hour in q[0] until q[1] else hour >= q[0] || hour < q[1]
    }
    fun quiet(app: GlassApp): Boolean = quietAt(app.settings.haAlertQuiet, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))

    private val sample = android.os.Handler(android.os.Looper.getMainLooper())
    /** The volume's sound once its steps stop (*Back to default* steps several times at once: one sound, not seven). */
    fun sample(app: GlassApp) { sample.removeCallbacksAndMessages(null); sample.postDelayed({ play(app, NOTIFY, test = true) }, 350) }

    /** [test]: asked for in Settings (the volume, *Hear the sounds*): heard in the quiet hours too. */
    fun play(app: GlassApp, kind: String = DOORBELL, test: Boolean = false) = Bg.io("glass-chime") {
        if (!test && kind != ALARM && quiet(app)) return@io
        val snd = SOUNDS[kind] ?: SOUNDS.getValue(NOTIFY)
        val am = app.getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        // (What plays is lowered for the moment, never stopped: the TV's own ducking.)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()
        runCatching {
            val rate = 44100
            val len = (rate * snd.len).toInt()
            val pcm = ShortArray(len)
            for ((f, at) in snd.notes) {
                val start = (at * rate).toInt()
                for (i in start until len) {
                    val t = (i - start).toDouble() / rate
                    // A bell: the note with a quieter octave, a quick attack and a soft fade.
                    val env = (1 - exp(-t * 90)) * exp(-t * snd.fade)
                    val v = (sin(2 * PI * f * t) + 0.35 * sin(4 * PI * f * t)) * env * 0.33
                    pcm[i] = (pcm[i] + (v * Short.MAX_VALUE)).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
            }
            val track = AudioTrack.Builder().setAudioAttributes(attrs)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
            track.write(pcm, 0, pcm.size)
            track.setVolume(app.settings.haAlertVolume / 100f)
            am?.requestAudioFocus(focus)
            try { track.play(); Thread.sleep((snd.len * 1000).toLong() + 200) } finally { track.release(); am?.abandonAudioFocusRequest(focus) }
        }.onFailure { com.glasslauncher.tv.data.Glog.w("Chime", it) }
    }

    /** A voice engine is there and on (Google's Speech Services can be switched off in the TV's apps). */
    fun hasVoice(ctx: android.content.Context): Boolean =
        ctx.packageManager.queryIntentServices(android.content.Intent(android.speech.tts.TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isNotEmpty()

    @Volatile private var tts: android.speech.tts.TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var ttsAt = 0L
    /** Reads [text] out in Glassio's language with the TV's own voice (*Read alerts aloud*); nothing in the quiet hours. */
    fun say(app: GlassApp, text: String) {
        if (!app.settings.haAlertSpeak || text.isBlank() || quiet(app)) return
        val loc = java.util.Locale.forLanguageTag(com.glasslauncher.tv.data.I18n.dateLocale.language)
        fun speak(t: android.speech.tts.TextToSpeech) {
            if (t.isLanguageAvailable(loc) < android.speech.tts.TextToSpeech.LANG_AVAILABLE) { com.glasslauncher.tv.data.Glog.i("Alert: the TV's voice has no ${loc.language}"); return }
            t.language = loc
            val p = android.os.Bundle().apply { putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME, app.settings.haAlertVolume / 100f) }
            // (After the chime, as a doorbell's voice comes after its ring.)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ t.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, p, "glassio-alert") }, 900)
        }
        tts?.takeIf { ttsReady }?.let { speak(it); return }
        // (Still starting: this alert goes unread. A start that failed (the voice switched off, then on again) is tried
        // anew after 10 s: a failure can come inside the constructor, before [tts] is even set.)
        if (tts != null && android.os.SystemClock.uptimeMillis() - ttsAt < 10_000) return
        tts?.let { runCatching { it.shutdown() } }
        ttsReady = false; ttsAt = android.os.SystemClock.uptimeMillis()
        tts = android.speech.tts.TextToSpeech(app) { status ->
            ttsReady = status == android.speech.tts.TextToSpeech.SUCCESS
            if (ttsReady) tts?.let { speak(it) } else com.glasslauncher.tv.data.Glog.i("Alert: the TV has no voice to read it")
        }
    }
}
