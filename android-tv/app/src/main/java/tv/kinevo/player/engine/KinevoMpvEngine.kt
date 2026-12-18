package tv.kinevo.player.engine

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib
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

    fun loadFile(uri: String) {
        if (initialized) MPVLib.command(arrayOf("loadfile", uri))
    }

    fun togglePause() {
        if (initialized) MPVLib.command(arrayOf("cycle", "pause"))
    }

    fun seekBy(seconds: Int) {
        if (initialized) MPVLib.command(arrayOf("seek", seconds.toString(), "relative+keyframes"))
    }

    fun release() {
        if (!initialized) return
        runCatching { MPVLib.destroy() }
        initialized = false
    }
}
