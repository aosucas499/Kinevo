package tv.kinevo.player.metadata

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.abs

data class MediaMetadata(
    val cacheKey: String,
    val title: String,
    val year: Int? = null,
    val kind: String = "movie", // "movie" | "tv"
    val genre: String = "",
    val rating: Double? = null,
    val overview: String = "",
    val posterUrl: String = "",
    val posterPath: String = "",
    val source: String = "",
    val fetchedAt: Long = 0L,
    val notFound: Boolean = false
)

/**
 * Buscador y caché local de portadas e información en español:
 * - Automático sin clave: iTunes Search (ES) para películas + TVmaze para series.
 * - Opcional: TMDB v3 (/search/multi?language=es-ES) si el usuario guarda su propia clave en Ajustes.
 * - Redimensiona los pósters a ~320 px para cuidar los 2 GB de RAM del TCL C725.
 */
class MediaMetadataRepository(context: Context) {

    private val appContext = context.applicationContext
    private val indexFile = File(appContext.filesDir, "kinevo_meta_cache.json")
    private val posterDir = File(appContext.cacheDir, "kinevo_posters").apply { mkdirs() }
    private val indexLock = Any()
    private val networkSlots = Semaphore(2)
    private val htmlRegex = Regex("<[^>]+>")

    private val memoryIndex = mutableMapOf<String, MediaMetadata>()
    private val bitmapCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    init {
        loadIndexFromDisk()
    }

