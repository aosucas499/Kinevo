package tv.kinevo.player.network

import java.util.Locale

enum class SourceProtocol { SMB, NFS, USB }

data class NetworkServer(
    val id: String,
    val name: String,
    val protocol: SourceProtocol,
    val host: String,
    val sharePath: String,
    val port: Int = if (protocol == SourceProtocol.NFS) 2049 else 445,
    val username: String = "",
    val password: String = "",
    val domain: String = ""
)

data class BrowserEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val isVideo: Boolean = false,
    val isSubtitle: Boolean = false
)

data class DiscoveredHost(
    val ip: String,
    val hasSmb: Boolean,
    val hasNfs: Boolean
)

data class PlaybackProgress(
    val key: String,
    val positionSec: Double,
    val durationSec: Double,
    val updatedAt: Long
)

data class TrackInfo(
    val id: Int,
    val title: String,
    val lang: String,
    val codec: String,
    val selected: Boolean
)

object MediaFormats {
    val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts", "mts",
        "webm", "flv", "wmv", "mpg", "mpeg", "vob", "ogm", "3gp"
    )

    val SUBTITLE_EXTENSIONS = setOf("ass", "ssa", "srt", "vtt", "sub")

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun isVideo(name: String): Boolean = extensionOf(name) in VIDEO_EXTENSIONS

    fun isSubtitle(name: String): Boolean = extensionOf(name) in SUBTITLE_EXTENSIONS

    fun stemOf(name: String): String = name.substringBeforeLast('.', name)

    fun findMatchingSubtitles(videoName: String, siblings: List<BrowserEntry>): List<BrowserEntry> {
        val base = stemOf(videoName).lowercase(Locale.ROOT)
        return siblings.filter { entry ->
            if (entry.isDirectory || !entry.isSubtitle) return@filter false
            val subStem = stemOf(entry.name).lowercase(Locale.ROOT)
            subStem == base || subStem.startsWith("$base.") || subStem.startsWith("$base-") || subStem.startsWith("${base}_")
        }.sortedWith(compareBy({ !it.name.lowercase(Locale.ROOT).contains("spa") && !it.name.lowercase(Locale.ROOT).contains(".es.") }, { it.name }))
    }

    fun mimeFor(name: String): String = when (extensionOf(name)) {
        "mkv" -> "video/x-matroska"
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "ass", "ssa" -> "text/x-ssa; charset=utf-8"
        "vtt" -> "text/vtt; charset=utf-8"
        "srt" -> "application/x-subrip; charset=utf-8"
        else -> "application/octet-stream"
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatTime(seconds: Double): String {
        if (!seconds.isFinite() || seconds < 0.0) return "00:00"
        val total = seconds.toLong()
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}
