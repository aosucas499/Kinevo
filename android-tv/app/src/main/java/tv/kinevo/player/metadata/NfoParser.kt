package tv.kinevo.player.metadata

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

data class ParsedNfo(
    val title: String,
    val originalTitle: String = "",
    val year: Int? = null,
    val kind: String = "movie",
    val genre: String = "",
    val rating: Double? = null,
    val overview: String = ""
)

/**
 * Parser XML ligero para archivos .nfo estándar de Jellyfin, Kodi y TinyMediaManager
 * usando XmlPullParser incluido en Android SDK (sin dependencias externas).
 */
object NfoParser {

    fun parse(rawBytes: ByteArray): ParsedNfo? {
        if (rawBytes.isEmpty()) return null
        val text = rawBytes.toString(Charsets.UTF_8)
            .removePrefix("\uFEFF")
            .trim()
        if (!text.startsWith("<")) return null

        return runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(text))

            var rootTag = ""
            var title = ""
            var originalTitle = ""
            var year: Int? = null
            var premiered = ""
            var plot = ""
            var outline = ""
            var directRating: Double? = null
            var nestedRating: Double? = null
            val genres = mutableListOf<String>()

            val tagStack = ArrayDeque<String>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name?.lowercase().orEmpty()
                        if (rootTag.isEmpty() && name.isNotEmpty()) rootTag = name
                        tagStack.addLast(name)
                    }
                    XmlPullParser.TEXT -> {
                        val value = parser.text?.trim().orEmpty()
                        if (value.isNotEmpty() && tagStack.isNotEmpty()) {
                            val current = tagStack.last()
                            val parent = if (tagStack.size >= 2) tagStack[tagStack.size - 2] else ""
                            when {
                                current == "title" && parent == rootTag && title.isBlank() -> title = value
                                current == "originaltitle" && parent == rootTag && originalTitle.isBlank() -> originalTitle = value
                                current == "year" && parent == rootTag && year == null ->
                                    year = value.take(4).toIntOrNull()?.takeIf { it in 1900..2035 }
                                (current == "premiered" || current == "releasedate" || current == "aired") && parent == rootTag && premiered.isBlank() ->
                                    premiered = value
                                current == "plot" && parent == rootTag && plot.isBlank() -> plot = value
                                current == "outline" && parent == rootTag && outline.isBlank() -> outline = value
                                current == "genre" && parent == rootTag && genres.size < 2 && value !in genres -> genres.add(value)
                                current == "rating" && parent == rootTag && directRating == null ->
                                    directRating = value.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.1..10.0 }
                                current == "value" && parent == "rating" && nestedRating == null ->
                                    nestedRating = value.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.1..10.0 }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tagStack.isNotEmpty()) tagStack.removeLast()
                    }
                }
                event = parser.next()
            }

            val finalTitle = title.ifBlank { originalTitle }
            val finalOverview = plot.ifBlank { outline }
            val finalYear = year ?: premiered.take(4).toIntOrNull()?.takeIf { it in 1900..2035 }
            val finalRating = directRating ?: nestedRating
            val kind = if (rootTag == "tvshow" || rootTag == "episodedetails") "tv" else "movie"

            if (finalTitle.isBlank() && finalOverview.isBlank() && finalYear == null) {
                null
            } else {
                ParsedNfo(
                    title = finalTitle,
                    originalTitle = originalTitle,
                    year = finalYear,
                    kind = kind,
                    genre = genres.joinToString(", "),
                    rating = finalRating,
                    overview = finalOverview
                )
            }
        }.getOrNull()
    }
}
