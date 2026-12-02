package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.model.CastMember
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

data class ParsedNfo(
    val rootType: String, // movie, tvshow, episodedetails
    val title: String? = null,
    val originalTitle: String? = null,
    val year: Int? = null,
    val rating: Float? = null,
    val overview: String? = null,
    val tmdbId: Int? = null,
    val runtimeMinutes: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val posterUrl: String? = null,
    val backdropUrl: String? = null
)

object NfoParser {

    fun parse(xml: String): ParsedNfo? {
        if (xml.isBlank()) return null
        return runCatching {
            val cleaned = xml.trim().removePrefix("\uFEFF")
            val factory = DocumentBuilderFactory.newInstance().apply {
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(cleaned)))
            val root = doc.documentElement ?: return@runCatching null
            val rootType = root.tagName.lowercase()

            val title = firstText(root, "title")
            val originalTitle = firstText(root, "originaltitle")
            val year = firstText(root, "year")?.toIntOrNull()
                ?: firstText(root, "premiered")?.take(4)?.toIntOrNull()
                ?: firstText(root, "aired")?.take(4)?.toIntOrNull()
            val rating = firstText(root, "rating")?.toFloatOrNull()
                ?: findNestedRating(root)
            val plot = firstText(root, "plot") ?: firstText(root, "outline")
            val runtime = firstText(root, "runtime")?.filter { it.isDigit() }?.toIntOrNull()
            val season = firstText(root, "season")?.toIntOrNull()
            val episode = firstText(root, "episode")?.toIntOrNull()

            val tmdbId = firstText(root, "tmdbid")?.toIntOrNull()
                ?: findUniqueTmdbId(root)

            val genres = allTexts(root, "genre")
            val cast = parseActors(root)

            val posterUrl = findThumb(root, "poster") ?: firstText(root, "poster")
            val backdropUrl = findFanartThumb(root) ?: findThumb(root, "fanart")

            ParsedNfo(
                rootType = rootType,
                title = title,
                originalTitle = originalTitle,
                year = year,
                rating = rating,
                overview = plot,
                tmdbId = tmdbId,
                runtimeMinutes = runtime,
                season = season,
                episode = episode,
                genres = genres,
                cast = cast,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl
            )
        }.getOrNull()
    }

    private fun firstText(parent: Element, tag: String): String? {
        val list = parent.getElementsByTagName(tag)
        if (list.length == 0) return null
        return list.item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun allTexts(parent: Element, tag: String): List<String> {
        val list = parent.getElementsByTagName(tag)
        val out = mutableListOf<String>()
        for (i in 0 until list.length) {
            val txt = list.item(i)?.textContent?.trim()
            if (!txt.isNullOrEmpty()) out += txt
        }
        return out.distinct()
    }

    private fun findUniqueTmdbId(root: Element): Int? {
        val ids = root.getElementsByTagName("uniqueid")
        for (i in 0 until ids.length) {
            val el = ids.item(i) as? Element ?: continue
            if (el.getAttribute("type").equals("tmdb", ignoreCase = true)) {
                return el.textContent?.trim()?.toIntOrNull()
            }
        }
        return null
    }

    private fun findNestedRating(root: Element): Float? {
        val ratings = root.getElementsByTagName("rating")
        for (i in 0 until ratings.length) {
            val el = ratings.item(i) as? Element ?: continue
            val valueEl = el.getElementsByTagName("value")
            if (valueEl.length > 0) {
                valueEl.item(0)?.textContent?.trim()?.toFloatOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun parseActors(root: Element): List<CastMember> {
        val actors = root.getElementsByTagName("actor")
        val out = mutableListOf<CastMember>()
        for (i in 0 until actors.length) {
            val el = actors.item(i) as? Element ?: continue
            val name = firstText(el, "name") ?: continue
            val role = firstText(el, "role").orEmpty()
            val thumb = firstText(el, "thumb")
            out += CastMember(name = name, character = role, profileUrl = thumb)
            if (out.size >= 15) break
        }
        return out
    }

    private fun findThumb(root: Element, aspect: String): String? {
        val thumbs = root.getElementsByTagName("thumb")
        for (i in 0 until thumbs.length) {
            val el = thumbs.item(i) as? Element ?: continue
            if (el.getAttribute("aspect").equals(aspect, ignoreCase = true)) {
                el.textContent?.trim()?.takeIf { it.startsWith("http") }?.let { return it }
            }
        }
        return null
    }

    private fun findFanartThumb(root: Element): String? {
        val fanarts = root.getElementsByTagName("fanart")
        for (i in 0 until fanarts.length) {
            val el = fanarts.item(i) as? Element ?: continue
            val thumb = firstText(el, "thumb")
            if (thumb != null && thumb.startsWith("http")) return thumb
        }
        return null
    }
}
