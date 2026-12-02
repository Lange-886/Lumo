package io.github.cinevault.player.data.scraper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NfoParserTest {

    @Test
    fun `parses Kodi and Emby movie nfo with uniqueid ratings genres and cast`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <movie>
                <title>星际穿越</title>
                <originaltitle>Interstellar</originaltitle>
                <year>2014</year>
                <runtime>169</runtime>
                <ratings>
                    <rating name="tmdb" max="10" default="true">
                        <value>8.6</value>
                    </rating>
                </ratings>
                <plot>近未来地球农作物枯萎，一队探险家穿越虫洞寻找人类新家园。</plot>
                <uniqueid type="imdb">tt0816692</uniqueid>
                <uniqueid type="tmdb" default="true">157336</uniqueid>
                <genre>科幻</genre>
                <genre>冒险</genre>
                <actor>
                    <name>马修·麦康纳</name>
                    <role>Cooper</role>
                    <thumb>https://image.tmdb.org/t/p/w185/test.jpg</thumb>
                </actor>
                <thumb aspect="poster">https://image.tmdb.org/t/p/w500/poster.jpg</thumb>
                <fanart>
                    <thumb>https://image.tmdb.org/t/p/w1280/fanart.jpg</thumb>
                </fanart>
            </movie>
        """.trimIndent()

        val parsed = NfoParser.parse(xml)
        assertNotNull(parsed)
        assertEquals("movie", parsed!!.rootType)
        assertEquals("星际穿越", parsed.title)
        assertEquals("Interstellar", parsed.originalTitle)
        assertEquals(2014, parsed.year)
        assertEquals(169, parsed.runtimeMinutes)
        assertEquals(8.6f, parsed.rating!!, 0.01f)
        assertEquals(157336, parsed.tmdbId)
        assertEquals(listOf("科幻", "冒险"), parsed.genres)
        assertEquals(1, parsed.cast.size)
        assertEquals("马修·麦康纳", parsed.cast[0].name)
        assertEquals("https://image.tmdb.org/t/p/w500/poster.jpg", parsed.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/fanart.jpg", parsed.backdropUrl)
    }

    @Test
    fun `returns null safely on malformed xml`() {
        assertNull(NfoParser.parse(""))
        assertNull(NfoParser.parse("<not-closed>"))
    }
}
