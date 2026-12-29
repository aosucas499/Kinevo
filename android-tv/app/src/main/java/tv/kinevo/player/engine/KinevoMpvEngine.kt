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

    const val HWDEC_COPY = "mediacodec-copy"
    const val HWDEC_EMBED = "mediacodec"
    const val HWDEC_SOFTWARE = "no"

    private var initialized = false
    private var surfaceAttached = false
    private var currentHwdec = HWDEC_EMBED
    private var earcPassthrough = false
    private val assTagRegex = Regex("\\{[^}]*\\}")
    private val htmlTagRegex = Regex("<[^>]+>")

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
        // Mantener vo=null hasta que exista un Surface válido con android-surface-size
        MPVLib.setOptionString("vo", "null")
        MPVLib.setOptionString("force-window", "no")
        MPVLib.setOptionString("gpu-context", "android")
        MPVLib.setOptionString("gpu-api", "opengl")
        MPVLib.setOptionString("opengl-es", "yes")
        MPVLib.setOptionString("hwdec", currentHwdec)
        MPVLib.setOptionString("hwdec-codecs", "all")
        MPVLib.setOptionString("demuxer-max-bytes", DEMUXER_MAX_BYTES)
        MPVLib.setOptionString("demuxer-max-back-bytes", DEMUXER_BACK_BYTES)
        MPVLib.setOptionString("demuxer-readahead-secs", READAHEAD_SECONDS)
        MPVLib.setOptionString("cache", "yes")
        MPVLib.setOptionString("ao", "audiotrack,opensles")
        MPVLib.setOptionString("audio-spdif", "")
        MPVLib.setOptionString("sub-visibility", "yes")
        MPVLib.setOptionString("sub-ass", "yes")
        MPVLib.setOptionString("sub-auto", "fuzzy")
        MPVLib.setOptionString("slang", "spa,es,eng")
        MPVLib.setOptionString("alang", "spa,es,eng,en")
        MPVLib.setOptionString("msg-level", "all=warn")
        MPVLib.init()
        initialized = true
    }

    private fun preferredVo(): String =
        if (currentHwdec == HWDEC_EMBED) "mediacodec_embed" else "gpu"

    fun attachSurface(surface: Surface, width: Int = 0, height: Int = 0) {
        if (!initialized) return
        runCatching {
            MPVLib.attachSurface(surface)
            surfaceAttached = true
            if (width > 0 && height > 0) {
                MPVLib.setPropertyString("android-surface-size", "${width}x${height}")
            }
            MPVLib.setPropertyString("force-window", "yes")
            MPVLib.setPropertyString("vo", preferredVo())
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        if (!initialized || width <= 0 || height <= 0) return
        runCatching {
            MPVLib.setPropertyString("android-surface-size", "${width}x${height}")
        }
    }

    fun detachSurface() {
        if (!initialized) return
        surfaceAttached = false
        runCatching {
            MPVLib.setPropertyString("vo", "null")
            MPVLib.setPropertyString("force-window", "no")
            MPVLib.detachSurface()
        }
    }

    fun getDecoderMode(): String = currentHwdec

    fun setDecoderMode(mode: String) {
        currentHwdec = when (mode) {
            HWDEC_EMBED -> HWDEC_EMBED
            HWDEC_SOFTWARE -> HWDEC_SOFTWARE
            else -> HWDEC_COPY
        }
        if (!initialized) return
        runCatching {
            MPVLib.setPropertyString("hwdec", currentHwdec)
            if (surfaceAttached) {
                MPVLib.setPropertyString("vo", preferredVo())
            }
        }
    }

    fun isEarcPassthrough(): Boolean = earcPassthrough

    fun setEarcPassthrough(enabled: Boolean) {
        earcPassthrough = enabled
        if (!initialized) return
        runCatching {
            MPVLib.setPropertyString("audio-spdif", if (enabled) "ac3,eac3,dts-hd,dts" else "")
        }
    }

    fun loadFile(uri: String, startPositionSec: Double = 0.0) {
        if (!initialized) return
        if (surfaceAttached) {
            runCatching {
                MPVLib.setPropertyString("force-window", "yes")
                MPVLib.setPropertyString("vo", preferredVo())
            }
        }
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
        runCatching {
            MPVLib.setPropertyString("sub-visibility", "yes")
            MPVLib.command(arrayOf("sub-add", uri, mode))
        }
    }

    fun getActiveSubtitleText(): String {
        if (!initialized) return ""
        val raw = runCatching { MPVLib.getPropertyString("sub-text") }.getOrNull().orEmpty()
        if (raw.isBlank()) return ""
        return raw
            .replace(assTagRegex, "")
            .replace(htmlTagRegex, "")
            .trim()
    }

    fun isFileLoaded(): Boolean {
        if (!initialized) return false
        val tracks = runCatching { MPVLib.getPropertyInt("track-list/count") ?: 0 }.getOrDefault(0)
        return tracks > 0 || getDuration() > 0.0
    }

    fun isPlaybackFinished(): Boolean {
        if (!initialized) return false
        return runCatching {
            val eof = MPVLib.getPropertyString("eof-reached") == "yes"
            val idle = MPVLib.getPropertyString("idle-active") == "yes"
            eof || idle
        }.getOrDefault(false)
    }

    fun getDiagnostics(): String {
        if (!initialized) return ""
        val vo = runCatching { MPVLib.getPropertyString("current-vo") }.getOrNull().orEmpty()
        val hw = runCatching { MPVLib.getPropertyString("hwdec-current") }.getOrNull().orEmpty()
        val vCodec = runCatching { MPVLib.getPropertyString("video-codec") }.getOrNull().orEmpty()
        val w = runCatching { MPVLib.getPropertyInt("video-params/w") ?: 0 }.getOrDefault(0)
        val h = runCatching { MPVLib.getPropertyInt("video-params/h") ?: 0 }.getOrDefault(0)
        val aCodec = runCatching { MPVLib.getPropertyString("audio-codec-name") }.getOrNull().orEmpty()
        val parts = mutableListOf<String>()
        if (w > 0 && h > 0) parts.add("${w}x${h}")
        if (vCodec.isNotBlank()) parts.add(vCodec.substringBefore(" "))
        if (vo.isNotBlank()) parts.add("vo=$vo")
        if (hw.isNotBlank()) parts.add("hw=$hw")
        if (aCodec.isNotBlank()) parts.add("aud=$aCodec")
        return parts.joinToString(" · ")
    }

    fun togglePause() {
        if (initialized) MPVLib.command(arrayOf("cycle", "pause"))
    }

    fun stopPlayback() {
        if (initialized) MPVLib.command(arrayOf("stop"))
    }

    fun isPaused(): Boolean {
        if (!initialized) return false
        return runCatching { MPVLib.getPropertyString("pause") == "yes" }.getOrDefault(false)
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
        if (!initialized) return
        runCatching {
            if (id == null) {
                MPVLib.setPropertyString("sid", "no")
            } else {
                MPVLib.setPropertyString("sub-visibility", "yes")
                MPVLib.setPropertyString("sid", id.toString())
            }
        }
    }

    fun release() {
        if (!initialized) return
        surfaceAttached = false
        runCatching { MPVLib.destroy() }
        initialized = false
    }
}
