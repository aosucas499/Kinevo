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
    val isSubtitle: Boolean = false,
    val isMetadataSidecar: Boolean = false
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
    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    val NFO_EXTENSIONS = setOf("nfo")

    private val GENERIC_POSTER_STEMS = setOf("poster", "folder", "cover", "movie-poster", "movie")

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun isVideo(name: String): Boolean = extensionOf(name) in VIDEO_EXTENSIONS

    fun isSubtitle(name: String): Boolean = extensionOf(name) in SUBTITLE_EXTENSIONS

    fun isImage(name: String): Boolean = extensionOf(name) in IMAGE_EXTENSIONS

    fun isNfo(name: String): Boolean = extensionOf(name) in NFO_EXTENSIONS

    fun isMetadataSidecar(name: String): Boolean {
        val ext = extensionOf(name)
        return ext in NFO_EXTENSIONS || ext in IMAGE_EXTENSIONS
    }

    fun stemOf(name: String): String = name.substringBeforeLast('.', name)

    fun findMatchingSubtitles(videoName: String, siblings: List<BrowserEntry>): List<BrowserEntry> {
        val base = stemOf(videoName).lowercase(Locale.ROOT)
        return siblings.filter { entry ->
            if (entry.isDirectory || !entry.isSubtitle) return@filter false
            val subStem = stemOf(entry.name).lowercase(Locale.ROOT)
            subStem == base || subStem.startsWith("$base.") || subStem.startsWith("$base-") || subStem.startsWith("${base}_")
        }.sortedWith(compareBy({ !it.name.lowercase(Locale.ROOT).contains("spa") && !it.name.lowercase(Locale.ROOT).contains(".es.") }, { it.name }))
    }

    fun findMatchingNfo(videoName: String, siblings: List<BrowserEntry>, totalVideosInFolder: Int): BrowserEntry? {
        val base = stemOf(videoName).lowercase(Locale.ROOT)
        val nfos = siblings.filter { !it.isDirectory && isNfo(it.name) }
        if (nfos.isEmpty()) return null
        nfos.firstOrNull { stemOf(it.name).lowercase(Locale.ROOT) == base }?.let { return it }
        if (totalVideosInFolder == 1) {
            nfos.firstOrNull { it.name.equals("movie.nfo", ignoreCase = true) }?.let { return it }
        }
        nfos.firstOrNull { it.name.equals("tvshow.nfo", ignoreCase = true) }?.let { return it }
        return null
    }

    fun findMatchingPoster(videoName: String, siblings: List<BrowserEntry>, totalVideosInFolder: Int): BrowserEntry? {
        val base = stemOf(videoName).lowercase(Locale.ROOT)
        val images = siblings.filter { !it.isDirectory && isImage(it.name) }
        if (images.isEmpty()) return null
        val exactCandidates = listOf("$base-poster", base, "$base-cover", "$base-thumb")
        for (cand in exactCandidates) {
            images.firstOrNull { stemOf(it.name).lowercase(Locale.ROOT) == cand }?.let { return it }
        }
        if (totalVideosInFolder == 1) {
            for (generic in GENERIC_POSTER_STEMS) {
                images.firstOrNull { stemOf(it.name).lowercase(Locale.ROOT) == generic }?.let { return it }
            }
        }
        return null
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
