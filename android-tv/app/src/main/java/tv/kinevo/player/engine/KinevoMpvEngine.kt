package tv.kinevo.player.engine

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import tv.kinevo.player.network.TrackInfo
import java.io.File

object KinevoMpvEngine {

    const val DEMUXER_MAX_BYTES = "108MiB"
    const val DEMUXER_BACK_BYTES = "44MiB"
    const val READAHEAD_SECONDS = "18"
    const val HWDEC_MODE = "mediacodec-copy"

    private var initialized = false

    fun installConfigIfNeeded(context: Context): File {
        val confDir = File(context.filesDir, "mpv").apply { mkdirs() }
        val confFile = File(confDir, "mpv.conf")
        context.assets.open("mpv.conf").use { input ->
            confFile.outputStream().use { output -> input.copyTo(output) }
        }
        return confFile
    }

    fun init(context: Context) {
        if (initialized) return
        val confDir = installConfigIfNeeded(context).parentFile?.absolutePath ?: context.filesDir.absolutePath
        MPVLib.create(context.applicationContext)
        MPVLib.setOptionString("config", "yes")
        MPVLib.setOptionString("config-dir", confDir)
        MPVLib.setOptionString("hwdec", HWDEC_MODE)
        MPVLib.setOptionString("demuxer-max-bytes", DEMUXER_MAX_BYTES)
        MPVLib.setOptionString("demuxer-max-back-bytes", DEMUXER_BACK_BYTES)
        MPVLib.setOptionString("demuxer-readahead-secs", READAHEAD_SECONDS)
        MPVLib.setOptionString("cache", "yes")
        MPVLib.setOptionString("sub-ass", "yes")
        MPVLib.setOptionString("sub-auto", "fuzzy")
        MPVLib.setOptionString("slang", "spa,es,eng")
        MPVLib.setOptionString("alang", "eng,spa,es")
        MPVLib.init()
        initialized = true
    }

    fun attachSurface(surface: Surface) {
        if (initialized) MPVLib.attachSurface(surface)
    }

    fun detachSurface() {
        if (initialized) MPVLib.detachSurface()
    }

    fun loadFile(uri: String, startPositionSec: Double = 0.0) {
        if (!initialized) return
        if (startPositionSec > 1.0) {
            MPVLib.setPropertyString("start", startPositionSec.toString())
        } else {
            MPVLib.setPropertyString("start", "none")
        }
        MPVLib.command(arrayOf("loadfile", uri, "replace"))
        MPVLib.setPropertyString("pause", "no")
    }

    fun addSubtitle(uri: String, select: Boolean = false) {
        if (!initialized) return
        val mode = if (select) "select" else "auto"
        MPVLib.command(arrayOf("sub-add", uri, mode))
    }

    fun togglePause() {
        if (initialized) MPVLib.command(arrayOf("cycle", "pause"))
    }

    fun stopPlayback() {
        if (initialized) MPVLib.command(arrayOf("stop"))
    }

    fun isPaused(): Boolean {
        if (!initialized) return false
        return MPVLib.getPropertyString("pause") == "yes"
    }

    fun seekBy(seconds: Int) {
        if (initialized) MPVLib.command(arrayOf("seek", seconds.toString(), "relative+keyframes"))
    }

    fun seekAbsolute(seconds: Double) {
        if (initialized) MPVLib.command(arrayOf("seek", seconds.coerceAtLeast(0.0).toString(), "absolute+keyframes"))
    }

    fun getTimePos(): Double {
        if (!initialized) return 0.0
        return runCatching { MPVLib.getPropertyDouble("time-pos") ?: 0.0 }.getOrDefault(0.0)
    }

    fun getDuration(): Double {
        if (!initialized) return 0.0
        return runCatching { MPVLib.getPropertyDouble("duration") ?: 0.0 }.getOrDefault(0.0)
    }

    fun getSubDelayMs(): Int {
        if (!initialized) return 0
        return runCatching { ((MPVLib.getPropertyDouble("sub-delay") ?: 0.0) * 1000).toInt() }.getOrDefault(0)
    }

    fun setSubDelayMs(ms: Int) {
        if (!initialized) return
        MPVLib.setPropertyString("sub-delay", (ms / 1000.0).toString())
    }

    fun getAudioDelayMs(): Int {
        if (!initialized) return 0
        return runCatching { ((MPVLib.getPropertyDouble("audio-delay") ?: 0.0) * 1000).toInt() }.getOrDefault(0)
    }

    fun setAudioDelayMs(ms: Int) {
        if (!initialized) return
        MPVLib.setPropertyString("audio-delay", (ms / 1000.0).toString())
    }

    fun listTracks(targetType: String): List<TrackInfo> {
        if (!initialized) return emptyList()
        val count = runCatching { MPVLib.getPropertyInt("track-list/count") ?: 0 }.getOrDefault(0)
        val result = mutableListOf<TrackInfo>()
        for (i in 0 until count) {
            val type = runCatching { MPVLib.getPropertyString("track-list/$i/type") }.getOrNull() ?: continue
            if (type != targetType) continue
            val id = runCatching { MPVLib.getPropertyInt("track-list/$i/id") ?: 0 }.getOrDefault(0)
            val title = runCatching { MPVLib.getPropertyString("track-list/$i/title") }.getOrNull().orEmpty()
            val lang = runCatching { MPVLib.getPropertyString("track-list/$i/lang") }.getOrNull().orEmpty()
            val codec = runCatching { MPVLib.getPropertyString("track-list/$i/codec") }.getOrNull().orEmpty()
            val selected = runCatching { MPVLib.getPropertyString("track-list/$i/selected") }.getOrNull() == "yes"
            result.add(TrackInfo(id = id, title = title, lang = lang, codec = codec, selected = selected))
        }
        return result
    }

    fun selectAudioTrack(id: Int) {
        if (initialized) MPVLib.setPropertyString("aid", id.toString())
    }

    fun selectSubtitleTrack(id: Int?) {
        if (initialized) MPVLib.setPropertyString("sid", id?.toString() ?: "no")
    }

    fun release() {
        if (!initialized) return
        runCatching { MPVLib.destroy() }
        initialized = false
    }
}
