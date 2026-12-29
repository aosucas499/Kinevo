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
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10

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

data class MetadataSearchResult(
    val items: List<MediaMetadata>,
    val error: String? = null
)

/**
 * Repositorio permanente de portadas e información en español mediante themoviedb.org (TMDB):
 * - Guarda fichas, mosaicos de carpeta y pósters en filesDir (no en cacheDir) para que
 *   Android TV no los borre automáticamente.
 * - Soporta tanto API Key v3 (32 caracteres) como token de lectura v4 (Bearer JWT).
 * - Busca primero en español (es-ES) con filtro de año y respaldo sin año / en-US.
 * - Mapea géneros en español y puntúa por título normalizado, título original, año y popularidad.
 * - Permite correcciones manuales fijas que nunca se sobrescriben.
 */
class MediaMetadataRepository(context: Context) {

    private val appContext = context.applicationContext
    private val indexFile = File(appContext.filesDir, "kinevo_meta_cache.json")
    private val folderCoversFile = File(appContext.filesDir, "kinevo_folder_covers.json")
    private val posterDir = File(appContext.filesDir, "kinevo_posters").apply { mkdirs() }
    private val legacyPosterDir = File(appContext.cacheDir, "kinevo_posters")
    private val indexLock = Any()
    private val networkSlots = Semaphore(2)
    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val whitespaceRegex = Regex("\\s+")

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
        return "ov_${sha256Short(norm)}"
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

    private fun normalizeKey(raw: String): String =
        raw.replace(whitespaceRegex, "").trim()

    suspend fun testTmdbKey(rawKey: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val key = normalizeKey(rawKey)
        if (key.isBlank()) {
            return@withContext false to "Introduce tu API Key v3 o token de lectura v4 de themoviedb.org."
        }
        val (url, headers) = buildTmdbAuth(
            path = if (isBearerToken(key)) "/3/authentication" else "/3/configuration",
            queryParams = emptyMap(),
            key = key
        )
        val resp = httpGetWithStatus(url, headers)
        when {
            resp.code in 200..299 -> true to "Conexión correcta con themoviedb.org."
            resp.code == 401 -> false to "Clave o token inválido (HTTP 401). Revísalo en themoviedb.org/settings/api."
            resp.code == 429 -> false to "Demasiadas peticiones (HTTP 429). Espera unos segundos y reintenta."
            resp.code == 0 -> false to "Sin conexión con themoviedb.org. Comprueba la red del televisor."
            else -> false to "TMDB respondió HTTP ${resp.code}."
        }
    }

    suspend fun fetchMetadataForFile(fileName: String, rawTmdbKey: String): MediaMetadata? =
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

            val tmdbKey = normalizeKey(rawTmdbKey)
            if (tmdbKey.isBlank()) return@withContext null

            val parsed = MediaTitleParser.parse(fileName)
            if (parsed.title.length < 2) return@withContext null
            val key = MediaTitleParser.cacheKeyFor(parsed)
            val now = System.currentTimeMillis()

            val cached = synchronized(indexLock) { memoryIndex[key] }
            if (cached != null) {
                val hasPoster = cached.posterPath.isNotBlank() && File(cached.posterPath).exists()
                val needsTmdbUpgrade = cached.source != "TMDB"
                if (!cached.notFound) {
                    if (!needsTmdbUpgrade) {
                        if (hasPoster || cached.posterUrl.isBlank()) return@withContext cached
                        val restored = downloadPosterToDisk(key, cached.posterUrl)
                        val updated = cached.copy(posterPath = restored)
                        synchronized(indexLock) {
                            memoryIndex[key] = updated
                            persistIndexLocked()
                        }
                        return@withContext updated
                    }
                } else if (now - cached.fetchedAt < NEGATIVE_TTL_MS && !needsTmdbUpgrade) {
                    return@withContext null
                }
            }

