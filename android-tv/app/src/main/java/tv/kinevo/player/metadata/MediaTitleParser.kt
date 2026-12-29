package tv.kinevo.player.metadata

import java.util.Locale

data class ParsedMediaQuery(
    val title: String,
    val year: Int? = null,
    val isSeries: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null
)

/**
 * Limpia nombres de archivo típicos de descargas para mejorar los aciertos en
 * catálogos públicos sin clave API (Cinemeta, IMDb, Wikipedia ES y TVmaze) sin
 * depender de bibliotecas externas.
 */
object MediaTitleParser {

    private val bracketRegex = Regex("\\[[^\\]]*\\]")
    private val parenRegex = Regex("\\(([^)]*)\\)")
    private val yearRegex = Regex("\\b(19\\d{2}|20\\d{2})\\b")
    private val seriesSxeRegex = Regex("\\bS(\\d{1,2})\\s*[._-]?\\s*E(\\d{1,3})\\b", RegexOption.IGNORE_CASE)
    private val seriesXRegex = Regex("\\b(\\d{1,2})x(\\d{1,3})\\b", RegexOption.IGNORE_CASE)
    private val seriesWordRegex = Regex("\\b(?:temporada|season|cap(?:itulo)?|ep(?:isodio)?)\\s*\\d{1,3}\\b", RegexOption.IGNORE_CASE)
    private val separatorRegex = Regex("[._]+")
    private val multiSpaceRegex = Regex("\\s+")

    private val noiseCutRegex = Regex(
        "\\b(?:2160p|1080p|720p|480p|4k|uhd|fhd|hdrip|brrip|bdrip|bluray|blu-ray|webrip|web-dl|webdl|dvdrip|dvdscr|remux|hdtv|x264|x265|hevc|h\\s?264|h\\s?265|av1|10bit|hi10p|hdr10\\+?|hdr|dv|dovi|dolby|vision|dts-hd|dts|truehd|atmos|eac3|ddp\\d?\\.?\\d?|ac3|aac|flac|mp3|dual|multi|castellano|espa[nñ]ol|latino|spanish|spa|eng|english|subtitulado|subs|sub|vose|vos|proper|repack|extended|unrated|directors?\\s+cut|imax|nf|amzn|dsnp|hmax|atvp)\\b",
        RegexOption.IGNORE_CASE
    )

    fun parse(fileName: String): ParsedMediaQuery {
        val noExt = fileName.substringBeforeLast('.', fileName).trim()
        var working = noExt

        // 1. Extraer año (priorizando el último año válido entre 1920 y 2035)
        val years = yearRegex.findAll(working)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it in 1920..2035 }
            .toList()
        var detectedYear: Int? = years.lastOrNull()

        // 2. Detectar si parece episodio de serie
        var isSeries = false
        var season: Int? = null
        var episode: Int? = null
        var cutIndex = working.length

        seriesSxeRegex.find(working)?.let { match ->
            isSeries = true
            season = match.groupValues[1].toIntOrNull()
            episode = match.groupValues[2].toIntOrNull()
            if (match.range.first > 1) cutIndex = minOf(cutIndex, match.range.first)
        }
        if (!isSeries) {
            seriesXRegex.find(working)?.let { match ->
                isSeries = true
                season = match.groupValues[1].toIntOrNull()
                episode = match.groupValues[2].toIntOrNull()
                if (match.range.first > 1) cutIndex = minOf(cutIndex, match.range.first)
            }
        }
        if (!isSeries) {
            seriesWordRegex.find(working)?.let { match ->
                isSeries = true
                if (match.range.first > 1) cutIndex = minOf(cutIndex, match.range.first)
            }
        }

        if (cutIndex < working.length) {
            working = working.substring(0, cutIndex)
        }

        // 3. Quitar bloques entre corchetes y paréntesis (rescatando el año si aún falta)
        working = working.replace(bracketRegex, " ")
        working = working.replace(parenRegex) { match ->
            val inner = match.groupValues[1]
            if (detectedYear == null) {
                detectedYear = yearRegex.find(inner)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in 1920..2035 }
            }
            " "
        }

        // 4. Normalizar separadores y recortar a partir de la primera etiqueta técnica
        working = working.replace(separatorRegex, " ")
        val noiseMatch = noiseCutRegex.find(working)
        if (noiseMatch != null && noiseMatch.range.first > 1) {
            working = working.substring(0, noiseMatch.range.first)
        }

        // Si el año quedó dentro del título final y hay texto antes, recortarlo
        if (!isSeries && detectedYear != null) {
            val yMatch = Regex("\\b${detectedYear}\\b").find(working)
            if (yMatch != null && yMatch.range.first >= 2) {
                working = working.substring(0, yMatch.range.first)
            }
        }

        working = working
            .replace(Regex("[-–—]+$"), " ")
            .replace(Regex("^[-–—]+"), " ")
            .replace(multiSpaceRegex, " ")
            .trim()

        val fallback = noExt.replace(separatorRegex, " ").replace(multiSpaceRegex, " ").trim()
        val finalTitle = if (working.length >= 2) working else fallback

        return ParsedMediaQuery(
            title = finalTitle,
            year = detectedYear,
            isSeries = isSeries,
            season = season,
            episode = episode
        )
    }

    fun cacheKeyFor(parsed: ParsedMediaQuery): String {
        val kind = if (parsed.isSeries) "tv" else "mv"
        val norm = parsed.title.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val yearPart = parsed.year?.toString() ?: "0"
        return "${kind}_${norm}_${yearPart}"
    }
}