    private fun loadIndexFromDisk() {
        synchronized(indexLock) {
            if (!indexFile.exists()) return
            runCatching {
                val root = JSONObject(indexFile.readText())
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = root.optJSONObject(k) ?: continue
                    memoryIndex[k] = MediaMetadata(
                        cacheKey = k,
                        title = obj.optString("title", ""),
                        year = obj.optInt("year", 0).takeIf { it > 0 },
                        kind = obj.optString("kind", "movie"),
                        genre = obj.optString("genre", ""),
                        rating = obj.optDouble("rating", -1.0).takeIf { it >= 0.0 },
                        overview = obj.optString("overview", ""),
                        posterUrl = obj.optString("posterUrl", ""),
                        posterPath = obj.optString("posterPath", ""),
                        source = obj.optString("source", ""),
                        fetchedAt = obj.optLong("fetchedAt", 0L),
                        notFound = obj.optBoolean("notFound", false)
                    )
                }
            }
        }
    }

    private fun persistIndexLocked() {
        runCatching {
            val root = JSONObject()
            memoryIndex.forEach { (k, m) ->
                val obj = JSONObject()
                    .put("title", m.title)
                    .put("year", m.year ?: 0)
                    .put("kind", m.kind)
                    .put("genre", m.genre)
                    .put("rating", m.rating ?: -1.0)
                    .put("overview", m.overview)
                    .put("posterUrl", m.posterUrl)
                    .put("posterPath", m.posterPath)
                    .put("source", m.source)
                    .put("fetchedAt", m.fetchedAt)
                    .put("notFound", m.notFound)
                root.put(k, obj)
            }
            indexFile.writeText(root.toString())
        }
    }

    fun getCached(fileName: String): MediaMetadata? {
        val parsed = MediaTitleParser.parse(fileName)
        val key = MediaTitleParser.cacheKeyFor(parsed)
        return synchronized(indexLock) { memoryIndex[key] }?.takeUnless { it.notFound }
    }

    fun loadPosterBitmap(posterPath: String): Bitmap? {
        if (posterPath.isBlank()) return null
        bitmapCache.get(posterPath)?.let { return it }
        val file = File(posterPath)
        if (!file.exists()) return null
        val decoded = decodeSampledBitmap(file, reqWidth = 320, reqHeight = 480) ?: return null
        bitmapCache.put(posterPath, decoded)
        return decoded
    }

    fun cacheSizeSummary(): String {
        val count = synchronized(indexLock) { memoryIndex.values.count { !it.notFound } }
        val bytes = posterDir.listFiles()?.sumOf { it.length() } ?: 0L
        val mb = bytes / (1024.0 * 1024.0)
        return "$count fichas · ${"%.1f".format(mb)} MB en portadas"
    }

    fun clearCache() {
        synchronized(indexLock) {
            memoryIndex.clear()
            runCatching { indexFile.delete() }
        }
        bitmapCache.evictAll()
        posterDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun fetchMetadataForFile(fileName: String, tmdbKey: String): MediaMetadata? =
        withContext(Dispatchers.IO) {
            val parsed = MediaTitleParser.parse(fileName)
            if (parsed.title.length < 2) return@withContext null
            val key = MediaTitleParser.cacheKeyFor(parsed)
            val now = System.currentTimeMillis()

            val cached = synchronized(indexLock) { memoryIndex[key] }
            if (cached != null) {
                val ttl = if (cached.notFound) NEGATIVE_TTL_MS else POSITIVE_TTL_MS
                val hasPoster = cached.posterPath.isNotBlank() && File(cached.posterPath).exists()
                val upgradedToTmdb = tmdbKey.isNotBlank() && cached.source != "TMDB"
                if (now - cached.fetchedAt < ttl && !upgradedToTmdb) {
                    if (cached.notFound) return@withContext null
                    if (hasPoster || cached.posterUrl.isBlank()) return@withContext cached
                }
            }

            networkSlots.withPermit {
                var result: MediaMetadata? = null

                if (tmdbKey.isNotBlank()) {
                    result = runCatching { searchTmdb(key, parsed, tmdbKey.trim()) }.getOrNull()
                }
                if (result == null) {
                    result = if (parsed.isSeries) {
                        runCatching { searchTvmaze(key, parsed) }.getOrNull()
                            ?: runCatching { searchItunes(key, parsed) }.getOrNull()
                    } else {
                        runCatching { searchItunes(key, parsed) }.getOrNull()
                            ?: runCatching { searchTvmaze(key, parsed) }.getOrNull()
                    }
                }

                if (result != null) {
                    val savedPath = if (result.posterUrl.isNotBlank()) {
                        downloadPosterToDisk(key, result.posterUrl)
                    } else {
                        ""
                    }
                    val finalMeta = result.copy(posterPath = savedPath, fetchedAt = now)
                    synchronized(indexLock) {
                        memoryIndex[key] = finalMeta
                        persistIndexLocked()
                    }
                    finalMeta
                } else {
                    val miss = MediaMetadata(
                        cacheKey = key,
                        title = parsed.title,
                        year = parsed.year,
                        kind = if (parsed.isSeries) "tv" else "movie",
                        fetchedAt = now,
                        notFound = true
                    )
                    synchronized(indexLock) {
                        memoryIndex[key] = miss
                        persistIndexLocked()
                    }
                    null
                }
            }
        }

    private fun searchItunes(key: String, parsed: ParsedMediaQuery): MediaMetadata? {
        val term = URLEncoder.encode(parsed.title, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$term&entity=movie&country=ES&lang=es_es&limit=6"
        val body = httpGet(url) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        var bestObj: JSONObject? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val name = obj.optString("trackName", "")
            if (name.isBlank()) continue
            val year = obj.optString("releaseDate", "").take(4).toIntOrNull()
            var score = 0
            if (name.equals(parsed.title, ignoreCase = true)) score += 40
            else if (name.contains(parsed.title, ignoreCase = true)) score += 20
            if (parsed.year != null && year != null) {
                val diff = abs(year - parsed.year)
                score += when (diff) {
                    0 -> 50
                    1 -> 20
                    else -> -diff
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestObj = obj
            }
        }
        val pick = bestObj ?: return null
        val rawArt = pick.optString("artworkUrl100", "")
        val artUrl = if (rawArt.isNotBlank()) rawArt.replace("100x100bb", "600x600bb") else ""
        val overview = pick.optString("longDescription", "")
            .ifBlank { pick.optString("shortDescription", "") }
            .trim()
        val year = pick.optString("releaseDate", "").take(4).toIntOrNull() ?: parsed.year

        return MediaMetadata(
            cacheKey = key,
            title = pick.optString("trackName", parsed.title),
            year = year,
            kind = "movie",
            genre = pick.optString("primaryGenreName", ""),
            overview = overview,
            posterUrl = artUrl,
            source = "iTunes"
        )
    }

    private fun searchTvmaze(key: String, parsed: ParsedMediaQuery): MediaMetadata? {
        val q = URLEncoder.encode(parsed.title, "UTF-8")
        val url = "https://api.tvmaze.com/singlesearch/shows?q=$q"
        val body = httpGet(url) ?: return null
        val obj = JSONObject(body)
        val name = obj.optString("name", "")
        if (name.isBlank()) return null

        val genresArr = obj.optJSONArray("genres")
        val genreList = buildList {
            if (genresArr != null) {
                for (i in 0 until minOf(genresArr.length(), 2)) {
                    val g = genresArr.optString(i, "")
                    if (g.isNotBlank()) add(g)
                }
            }
        }
        val imageObj = obj.optJSONObject("image")
        val posterUrl = imageObj?.optString("medium", "").orEmpty()
            .ifBlank { imageObj?.optString("original", "").orEmpty() }
        val ratingObj = obj.optJSONObject("rating")
        val rating = ratingObj?.optDouble("average", -1.0)?.takeIf { it > 0.0 }
        val rawSummary = obj.optString("summary", "")
        val cleanSummary = rawSummary.replace(htmlRegex, " ").replace(Regex("\\s+"), " ").trim()
        val year = obj.optString("premiered", "").take(4).toIntOrNull() ?: parsed.year

        return MediaMetadata(
            cacheKey = key,
            title = name,
            year = year,
            kind = "tv",
            genre = genreList.joinToString(", "),
            rating = rating,
            overview = cleanSummary,
            posterUrl = posterUrl,
            source = "TVmaze"
        )
    }

    private fun searchTmdb(key: String, parsed: ParsedMediaQuery, tmdbKey: String): MediaMetadata? {
        val q = URLEncoder.encode(parsed.title, "UTF-8")
        val isBearer = tmdbKey.startsWith("eyJ") || tmdbKey.length > 40
        val endpoint = if (isBearer) {
            "https://api.themoviedb.org/3/search/multi?query=$q&language=es-ES&include_adult=false"
        } else {
            val encodedKey = URLEncoder.encode(tmdbKey, "UTF-8")
            "https://api.themoviedb.org/3/search/multi?api_key=$encodedKey&query=$q&language=es-ES&include_adult=false"
        }
        val headers = if (isBearer) mapOf("Authorization" to "Bearer $tmdbKey") else emptyMap()
        val body = httpGet(endpoint, headers) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        var bestObj: JSONObject? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val mediaType = obj.optString("media_type", "")
            if (mediaType != "movie" && mediaType != "tv") continue
            val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }
            val date = obj.optString("release_date", "").ifBlank { obj.optString("first_air_date", "") }
            val year = date.take(4).toIntOrNull()
            var score = 0
            if (parsed.isSeries && mediaType == "tv") score += 25
            if (!parsed.isSeries && mediaType == "movie") score += 25
            if (title.equals(parsed.title, ignoreCase = true)) score += 35
            if (parsed.year != null && year != null && abs(year - parsed.year) == 0) score += 45
            if (obj.optString("poster_path", "").isNotBlank()) score += 10
            if (score > bestScore) {
                bestScore = score
                bestObj = obj
            }
        }
        val pick = bestObj ?: return null
        val mediaType = pick.optString("media_type", if (parsed.isSeries) "tv" else "movie")
        val title = pick.optString("title", "").ifBlank { pick.optString("name", parsed.title) }
        val date = pick.optString("release_date", "").ifBlank { pick.optString("first_air_date", "") }
        val posterPathRel = pick.optString("poster_path", "")
        val posterUrl = if (posterPathRel.isNotBlank() && posterPathRel != "null") {
            "https://image.tmdb.org/t/p/w342$posterPathRel"
        } else {
            ""
        }
        val rating = pick.optDouble("vote_average", -1.0).takeIf { it > 0.0 }

        return MediaMetadata(
            cacheKey = key,
            title = title,
            year = date.take(4).toIntOrNull() ?: parsed.year,
            kind = mediaType,
            genre = if (mediaType == "tv") "Serie" else "Película",
            rating = rating,
            overview = pick.optString("overview", "").trim(),
            posterUrl = posterUrl,
            source = "TMDB"
        )
    }

    private fun downloadPosterToDisk(key: String, urlStr: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
        val target = File(posterDir, "$digest.jpg")
        if (target.exists() && target.length() > 1024L) {
            return target.absolutePath
        }
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            conn.useDisconnect {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        target.outputStream().use { out -> input.copyTo(out) }
                    }
                    if (target.length() > 512L) target.absolutePath else ""
                } else {
                    ""
                }
            }
        }.getOrDefault("")
    }

    private fun httpGet(urlStr: String, extraHeaders: Map<String, String> = emptyMap()): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            conn.useDisconnect {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private inline fun <T> HttpURLConnection.useDisconnect(block: () -> T): T =
        try {
            block()
        } finally {
            disconnect()
        }

    private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var inSampleSize = 1
            if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
                val halfH = bounds.outHeight / 2
                val halfW = bounds.outWidth / 2
                while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    companion object {
        private const val USER_AGENT = "KinevoTV/1.4"
        private const val POSITIVE_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val NEGATIVE_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
