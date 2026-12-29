package tv.kinevo.player.metadata

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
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
    val notFound: Boolean = false,
    val manualOverride: Boolean = false
)

/**
 * Repositorio permanente de portadas e información en español:
 * - Guarda fichas, mosaicos de carpeta y pósters en filesDir (no en cacheDir) para que
 *   Android TV no los borre automáticamente.
 * - Migra automáticamente lo que hubiera en cacheDir/kinevo_posters.
 * - Permite búsqueda manual de candidatos (TMDB opcional + iTunes ES + TVmaze) y
 *   correcciones manuales fijas que nunca se sobrescriben.
 */
class MediaMetadataRepository(context: Context) {

    private val appContext = context.applicationContext
    private val indexFile = File(appContext.filesDir, "kinevo_meta_cache.json")
    private val folderCoversFile = File(appContext.filesDir, "kinevo_folder_covers.json")
    private val posterDir = File(appContext.filesDir, "kinevo_posters").apply { mkdirs() }
    private val legacyPosterDir = File(appContext.cacheDir, "kinevo_posters")
    private val indexLock = Any()
    private val networkSlots = Semaphore(2)
    private val htmlRegex = Regex("<[^>]+>")

    private val memoryIndex = mutableMapOf<String, MediaMetadata>()
    private val folderCovers = mutableMapOf<String, List<String>>()
    private val bitmapCache = object : LruCache<String, Bitmap>(10 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val previewCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    init {
        migrateLegacyPosters()
        loadIndexFromDisk()
        loadFolderCoversFromDisk()
    }

    private fun migrateLegacyPosters() {
        runCatching {
            if (!legacyPosterDir.exists() || !legacyPosterDir.isDirectory) return
            legacyPosterDir.listFiles()?.forEach { oldFile ->
                if (oldFile.isFile && oldFile.length() > 512L) {
                    val dest = File(posterDir, oldFile.name)
                    if (!dest.exists()) {
                        oldFile.copyTo(dest, overwrite = false)
                    }
                    runCatching { oldFile.delete() }
                }
            }
        }
    }

    private fun rewritePosterPathIfLegacy(rawPath: String): String {
        if (rawPath.isBlank()) return ""
        val current = File(rawPath)
        if (current.exists()) return rawPath
        val migrated = File(posterDir, current.name)
        return if (migrated.exists()) migrated.absolutePath else ""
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
                    val rawPosterPath = obj.optString("posterPath", "")
                    memoryIndex[k] = MediaMetadata(
                        cacheKey = k,
                        title = obj.optString("title", ""),
                        year = obj.optInt("year", 0).takeIf { it > 0 },
                        kind = obj.optString("kind", "movie"),
                        genre = obj.optString("genre", ""),
                        rating = obj.optDouble("rating", -1.0).takeIf { it >= 0.0 },
                        overview = obj.optString("overview", ""),
                        posterUrl = obj.optString("posterUrl", ""),
                        posterPath = rewritePosterPathIfLegacy(rawPosterPath),
                        source = obj.optString("source", ""),
                        fetchedAt = obj.optLong("fetchedAt", 0L),
                        notFound = obj.optBoolean("notFound", false),
                        manualOverride = obj.optBoolean("manualOverride", false)
                    )
                }
            }
        }
    }

    private fun loadFolderCoversFromDisk() {
        synchronized(indexLock) {
            if (!folderCoversFile.exists()) return
            runCatching {
                val root = JSONObject(folderCoversFile.readText())
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = root.optJSONArray(k) ?: continue
                    val paths = buildList {
                        for (i in 0 until arr.length()) {
                            val p = rewritePosterPathIfLegacy(arr.optString(i, ""))
                            if (p.isNotBlank() && File(p).exists() && p !in this) add(p)
                            if (size >= 4) break
                        }
                    }
                    if (paths.isNotEmpty()) folderCovers[k] = paths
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
                    .put("manualOverride", m.manualOverride)
                root.put(k, obj)
            }
            indexFile.writeText(root.toString())
        }
    }

    private fun persistFolderCoversLocked() {
        runCatching {
            val root = JSONObject()
            folderCovers.forEach { (k, list) ->
                val arr = JSONArray()
                list.take(4).forEach { arr.put(it) }
                root.put(k, arr)
            }
            folderCoversFile.writeText(root.toString())
        }
    }

    private fun overrideKeyForFile(fileName: String): String {
        val norm = fileName.trim().lowercase(Locale.ROOT)
        val hash = sha256Short(norm)
        return "ov_$hash"
    }

    fun getCached(fileName: String): MediaMetadata? {
        val ovKey = overrideKeyForFile(fileName)
        val parsed = MediaTitleParser.parse(fileName)
        val autoKey = MediaTitleParser.cacheKeyFor(parsed)
        return synchronized(indexLock) {
            memoryIndex[ovKey] ?: memoryIndex[autoKey]
        }?.takeUnless { it.notFound }
    }

    fun recordFolderCovers(sourceId: String, folderPath: String, posterPaths: List<String>) {
        if (sourceId.isBlank()) return
        val cleanKey = folderKey(sourceId, folderPath)
        val valid = posterPaths
            .filter { it.isNotBlank() && File(it).exists() }
            .distinct()
            .take(4)
        if (valid.isEmpty()) return
        synchronized(indexLock) {
            if (folderCovers[cleanKey] != valid) {
                folderCovers[cleanKey] = valid
                persistFolderCoversLocked()
            }
        }
    }

    fun getFolderCovers(sourceId: String, folderPath: String): List<String> {
        if (sourceId.isBlank()) return emptyList()
        val key = folderKey(sourceId, folderPath)
        return synchronized(indexLock) {
            folderCovers[key].orEmpty().filter { File(it).exists() }.take(4)
        }
    }

    private fun folderKey(sourceId: String, folderPath: String): String {
        val normalized = folderPath.trim().replace('\\', '/').trimEnd('/')
        return "$sourceId:${normalized.ifBlank { "/" }}"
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

    suspend fun loadRemotePreviewBitmap(urlStr: String): Bitmap? = withContext(Dispatchers.IO) {
        if (urlStr.isBlank()) return@withContext null
        previewCache.get(urlStr)?.let { return@withContext it }
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            conn.useDisconnect {
                if (conn.responseCode in 200..299) {
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, 160, 240)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also {
                        previewCache.put(urlStr, it)
                    }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    fun cacheSizeSummary(): String {
        val count = synchronized(indexLock) { memoryIndex.values.count { !it.notFound } }
        val manualCount = synchronized(indexLock) { memoryIndex.values.count { it.manualOverride && !it.notFound } }
        val bytes = posterDir.listFiles()?.sumOf { it.length() } ?: 0L
        val mb = bytes / (1024.0 * 1024.0)
        val extra = if (manualCount > 0) " ($manualCount fijas)" else ""
        return "$count fichas guardadas$extra · ${"%.1f".format(mb)} MB permanentes"
    }

    fun clearCache() {
        synchronized(indexLock) {
            memoryIndex.clear()
            folderCovers.clear()
            runCatching { indexFile.delete() }
            runCatching { folderCoversFile.delete() }
        }
        bitmapCache.evictAll()
        previewCache.evictAll()
        posterDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun fetchMetadataForFile(fileName: String, tmdbKey: String): MediaMetadata? =
        withContext(Dispatchers.IO) {
            val ovKey = overrideKeyForFile(fileName)
            val manual = synchronized(indexLock) { memoryIndex[ovKey] }
            if (manual != null && manual.manualOverride && !manual.notFound) {
                val exists = manual.posterPath.isNotBlank() && File(manual.posterPath).exists()
                if (!exists && manual.posterUrl.isNotBlank()) {
                    val redownloaded = downloadPosterToDisk(ovKey, manual.posterUrl)
                    if (redownloaded.isNotBlank()) {
                        val updated = manual.copy(posterPath = redownloaded)
                        synchronized(indexLock) {
                            memoryIndex[ovKey] = updated
                            persistIndexLocked()
                        }
                        return@withContext updated
                    }
                }
                return@withContext manual
            }

            val parsed = MediaTitleParser.parse(fileName)
            if (parsed.title.length < 2) return@withContext null
            val key = MediaTitleParser.cacheKeyFor(parsed)
            val now = System.currentTimeMillis()

            val cached = synchronized(indexLock) { memoryIndex[key] }
            if (cached != null) {
                val hasPoster = cached.posterPath.isNotBlank() && File(cached.posterPath).exists()
                val upgradedToTmdb = tmdbKey.isNotBlank() && cached.source != "TMDB"
                if (!cached.notFound) {
                    // Las fichas encontradas se guardan de forma permanente hasta que el usuario las corrija o vacíe
                    if (!upgradedToTmdb) {
                        if (hasPoster || cached.posterUrl.isBlank()) return@withContext cached
                        val restored = downloadPosterToDisk(key, cached.posterUrl)
                        val updated = cached.copy(posterPath = restored)
                        synchronized(indexLock) {
                            memoryIndex[key] = updated
                            persistIndexLocked()
                        }
                        return@withContext updated
                    }
                } else if (now - cached.fetchedAt < NEGATIVE_TTL_MS && !upgradedToTmdb) {
                    return@withContext null
                }
            }

            networkSlots.withPermit {
                var result: MediaMetadata? = null

                if (tmdbKey.isNotBlank()) {
                    result = runCatching { searchTmdbList(key, parsed, tmdbKey.trim(), 6).firstOrNull() }.getOrNull()
                }
                if (result == null) {
                    result = if (parsed.isSeries) {
                        runCatching { searchTvmazeList(key, parsed, 1).firstOrNull() }.getOrNull()
                            ?: runCatching { searchItunesList(key, parsed, 6).firstOrNull() }.getOrNull()
                    } else {
                        runCatching { searchItunesList(key, parsed, 6).firstOrNull() }.getOrNull()
                            ?: runCatching { searchTvmazeList(key, parsed, 1).firstOrNull() }.getOrNull()
                    }
                }

                if (result != null) {
                    val savedPath = if (result.posterUrl.isNotBlank()) {
                        downloadPosterToDisk(key, result.posterUrl)
                    } else {
                        ""
                    }
                    val finalMeta = result.copy(posterPath = savedPath, fetchedAt = now, manualOverride = false)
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
                        notFound = true,
                        manualOverride = false
                    )
                    synchronized(indexLock) {
                        memoryIndex[key] = miss
                        persistIndexLocked()
                    }
                    null
                }
            }
        }

    suspend fun searchCandidates(rawQuery: String, tmdbKey: String): List<MediaMetadata> =
        withContext(Dispatchers.IO) {
            val cleaned = rawQuery.trim()
            if (cleaned.length < 2) return@withContext emptyList()
            val parsed = MediaTitleParser.parse(cleaned)
            val query = ParsedMediaQuery(
                title = parsed.title.ifBlank { cleaned },
                year = parsed.year,
                isSeries = parsed.isSeries
            )
            val tempKey = "search_${sha256Short(cleaned.lowercase(Locale.ROOT))}"

            val collected = mutableListOf<MediaMetadata>()
            if (tmdbKey.isNotBlank()) {
                runCatching { collected.addAll(searchTmdbList(tempKey, query, tmdbKey.trim(), 5)) }
            }
            runCatching { collected.addAll(searchItunesList(tempKey, query, 5)) }
            runCatching { collected.addAll(searchTvmazeList(tempKey, query, 4)) }

            val seen = mutableSetOf<String>()
            collected.filter { item ->
                val sig = "${item.source}|${item.title.lowercase(Locale.ROOT)}|${item.year ?: 0}"
                seen.add(sig)
            }.take(8)
        }

    suspend fun applyManualOverride(fileName: String, candidate: MediaMetadata): MediaMetadata =
        withContext(Dispatchers.IO) {
            val ovKey = overrideKeyForFile(fileName)
            val savedPath = if (candidate.posterUrl.isNotBlank()) {
                downloadPosterToDisk(ovKey, candidate.posterUrl, forceOverwrite = true)
            } else {
                ""
            }
            val finalMeta = candidate.copy(
                cacheKey = ovKey,
                posterPath = savedPath,
                fetchedAt = System.currentTimeMillis(),
                notFound = false,
                manualOverride = true
            )
            if (savedPath.isNotBlank()) {
                bitmapCache.remove(savedPath)
            }
            synchronized(indexLock) {
                memoryIndex[ovKey] = finalMeta
                persistIndexLocked()
            }
            finalMeta
        }

    fun clearManualOverride(fileName: String) {
        val ovKey = overrideKeyForFile(fileName)
        val removed = synchronized(indexLock) {
            val old = memoryIndex.remove(ovKey)
            persistIndexLocked()
            old
        }
        removed?.posterPath?.takeIf { it.isNotBlank() }?.let { path ->
            bitmapCache.remove(path)
            runCatching { File(path).delete() }
        }
    }

    private fun searchItunesList(key: String, parsed: ParsedMediaQuery, limit: Int): List<MediaMetadata> {
        val term = URLEncoder.encode(parsed.title, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$term&entity=movie&country=ES&lang=es_es&limit=$limit"
        val body = httpGet(url) ?: return emptyList()
        val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
        if (results.length() == 0) return emptyList()

        val scored = mutableListOf<Pair<Int, MediaMetadata>>()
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
            val rawArt = obj.optString("artworkUrl100", "")
            val artUrl = if (rawArt.isNotBlank()) rawArt.replace("100x100bb", "600x600bb") else ""
            val overview = obj.optString("longDescription", "")
                .ifBlank { obj.optString("shortDescription", "") }
                .trim()

            scored.add(
                score to MediaMetadata(
                    cacheKey = key,
                    title = name,
                    year = year ?: parsed.year,
                    kind = "movie",
                    genre = obj.optString("primaryGenreName", ""),
                    overview = overview,
                    posterUrl = artUrl,
                    source = "iTunes"
                )
            )
        }
        return scored.sortedByDescending { it.first }.map { it.second }
    }

    private fun searchTvmazeList(key: String, parsed: ParsedMediaQuery, limit: Int): List<MediaMetadata> {
        val q = URLEncoder.encode(parsed.title, "UTF-8")
        val url = "https://api.tvmaze.com/search/shows?q=$q"
        val body = httpGet(url) ?: return emptyList()
        val arr = JSONArray(body)
        if (arr.length() == 0) return emptyList()

        val list = mutableListOf<MediaMetadata>()
        for (i in 0 until minOf(arr.length(), limit)) {
            val wrapper = arr.optJSONObject(i) ?: continue
            val obj = wrapper.optJSONObject("show") ?: continue
            val name = obj.optString("name", "")
            if (name.isBlank()) continue
            val genresArr = obj.optJSONArray("genres")
            val genreList = buildList {
                if (genresArr != null) {
                    for (gIdx in 0 until minOf(genresArr.length(), 2)) {
                        val g = genresArr.optString(gIdx, "")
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
            val year = obj.optString("premiered", "").take(4).toIntOrNull()

            list.add(
                MediaMetadata(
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
            )
        }
        return list
    }

    private fun searchTmdbList(key: String, parsed: ParsedMediaQuery, tmdbKey: String, limit: Int): List<MediaMetadata> {
        val q = URLEncoder.encode(parsed.title, "UTF-8")
        val isBearer = tmdbKey.startsWith("eyJ") || tmdbKey.length > 40
        val endpoint = if (isBearer) {
            "https://api.themoviedb.org/3/search/multi?query=$q&language=es-ES&include_adult=false"
        } else {
            val encodedKey = URLEncoder.encode(tmdbKey, "UTF-8")
            "https://api.themoviedb.org/3/search/multi?api_key=$encodedKey&query=$q&language=es-ES&include_adult=false"
        }
        val headers = if (isBearer) mapOf("Authorization" to "Bearer $tmdbKey") else emptyMap()
        val body = httpGet(endpoint, headers) ?: return emptyList()
        val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
        if (results.length() == 0) return emptyList()

        val scored = mutableListOf<Pair<Int, MediaMetadata>>()
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val mediaType = obj.optString("media_type", "")
            if (mediaType != "movie" && mediaType != "tv") continue
            val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }
            if (title.isBlank()) continue
            val date = obj.optString("release_date", "").ifBlank { obj.optString("first_air_date", "") }
            val year = date.take(4).toIntOrNull()
            var score = 0
            if (parsed.isSeries && mediaType == "tv") score += 25
            if (!parsed.isSeries && mediaType == "movie") score += 25
            if (title.equals(parsed.title, ignoreCase = true)) score += 35
            if (parsed.year != null && year != null && abs(year - parsed.year) == 0) score += 45
            val posterPathRel = obj.optString("poster_path", "")
            if (posterPathRel.isNotBlank() && posterPathRel != "null") score += 10
            val posterUrl = if (posterPathRel.isNotBlank() && posterPathRel != "null") {
                "https://image.tmdb.org/t/p/w342$posterPathRel"
            } else {
                ""
            }
            val rating = obj.optDouble("vote_average", -1.0).takeIf { it > 0.0 }

            scored.add(
                score to MediaMetadata(
                    cacheKey = key,
                    title = title,
                    year = year,
                    kind = mediaType,
                    genre = if (mediaType == "tv") "Serie" else "Película",
                    rating = rating,
                    overview = obj.optString("overview", "").trim(),
                    posterUrl = posterUrl,
                    source = "TMDB"
                )
            )
        }
        return scored.sortedByDescending { it.first }.map { it.second }.take(limit)
    }

    private fun downloadPosterToDisk(key: String, urlStr: String, forceOverwrite: Boolean = false): String {
        val target = File(posterDir, "${sha256Short(key)}.jpg")
        if (!forceOverwrite && target.exists() && target.length() > 1024L) {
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

    private fun sha256Short(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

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

    private fun computeInSampleSize(outWidth: Int, outHeight: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (outHeight > reqHeight || outWidth > reqWidth) {
            val halfH = outHeight / 2
            val halfW = outWidth / 2
            while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    companion object {
        private const val USER_AGENT = "KinevoTV/1.5"
        private const val NEGATIVE_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