            networkSlots.withPermit {
                val searchRes = searchTmdbAuto(key, parsed, tmdbKey)
                if (searchRes.error != null) {
                    // No guardar fallo negativo ante errores de red o clave inválida
                    return@withContext null
                }
                val best = searchRes.items.firstOrNull()
                if (best != null) {
                    val savedPath = if (best.posterUrl.isNotBlank()) {
                        downloadPosterToDisk(key, best.posterUrl, forceOverwrite = cached?.source != "TMDB")
                    } else {
                        ""
                    }
                    val finalMeta = best.copy(posterPath = savedPath, fetchedAt = now, manualOverride = false)
                    if (savedPath.isNotBlank()) bitmapCache.remove(savedPath)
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
                        source = "TMDB",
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

    suspend fun searchCandidates(rawQuery: String, rawTmdbKey: String): MetadataSearchResult =
        withContext(Dispatchers.IO) {
            val tmdbKey = normalizeKey(rawTmdbKey)
            if (tmdbKey.isBlank()) {
                return@withContext MetadataSearchResult(
                    items = emptyList(),
                    error = "Añade tu clave gratuita de themoviedb.org en Ajustes."
                )
            }
            val cleaned = rawQuery.trim()
            if (cleaned.length < 2) {
                return@withContext MetadataSearchResult(emptyList(), null)
            }
            val parsed = MediaTitleParser.parse(cleaned)
            val query = ParsedMediaQuery(
                title = parsed.title.ifBlank { cleaned },
                year = parsed.year,
                isSeries = parsed.isSeries
            )
            val tempKey = "search_${sha256Short(cleaned.lowercase(Locale.ROOT))}"

            val dedup = LinkedHashMap<String, Pair<Int, MediaMetadata>>()
            var fatalError: String? = null

            fun merge(res: TmdbQueryResult) {
                if (res.error != null) {
                    fatalError = res.error
                    return
                }
                res.hits.forEach { (idKey, pair) ->
                    val prev = dedup[idKey]
                    if (prev == null || pair.first > prev.first ||
                        (pair.second.overview.isNotBlank() && prev.second.overview.isBlank())
                    ) {
                        dedup[idKey] = pair
                    }
                }
            }

            // 1. Búsqueda principal multi en español
            merge(queryTmdbEndpoint(tempKey, query, tmdbKey, "/3/search/multi", "es-ES", forcedType = null, useYear = false))

            // 2. Si el usuario incluyó año, añadir búsqueda específica filtrada por año
            if (query.year != null && fatalError == null) {
                merge(queryTmdbEndpoint(tempKey, query, tmdbKey, "/3/search/movie", "es-ES", forcedType = "movie", useYear = true))
                merge(queryTmdbEndpoint(tempKey, query, tmdbKey, "/3/search/tv", "es-ES", forcedType = "tv", useYear = true))
            }

            // 3. Si hay pocos resultados, completar con en-US (útil para títulos en inglés)
            if (dedup.size < 4 && fatalError == null) {
                merge(queryTmdbEndpoint(tempKey, query, tmdbKey, "/3/search/multi", "en-US", forcedType = null, useYear = false))
            }

            if (dedup.isEmpty() && fatalError != null) {
                return@withContext MetadataSearchResult(emptyList(), fatalError)
            }

            val items = dedup.values
                .sortedByDescending { it.first }
                .map { it.second }
                .take(12)
            MetadataSearchResult(items, null)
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
                source = "TMDB",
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

    private data class TmdbQueryResult(
        val hits: Map<String, Pair<Int, MediaMetadata>>,
        val error: String? = null
    )

    private fun searchTmdbAuto(key: String, parsed: ParsedMediaQuery, tmdbKey: String): MetadataSearchResult {
        val primaryPath = if (parsed.isSeries) "/3/search/tv" else "/3/search/movie"
        val primaryType = if (parsed.isSeries) "tv" else "movie"

        val attempts = buildList<Triple<String, String, Pair<Boolean, String?>>> {
            if (parsed.year != null) add(Triple(primaryPath, "es-ES", true to primaryType))
            add(Triple(primaryPath, "es-ES", false to primaryType))
            add(Triple("/3/search/multi", "es-ES", false to null))
            add(Triple(primaryPath, "en-US", false to primaryType))
        }

        val collected = LinkedHashMap<String, Pair<Int, MediaMetadata>>()
        var lastError: String? = null

        for ((path, lang, yearAndType) in attempts) {
            val (useYear, forcedType) = yearAndType
            val res = queryTmdbEndpoint(key, parsed, tmdbKey, path, lang, forcedType, useYear)
            if (res.error != null) {
                lastError = res.error
                if (res.error.contains("401")) break
                continue
            }
            res.hits.forEach { (idKey, pair) ->
                val prev = collected[idKey]
                if (prev == null || pair.first > prev.first) {
                    collected[idKey] = pair
                }
            }
            if (collected.values.any { it.first >= 70 }) break
            if (collected.isNotEmpty() && path != primaryPath) break
        }

        if (collected.isEmpty() && lastError != null) {
            return MetadataSearchResult(emptyList(), lastError)
        }
        return MetadataSearchResult(
            items = collected.values.sortedByDescending { it.first }.map { it.second }.take(6),
            error = null
        )
    }

    private fun queryTmdbEndpoint(
        key: String,
        parsed: ParsedMediaQuery,
        tmdbKey: String,
        path: String,
        language: String,
        forcedType: String?,
        useYear: Boolean
    ): TmdbQueryResult {
        val params = linkedMapOf(
            "query" to parsed.title,
            "language" to language,
            "include_adult" to "false"
        )
        if (useYear && parsed.year != null) {
            if (path == "/3/search/tv") {
                params["first_air_date_year"] = parsed.year.toString()
            } else if (path == "/3/search/movie") {
                params["year"] = parsed.year.toString()
            }
        }
        val (url, headers) = buildTmdbAuth(path, params, tmdbKey)
        val resp = httpGetWithStatus(url, headers)
        if (resp.code !in 200..299 || resp.body == null) {
            val msg = when (resp.code) {
                401 -> "Clave o token TMDB inválido (HTTP 401)."
                429 -> "Límite temporal de TMDB (HTTP 429). Intenta en unos segundos."
                0 -> "Sin conexión con themoviedb.org."
                else -> "Error de themoviedb.org (HTTP ${resp.code})."
            }
            return TmdbQueryResult(emptyMap(), msg)
        }

        return runCatching {
            val results = JSONObject(resp.body).optJSONArray("results") ?: return TmdbQueryResult(emptyMap())
            val normQuery = normalizeTitle(parsed.title)
            val hits = LinkedHashMap<String, Pair<Int, MediaMetadata>>()

            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val mediaType = forcedType ?: obj.optString("media_type", "")
                if (mediaType != "movie" && mediaType != "tv") continue
                val tmdbId = obj.optInt("id", 0)
                if (tmdbId <= 0) continue

                val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }.trim()
                val origTitle = obj.optString("original_title", "").ifBlank { obj.optString("original_name", "") }.trim()
                if (title.isBlank()) continue

                val date = obj.optString("release_date", "").ifBlank { obj.optString("first_air_date", "") }
                val year = date.take(4).toIntOrNull()
                val normTitle = normalizeTitle(title)
                val normOrig = normalizeTitle(origTitle)

                var score = 0
                if (parsed.isSeries && mediaType == "tv") score += 25
                if (!parsed.isSeries && mediaType == "movie") score += 25

                when {
                    normTitle == normQuery || (normOrig.isNotBlank() && normOrig == normQuery) -> score += 55
                    normTitle.startsWith(normQuery) || (normOrig.isNotBlank() && normOrig.startsWith(normQuery)) -> score += 30
                    normTitle.contains(normQuery) || (normOrig.isNotBlank() && normOrig.contains(normQuery)) -> score += 18
                }

                if (parsed.year != null && year != null) {
                    val diff = abs(year - parsed.year)
                    score += when {
                        diff == 0 -> 55
                        diff == 1 -> 25
                        diff <= 3 -> 0
                        else -> -minOf(diff * 2, 24)
                    }
                }

                val posterPathRel = obj.optString("poster_path", "")
                val hasPoster = posterPathRel.isNotBlank() && posterPathRel != "null"
                if (hasPoster) score += 15
                val posterUrl = if (hasPoster) "https://image.tmdb.org/t/p/w342$posterPathRel" else ""

                val voteCount = obj.optInt("vote_count", 0)
                if (voteCount > 0) {
                    score += minOf(18, (log10(voteCount + 1.0) * 6.0).toInt())
                }
                val popularity = obj.optDouble("popularity", 0.0)
                if (popularity > 1.0) {
                    score += minOf(10, (popularity / 20.0).toInt())
                }
                if (language == "es-ES") score += 5

                val genreText = mapGenresEs(obj.optJSONArray("genre_ids"), mediaType)
                val rating = obj.optDouble("vote_average", -1.0).takeIf { it > 0.0 && voteCount > 0 }
                val overview = obj.optString("overview", "").trim()

                hits["$mediaType:$tmdbId"] = score to MediaMetadata(
                    cacheKey = key,
                    title = title,
                    year = year,
                    kind = mediaType,
                    genre = genreText,
                    rating = rating,
                    overview = overview,
                    posterUrl = posterUrl,
                    source = "TMDB"
                )
            }
            TmdbQueryResult(hits, null)
        }.getOrElse {
            TmdbQueryResult(emptyMap(), "Respuesta inesperada de themoviedb.org.")
        }
    }

    private fun isBearerToken(key: String): Boolean =
        key.startsWith("eyJ") || key.length > 40

    private fun buildTmdbAuth(
        path: String,
        queryParams: Map<String, String>,
        key: String
    ): Pair<String, Map<String, String>> {
        val params = LinkedHashMap<String, String>(queryParams)
        val headers = if (isBearerToken(key)) {
            mapOf("Authorization" to "Bearer $key")
        } else {
            params["api_key"] = key
            emptyMap()
        }
        val queryStr = if (params.isEmpty()) {
            ""
        } else {
            "?" + params.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
        }
        return "https://api.themoviedb.org$path$queryStr" to headers
    }

    private fun normalizeTitle(raw: String): String =
        Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(combiningMarksRegex, "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .replace(whitespaceRegex, " ")
            .trim()

    private fun mapGenresEs(arr: JSONArray?, mediaType: String): String {
        if (arr != null && arr.length() > 0) {
            val mapped = buildList {
                for (i in 0 until arr.length()) {
                    val name = TMDB_GENRES_ES[arr.optInt(i, -1)]
                    if (name != null && name !in this) add(name)
                    if (size >= 2) break
                }
            }
            if (mapped.isNotEmpty()) return mapped.joinToString(", ")
        }
        return if (mediaType == "tv") "Serie" else "Película"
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

    private data class HttpResponse(val code: Int, val body: String?)

    private fun httpGetWithStatus(urlStr: String, extraHeaders: Map<String, String> = emptyMap()): HttpResponse {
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
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    null
                }
                HttpResponse(code, body)
            }
        }.getOrDefault(HttpResponse(0, null))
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
        private const val USER_AGENT = "KinevoTV/1.5.1"
        private const val NEGATIVE_TTL_MS = 24L * 60L * 60L * 1000L

        private val TMDB_GENRES_ES = mapOf(
            28 to "Acción",
            12 to "Aventuras",
            16 to "Animación",
            35 to "Comedia",
            80 to "Crimen",
            99 to "Documental",
            18 to "Drama",
            10751 to "Familia",
            14 to "Fantasía",
            36 to "Historia",
            27 to "Terror",
            10402 to "Música",
            9648 to "Misterio",
            10749 to "Romance",
            878 to "Ciencia ficción",
            10770 to "TV Movie",
            53 to "Suspense",
            10752 to "Bélica",
            37 to "Western",
            10759 to "Acción y aventura",
            10762 to "Infantil",
            10763 to "Noticias",
            10764 to "Reality",
            10765 to "Sci-Fi y fantasía",
            10766 to "Telenovela",
            10767 to "Entrevistas",
            10768 to "Guerra y política"
        )
    }
}
