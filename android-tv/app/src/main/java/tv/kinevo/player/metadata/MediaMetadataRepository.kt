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
    val manualOverride: Boolean = false,
    val externalId: String = "" // ej. tt0133093 (IMDb ID para enriquecer detalles y Wikipedia ES)
)

data class MetadataSearchResult(
    val items: List<MediaMetadata>,
    val error: String? = null
)

/**
 * Repositorio permanente de portadas e información 100 % sin clave API:
 * 1) Fichas manuales fijadas por el usuario (manualOverride = true, nunca se sobrescriben).
 * 2) Archivos locales de Jellyfin / Kodi / TinyMediaManager (.nfo + poster.jpg / folder.jpg).
 * 3) Búsqueda pública gratuita sin clave:
 *    - Cinemeta (catálogo y metadatos completos con póster vertical, nota IMDb, géneros y sinopsis).
 *    - IMDb Suggestion (muy buena cobertura de títulos en español y respaldo de pósters).
 *    - Wikipedia ES (sinopsis en español filtrada estrictamente a artículos de cine/series,
 *      con respaldo en inglés desde Cinemeta si no existe artículo en español).
 *    - TVmaze como último respaldo solo para series.
 *
 * Guarda todo en filesDir (no cacheDir) para que Android TV no borre las portadas.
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
                        manualOverride = obj.optBoolean("manualOverride", false),
                        externalId = obj.optString("externalId", "")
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
                    .put("externalId", m.externalId)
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

    fun hasManualOverride(fileName: String): Boolean {
        val ovKey = overrideKeyForFile(fileName)
        return synchronized(indexLock) {
            val m = memoryIndex[ovKey]
            m != null && m.manualOverride && !m.notFound
        }
    }

    fun needsUpgrade(meta: MediaMetadata?): Boolean {
        if (meta == null) return true
        if (meta.manualOverride) return false
        return meta.source !in CURRENT_SOURCES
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
        val localCount = synchronized(indexLock) { memoryIndex.values.count { it.source == "Local" && !it.notFound } }
        val bytes = posterDir.listFiles()?.sumOf { it.length() } ?: 0L
        val mb = bytes / (1024.0 * 1024.0)
        val details = buildList {
            if (localCount > 0) add("$localCount locales")
            if (manualCount > 0) add("$manualCount fijas")
        }.joinToString(", ")
        val extra = if (details.isNotBlank()) " ($details)" else ""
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

    /**
     * Guarda una ficha leída desde archivos locales .nfo / póster compañero (Jellyfin/Kodi).
     * Nunca sobrescribe una corrección manual fijada por el usuario.
     */
    suspend fun saveLocalMetadata(
        fileName: String,
        nfo: ParsedNfo?,
        localPosterBytes: ByteArray?,
        allowOnlineFallback: Boolean
    ): MediaMetadata? = withContext(Dispatchers.IO) {
        if (hasManualOverride(fileName)) return@withContext getCached(fileName)
        if (nfo == null && localPosterBytes == null) return@withContext null

        val parsed = MediaTitleParser.parse(fileName)
        val key = MediaTitleParser.cacheKeyFor(parsed)
        val now = System.currentTimeMillis()

        val savedPosterPath = if (localPosterBytes != null && localPosterBytes.isNotEmpty()) {
            savePosterBytesToDisk(key, localPosterBytes)
        } else {
            ""
        }

        // Si tenemos póster local y título en .nfo, queda completo al instante sin salir a internet
        if (nfo != null && savedPosterPath.isNotBlank()) {
            val meta = MediaMetadata(
                cacheKey = key,
                title = nfo.title.ifBlank { parsed.title },
                year = nfo.year ?: parsed.year,
                kind = nfo.kind,
                genre = nfo.genre,
                rating = nfo.rating,
                overview = nfo.overview,
                posterUrl = "",
                posterPath = savedPosterPath,
                source = "Local",
                fetchedAt = now,
                notFound = false,
                manualOverride = false
            )
            bitmapCache.remove(savedPosterPath)
            synchronized(indexLock) {
                memoryIndex[key] = meta
                persistIndexLocked()
            }
            return@withContext meta
        }

        // Si falta póster o falta .nfo, combinamos lo local con la búsqueda gratuita sin clave
        var online: MediaMetadata? = null
        if (allowOnlineFallback) {
            val lookupQuery = ParsedMediaQuery(
                title = nfo?.title?.ifBlank { parsed.title } ?: parsed.title,
                year = nfo?.year ?: parsed.year,
                isSeries = nfo?.kind == "tv" || parsed.isSeries
            )
            online = fetchOnlineNoKey(key, lookupQuery)
        }

        val finalPosterPath = when {
            savedPosterPath.isNotBlank() -> savedPosterPath
            online?.posterUrl?.isNotBlank() == true -> downloadPosterToDisk(key, online.posterUrl, forceOverwrite = true)
            else -> ""
        }
        val finalMeta = MediaMetadata(
            cacheKey = key,
            title = nfo?.title?.ifBlank { online?.title.orEmpty() }?.ifBlank { parsed.title }
                ?: online?.title?.ifBlank { parsed.title }
                ?: parsed.title,
            year = nfo?.year ?: online?.year ?: parsed.year,
            kind = nfo?.kind ?: online?.kind ?: if (parsed.isSeries) "tv" else "movie",
            genre = nfo?.genre?.ifBlank { online?.genre.orEmpty() } ?: online?.genre.orEmpty(),
            rating = nfo?.rating ?: online?.rating,
            overview = nfo?.overview?.ifBlank { online?.overview.orEmpty() } ?: online?.overview.orEmpty(),
            posterUrl = online?.posterUrl.orEmpty(),
            posterPath = finalPosterPath,
            source = if (nfo != null || savedPosterPath.isNotBlank()) "Local" else (online?.source.orEmpty()),
            fetchedAt = now,
            notFound = false,
            manualOverride = false,
            externalId = online?.externalId.orEmpty()
        )
        if (finalPosterPath.isNotBlank()) bitmapCache.remove(finalPosterPath)
        synchronized(indexLock) {
            memoryIndex[key] = finalMeta
            persistIndexLocked()
        }
        finalMeta
    }

    suspend fun fetchMetadataForFile(fileName: String, allowOnline: Boolean): MediaMetadata? =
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
                val shouldUpgrade = needsUpgrade(cached)
                if (!cached.notFound) {
                    if (!shouldUpgrade) {
                        if (hasPoster || cached.posterUrl.isBlank()) return@withContext cached
                        val restored = downloadPosterToDisk(key, cached.posterUrl)
                        val updated = cached.copy(posterPath = restored)
                        synchronized(indexLock) {
                            memoryIndex[key] = updated
                            persistIndexLocked()
                        }
                        return@withContext updated
                    }
                } else if (now - cached.fetchedAt < NEGATIVE_TTL_MS && !shouldUpgrade) {
                    return@withContext null
                }
            }

            if (!allowOnline) return@withContext cached?.takeUnless { it.notFound }

            networkSlots.withPermit {
                val best = fetchOnlineNoKey(key, parsed)
                if (best != null) {
                    val savedPath = if (best.posterUrl.isNotBlank()) {
                        downloadPosterToDisk(key, best.posterUrl, forceOverwrite = needsUpgrade(cached))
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
                    null
                }
            }
        }

    suspend fun searchCandidates(rawQuery: String): MetadataSearchResult =
        withContext(Dispatchers.IO) {
            val cleaned = rawQuery.trim()
            if (cleaned.length < 2) return@withContext MetadataSearchResult(emptyList(), null)

            val parsed = MediaTitleParser.parse(cleaned)
            val query = ParsedMediaQuery(
                title = parsed.title.ifBlank { cleaned },
                year = parsed.year,
                isSeries = parsed.isSeries
            )
            val tempKey = "search_${sha256Short(cleaned.lowercase(Locale.ROOT))}"

            val dedup = LinkedHashMap<String, Pair<Int, MediaMetadata>>()
            var anySuccess = false

            fun addHit(hit: MediaMetadata, score: Int) {
                val idKey = if (hit.externalId.isNotBlank()) {
                    hit.externalId
                } else {
                    "${hit.kind}|${normalizeTitle(hit.title)}|${hit.year ?: 0}"
                }
                val prev = dedup[idKey]
                if (prev == null || score > prev.first ||
                    (prev.second.posterUrl.isBlank() && hit.posterUrl.isNotBlank())
                ) {
                    val merged = if (prev != null) {
                        hit.copy(
                            posterUrl = hit.posterUrl.ifBlank { prev.second.posterUrl },
                            genre = hit.genre.ifBlank { prev.second.genre },
                            rating = hit.rating ?: prev.second.rating,
                            overview = hit.overview.ifBlank { prev.second.overview }
                        )
                    } else {
                        hit
                    }
                    dedup[idKey] = maxOf(score, prev?.first ?: score) to merged
                }
            }

            // 1. Cinemeta películas y series (póster vertical real + imdb_id)
            runCatching {
                val mv = searchCinemetaCatalog(tempKey, query, "movie")
                anySuccess = true
                mv.forEach { (s, m) -> addHit(m, s) }
            }
            runCatching {
                val tv = searchCinemetaCatalog(tempKey, query, "series")
                anySuccess = true
                tv.forEach { (s, m) -> addHit(m, s) }
            }

            // 2. IMDb Suggestion (excelente soporte para títulos en español)
            runCatching {
                val imdb = searchImdbSuggestion(tempKey, query)
                anySuccess = true
                imdb.forEach { (s, m) -> addHit(m, s) }
            }

            // 3. Respaldo ligero TVmaze si no hay coincidencias
            if (dedup.isEmpty()) {
                runCatching {
                    val tvm = searchTvmazeList(tempKey, query, 5)
                    anySuccess = true
                    tvm.forEachIndexed { idx, m -> addHit(m, 30 - idx * 3) }
                }
            }

            if (dedup.isEmpty() && !anySuccess) {
                return@withContext MetadataSearchResult(
                    emptyList(),
                    "Sin conexión con los catálogos públicos. Comprueba la red del televisor."
                )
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
            var enriched = candidate

            // Enriquecer detalles completos desde Cinemeta y sinopsis en español desde Wikipedia ES
            if (enriched.externalId.startsWith("tt")) {
                runCatching {
                    val meta = fetchCinemetaMeta(ovKey, enriched.externalId, enriched.kind)
                    if (meta != null) {
                        enriched = enriched.copy(
                            genre = meta.genre.ifBlank { enriched.genre },
                            rating = meta.rating ?: enriched.rating,
                            overview = meta.overview.ifBlank { enriched.overview },
                            posterUrl = enriched.posterUrl.ifBlank { meta.posterUrl },
                            year = enriched.year ?: meta.year
                        )
                    }
                }
            }
            val esPlot = fetchWikipediaSpanishSynopsis(enriched.title, enriched.year, enriched.kind == "tv")
            if (esPlot.isNotBlank()) {
                enriched = enriched.copy(overview = esPlot)
            }

            val savedPath = if (enriched.posterUrl.isNotBlank()) {
                downloadPosterToDisk(ovKey, enriched.posterUrl, forceOverwrite = true)
            } else {
                ""
            }
            val finalMeta = enriched.copy(
                cacheKey = ovKey,
                posterPath = savedPath,
                source = enriched.source.ifBlank { "Manual" },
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

    private fun fetchOnlineNoKey(key: String, parsed: ParsedMediaQuery): MediaMetadata? {
        val candidates = LinkedHashMap<String, Pair<Int, MediaMetadata>>()

        fun merge(list: List<Pair<Int, MediaMetadata>>) {
            list.forEach { (score, item) ->
                val idKey = if (item.externalId.isNotBlank()) {
                    item.externalId
                } else {
                    "${item.kind}|${normalizeTitle(item.title)}|${item.year ?: 0}"
                }
                val prev = candidates[idKey]
                if (prev == null || score > prev.first ||
                    (prev.second.posterUrl.isBlank() && item.posterUrl.isNotBlank())
                ) {
                    candidates[idKey] = maxOf(score, prev?.first ?: score) to (
                        if (prev != null) item.copy(
                            posterUrl = item.posterUrl.ifBlank { prev.second.posterUrl },
                            genre = item.genre.ifBlank { prev.second.genre },
                            rating = item.rating ?: prev.second.rating,
                            overview = item.overview.ifBlank { prev.second.overview }
                        ) else item
                    )
                }
            }
        }

        // Prioridad: Cinemeta del tipo esperado + IMDb Suggestion (para títulos en español)
        val primaryType = if (parsed.isSeries) "series" else "movie"
        val secondaryType = if (parsed.isSeries) "movie" else "series"
        merge(searchCinemetaCatalog(key, parsed, primaryType))
        merge(searchImdbSuggestion(key, parsed))
        if (candidates.isEmpty()) {
            merge(searchCinemetaCatalog(key, parsed, secondaryType))
        }

        var best = candidates.values.maxByOrNull { it.first }?.second
        if (best == null && parsed.isSeries) {
            best = searchTvmazeList(key, parsed, 1).firstOrNull()
        }
        if (best == null) return null

        // Completar nota IMDb, géneros y sinopsis en inglés (respaldo) desde Cinemeta meta
        if (best.externalId.startsWith("tt")) {
            val full = fetchCinemetaMeta(key, best.externalId, best.kind)
            if (full != null) {
                best = best.copy(
                    genre = full.genre.ifBlank { best.genre },
                    rating = full.rating ?: best.rating,
                    overview = full.overview.ifBlank { best.overview },
                    posterUrl = best.posterUrl.ifBlank { full.posterUrl },
                    year = best.year ?: full.year
                )
            }
        }

        // Enriquecer sinopsis en español desde Wikipedia ES (con respaldo en inglés si no hay artículo)
        val esPlot = fetchWikipediaSpanishSynopsis(best.title, best.year, best.kind == "tv")
        if (esPlot.isNotBlank()) {
            best = best.copy(overview = esPlot)
        } else if (best.title != parsed.title) {
            val altEsPlot = fetchWikipediaSpanishSynopsis(parsed.title, parsed.year, parsed.isSeries)
            if (altEsPlot.isNotBlank()) {
                best = best.copy(overview = altEsPlot)
            }
        }

        return best
    }

    private fun searchCinemetaCatalog(
        key: String,
        parsed: ParsedMediaQuery,
        cinemetaType: String // "movie" | "series"
    ): List<Pair<Int, MediaMetadata>> {
        val encoded = URLEncoder.encode(parsed.title, "UTF-8").replace("+", "%20")
        val url = "https://v3-cinemeta.strem.io/catalog/$cinemetaType/top/search=$encoded.json"
        val body = httpGet(url) ?: return emptyList()
        val metas = runCatching { JSONObject(body).optJSONArray("metas") }.getOrNull() ?: return emptyList()
        val kind = if (cinemetaType == "series") "tv" else "movie"
        val normQuery = normalizeTitle(parsed.title)

        val out = mutableListOf<Pair<Int, MediaMetadata>>()
        for (i in 0 until minOf(metas.length(), 10)) {
            val obj = metas.optJSONObject(i) ?: continue
            val imdbId = obj.optString("imdb_id", "").ifBlank { obj.optString("id", "") }
            val name = obj.optString("name", "").trim()
            if (name.isBlank()) continue
            val releaseInfo = obj.optString("releaseInfo", "").ifBlank { obj.optString("year", "") }
            val year = Regex("(19\\d{2}|20\\d{2})").find(releaseInfo)?.groupValues?.get(1)?.toIntOrNull()
            val posterUrl = obj.optString("poster", "").trim()
            val rating = obj.optString("imdbRating", "").toDoubleOrNull()?.takeIf { it > 0.0 }
            val desc = obj.optString("description", "").trim()
            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (g in 0 until minOf(genresArr.length(), 2)) {
                        val txt = genresArr.optString(g, "").trim()
                        if (txt.isNotBlank()) add(txt)
                    }
                }
            }.joinToString(", ")

            val score = scoreMatch(normQuery, name, parsed.year, year, parsed.isSeries, kind == "tv", posterUrl.isNotBlank(), i)
            out.add(
                score to MediaMetadata(
                    cacheKey = key,
                    title = name,
                    year = year,
                    kind = kind,
                    genre = genres,
                    rating = rating,
                    overview = desc,
                    posterUrl = posterUrl,
                    source = "Cinemeta",
                    externalId = imdbId
                )
            )
        }
        return out
    }

    private fun fetchCinemetaMeta(key: String, imdbId: String, kind: String): MediaMetadata? {
        val typeSeg = if (kind == "tv") "series" else "movie"
        val url = "https://v3-cinemeta.strem.io/meta/$typeSeg/$imdbId.json"
        val body = httpGet(url) ?: return null
        val obj = runCatching { JSONObject(body).optJSONObject("meta") }.getOrNull() ?: return null
        val name = obj.optString("name", "").trim()
        val releaseInfo = obj.optString("releaseInfo", "").ifBlank { obj.optString("year", "") }
        val year = Regex("(19\\d{2}|20\\d{2})").find(releaseInfo)?.groupValues?.get(1)?.toIntOrNull()
        val rating = obj.optString("imdbRating", "").toDoubleOrNull()?.takeIf { it > 0.0 }
        val desc = obj.optString("description", "").trim()
        val posterUrl = obj.optString("poster", "").trim()
        val genresArr = obj.optJSONArray("genres")
        val genres = buildList {
            if (genresArr != null) {
                for (g in 0 until minOf(genresArr.length(), 2)) {
                    val txt = genresArr.optString(g, "").trim()
                    if (txt.isNotBlank()) add(txt)
                }
            }
        }.joinToString(", ")
        return MediaMetadata(
            cacheKey = key,
            title = name,
            year = year,
            kind = kind,
            genre = genres,
            rating = rating,
            overview = desc,
            posterUrl = posterUrl,
            source = "Cinemeta",
            externalId = imdbId
        )
    }

    private fun searchImdbSuggestion(key: String, parsed: ParsedMediaQuery): List<Pair<Int, MediaMetadata>> {
        val cleanQuery = parsed.title.trim()
        if (cleanQuery.length < 2) return emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")
        val url = "https://v3.sg.media-imdb.com/suggestion/x/$encoded.json"
        val body = httpGet(url) ?: return emptyList()
        val arr = runCatching { JSONObject(body).optJSONArray("d") }.getOrNull() ?: return emptyList()
        val normQuery = normalizeTitle(cleanQuery)

        val out = mutableListOf<Pair<Int, MediaMetadata>>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            if (!id.startsWith("tt")) continue // solo películas/series, omitir actores/personas
            val qid = obj.optString("qid", "").lowercase(Locale.ROOT)
            val qType = obj.optString("q", "").lowercase(Locale.ROOT)
            val isTv = qid.contains("tv") || qType.contains("tv series") || qType.contains("mini")
            val isMovie = qid.contains("movie") || qType.contains("feature") || qType.contains("video")
            if (!isTv && !isMovie) continue

            val title = obj.optString("l", "").trim()
            if (title.isBlank()) continue
            val year = obj.optInt("y", 0).takeIf { it in 1900..2035 }
            val imgArr = obj.optJSONArray("i")
            val rawPoster = imgArr?.optString(0, "").orEmpty().trim()
            val posterUrl = if (rawPoster.contains("._V1_.")) {
                rawPoster.replace("._V1_.", "._V1_UX342_.")
            } else {
                rawPoster
            }
            val cast = obj.optString("s", "").trim()
            val kind = if (isTv) "tv" else "movie"

            val score = scoreMatch(normQuery, title, parsed.year, year, parsed.isSeries, isTv, posterUrl.isNotBlank(), i)
            out.add(
                score to MediaMetadata(
                    cacheKey = key,
                    title = title,
                    year = year,
                    kind = kind,
                    genre = if (isTv) "Serie" else "Película",
                    overview = if (cast.isNotBlank()) "Reparto: $cast" else "",
                    posterUrl = posterUrl,
                    source = "IMDb",
                    externalId = id
                )
            )
        }
        return out
    }

    private fun searchTvmazeList(key: String, parsed: ParsedMediaQuery, limit: Int): List<MediaMetadata> {
        val q = URLEncoder.encode(parsed.title, "UTF-8")
        val url = "https://api.tvmaze.com/search/shows?q=$q"
        val body = httpGet(url) ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()

        val list = mutableListOf<MediaMetadata>()
        for (i in 0 until minOf(arr.length(), limit)) {
            val wrapper = arr.optJSONObject(i) ?: continue
            val obj = wrapper.optJSONObject("show") ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isBlank()) continue
            val genresArr = obj.optJSONArray("genres")
            val genreList = buildList {
                if (genresArr != null) {
                    for (gIdx in 0 until minOf(genresArr.length(), 2)) {
                        val g = genresArr.optString(gIdx, "").trim()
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
            val cleanSummary = rawSummary.replace(htmlRegex, " ").replace(whitespaceRegex, " ").trim()
            val year = obj.optString("premiered", "").take(4).toIntOrNull()
            val externals = obj.optJSONObject("externals")
            val imdbId = externals?.optString("imdb", "").orEmpty().takeIf { it.startsWith("tt") }.orEmpty()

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
                    source = "Cinemeta",
                    externalId = imdbId
                )
            )
        }
        return list
    }

    private fun fetchWikipediaSpanishSynopsis(title: String, year: Int?, isSeries: Boolean): String {
        if (title.isBlank()) return ""
        val typeHint = if (isSeries) "serie de televisión" else "película"
        val searchTerm = buildString {
            append(title)
            if (year != null) append(" $year")
            append(" $typeHint")
        }
        val encodedSearch = URLEncoder.encode(searchTerm, "UTF-8")
        val searchUrl = "https://es.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encodedSearch&srlimit=5&format=json&utf8=1"
        val searchBody = httpGet(searchUrl) ?: return ""
        val hits = runCatching {
            JSONObject(searchBody).optJSONObject("query")?.optJSONArray("search")
        }.getOrNull() ?: return ""

        val normTarget = normalizeTitle(title)
        var chosenPage = ""
        var bestScore = 0

        for (i in 0 until hits.length()) {
            val h = hits.optJSONObject(i) ?: continue
            val pageTitle = h.optString("title", "").trim()
            if (pageTitle.isBlank() || pageTitle.contains("desambiguación", ignoreCase = true)) continue
            val snippet = h.optString("snippet", "").replace(htmlRegex, " ").lowercase(Locale.ROOT)
            val normPage = normalizeTitle(pageTitle)

            val isMediaArticle = MEDIA_KEYWORDS_ES.any { kw -> snippet.contains(kw) } ||
                pageTitle.contains("película", ignoreCase = true) ||
                pageTitle.contains("serie", ignoreCase = true)
            if (!isMediaArticle) continue

            var score = 0
            if (normPage == normTarget || normPage.startsWith("$normTarget ")) score += 50
            else if (normPage.contains(normTarget)) score += 25
            if (year != null && (snippet.contains(year.toString()) || pageTitle.contains(year.toString()))) {
                score += 35
            }
            if (score > bestScore) {
                bestScore = score
                chosenPage = pageTitle
            }
        }

        if (chosenPage.isBlank() || bestScore < 25) return ""
        val encodedPage = URLEncoder.encode(chosenPage.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val summaryUrl = "https://es.wikipedia.org/api/rest_v1/page/summary/$encodedPage"
        val summaryBody = httpGet(summaryUrl) ?: return ""
        val obj = runCatching { JSONObject(summaryBody) }.getOrNull() ?: return ""
        if (obj.optString("type", "") != "standard") return ""
        val extract = obj.optString("extract", "").trim()
        val description = obj.optString("description", "").lowercase(Locale.ROOT)
        val combined = "$description ${extract.lowercase(Locale.ROOT)}"
        if (MEDIA_KEYWORDS_ES.none { kw -> combined.contains(kw) }) return ""
        if (extract.length < 30) return ""
        return extract.replace(whitespaceRegex, " ").take(380)
    }

    private fun scoreMatch(
        normQuery: String,
        candidateTitle: String,
        wantedYear: Int?,
        candidateYear: Int?,
        wantedSeries: Boolean,
        candidateSeries: Boolean,
        hasPoster: Boolean,
        rankIndex: Int
    ): Int {
        val normTitle = normalizeTitle(candidateTitle)
        var score = 0
        when {
            normTitle == normQuery -> score += 55
            normTitle.startsWith(normQuery) -> score += 32
            normTitle.contains(normQuery) -> score += 18
        }
        if (wantedSeries == candidateSeries) score += 22
        if (wantedYear != null && candidateYear != null) {
            val diff = abs(candidateYear - wantedYear)
            score += when {
                diff == 0 -> 50
                diff == 1 -> 22
                diff <= 3 -> 0
                else -> -minOf(diff * 2, 24)
            }
        }
        if (hasPoster) score += 14
        score += maxOf(0, 12 - rankIndex * 2)
        return score
    }

    private fun normalizeTitle(raw: String): String =
        Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(combiningMarksRegex, "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .replace(whitespaceRegex, " ")
            .trim()

    private fun savePosterBytesToDisk(key: String, bytes: ByteArray): String {
        val target = File(posterDir, "${sha256Short(key)}.jpg")
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return ""
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, 360, 540)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return ""
            target.outputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            bmp.recycle()
            if (target.length() > 512L) target.absolutePath else ""
        }.getOrDefault("")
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

    private fun httpGet(urlStr: String): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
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
        private const val USER_AGENT = "KinevoTV/1.6.2 (Android TV video player)"
        private const val NEGATIVE_TTL_MS = 24L * 60L * 60L * 1000L
        private val CURRENT_SOURCES = setOf("Local", "Cinemeta", "IMDb")
        private val MEDIA_KEYWORDS_ES = listOf(
            "película", "pelicula", "serie de televisión", "serie", "film",
            "documental", "animación", "animada", "dirigida por", "protagonizada",
            "estrenada", "miniserie", "cortometraje"
        )
    }
}
