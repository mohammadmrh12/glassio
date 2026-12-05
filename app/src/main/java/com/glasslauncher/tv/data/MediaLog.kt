package com.glasslauncher.tv.data

/**
 * One line in Glassio's log for a video that failed (background, screensaver, trailer, camera): what failed, the
 * error, the video's format (codec, size, frame rate) and the decoder's own words. A report with only
 * "DECODING_FAILED" (#39, a Fire TV's green screensaver) couldn't say which video or which decoder.
 */
/**
 * A video played under or beside Glassio's own screens (the background, a trailer, a camera, the screensaver with its
 * island and clock) never tells the TV its frame rate. By default the player does (to let the TV match the display to
 * the film), and the Streamer then held all of Glassio at that rate, 30 frames a second or less, whenever the screen
 * was at rest: `dumpsys SurfaceFlinger` → FrameRateOverrides {Glassio, 30 Hz}. A short move after a rest (the menu
 * closing, coming back from Settings or the Library) then ran at 30 frames a second over a video, 60 over a picture.
 */
object MediaLog {
    /** See above: [p] plays under or beside Glassio's screens and must not set the TV's (and so Glassio's) frame rate. */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    fun underGlassio(p: androidx.media3.exoplayer.ExoPlayer) { p.videoChangeFrameRateStrategy = androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF }

    private val seen = java.util.concurrent.ConcurrentHashMap<String, Int>()
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    fun error(where: String, player: androidx.media3.common.Player?, e: androidx.media3.common.PlaybackException, hevcOf: Settings? = null) {
        val f = (player as? androidx.media3.exoplayer.ExoPlayer)?.videoFormat
        val fmt = f?.let { listOfNotNull(it.sampleMimeType, it.codecs, "${it.width}x${it.height}".takeIf { _ -> it.width > 0 },
            if (it.frameRate > 0) "${it.frameRate.toInt()} fps" else null).joinToString(" ") } ?: "no video format yet"
        val why = generateSequence(e.cause) { it.cause }.take(3).joinToString(" ← ") { c -> c.javaClass.simpleName + (c.message?.let { ": " + it.take(160) } ?: "") }
        Glog.w("$where: video error ${e.errorCodeName} · $fmt" + (if (why.isNotBlank()) " · $why" else ""))
        // (The same failure a third time since the start: a problem worth a report, Health.)
        val key = "$where|${e.errorCodeName}|${f?.sampleMimeType}"
        val n = (seen[key] ?: 0) + 1; seen[key] = n
        Health.event("video", "$where: ${e.errorCodeName}", "$fmt $why")
        // (A camera or a link that doesn't answer is the network's or the camera's own: logged, never reported.)
        // (Only failing to connect or a timeout: a 403, a missing file, no permission… are worth a report.)
        val network = e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT
        if (n == 3 && !network) Health.offerApp("video", "$where: the same video error again and again (${e.errorCodeName})", "$fmt\n$why\n" + DeviceFacts.line(Health.ctxOrNull() ?: return), key)
        // The background's and the screensaver's videos (never a camera: a decoder that can't start there is often
        // one too many at once): an HEVC file that fails to decode means this TV's HEVC decoder can't be trusted
        // (#53: OMX.MS.HEVC.Decoder on a Fire TV, a green picture), so only H.264 plays here from now on.
        if (hevcOf != null && e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED &&
            Regex("hevc|h\\.?265|hvc1|hev1", RegexOption.IGNORE_CASE).containsMatchIn("$fmt $why")) {
            if (!hevcOf.hevcFailed) {
                hevcOf.hevcFailed = true
                Glog.w("HEVC fails on this TV: only H.264 videos from now on (Settings → Background & screensaver → HEVC videos)")
            }
        }
    }
}
