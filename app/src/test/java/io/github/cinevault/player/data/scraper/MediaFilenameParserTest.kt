package io.github.cinevault.player.data.scraper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFilenameParserTest {

    @Test
    fun `parses bilingual movie with year and 4K HDR specs`() {
        val r = MediaFilenameParser.parse("The.Irishman.爱尔兰人.2019.2160p.WEB-DL.DV.HDR10+.HEVC.DDP5.1.Atmos.mkv")
        assertFalse(r.isSeries)
        assertEquals("The Irishman 爱尔兰人", r.cleanTitle)
        assertEquals(2019, r.year)
        assertEquals("4K", r.techSpecs.resolution)
        assertEquals("DV", r.techSpecs.hdr)
        assertEquals("HEVC", r.techSpecs.codec)
        assertEquals("EAC3", r.techSpecs.audio)
    }

    @Test
    fun `parses explicit tmdbid tags in curly and square brackets`() {
        val r1 = MediaFilenameParser.parse("盗梦空间 {tmdb-27205}.2010.1080p.BluRay.x264.mkv")
        assertEquals(27205, r1.explicitTmdbId)
        assertEquals("盗梦空间", r1.cleanTitle)
        assertEquals(2010, r1.year)

        val r2 = MediaFilenameParser.parse("[tmdbid=157336] 星际穿越.2014.4K.REMUX.TrueHD.mkv")
        assertEquals(157336, r2.explicitTmdbId)
        assertEquals("星际穿越", r2.cleanTitle)
        assertEquals("TrueHD", r2.techSpecs.audio)
        assertEquals("REMUX", r2.techSpecs.sourceTag)
    }

    @Test
    fun `parses standard SxxExx series and S00 specials`() {
        val ep = MediaFilenameParser.parse("Shameless.无耻之徒.S03E07.1080p.AMZN.WEB-DL.mkv")
        assertTrue(ep.isSeries)
        assertEquals("Shameless 无耻之徒", ep.cleanTitle)
        assertEquals(3, ep.season)
        assertEquals(7, ep.episode)

        val special = MediaFilenameParser.parse("无耻之徒.S00E01.Sneak.Peek.1080p.mkv")
        assertTrue(special.isSeries)
        assertEquals(0, special.season)
        assertEquals(1, special.episode)
    }

    @Test
    fun `parses bare S02E13 and underscore or CJK adjacent SxxExx with folder inheritance`() {
        val bareInShowDir = MediaFilenameParser.parse(
            fileName = "S02E13_1080p.mp4",
            parentFolder = "纸牌屋S02",
            grandParentFolder = ""
        )
        assertTrue(bareInShowDir.isSeries)
        assertEquals("纸牌屋", bareInShowDir.cleanTitle)
        assertEquals(2, bareInShowDir.season)
        assertEquals(13, bareInShowDir.episode)

        val bareInSeasonDir = MediaFilenameParser.parse(
            fileName = "S02E12.mkv",
            parentFolder = "Season 2",
            grandParentFolder = "纸牌屋"
        )
        assertTrue(bareInSeasonDir.isSeries)
        assertEquals("纸牌屋", bareInSeasonDir.cleanTitle)
        assertEquals(2, bareInSeasonDir.season)
        assertEquals(12, bareInSeasonDir.episode)

        val bareInRoot = MediaFilenameParser.parse(
            fileName = "S02E13.mp4",
            parentFolder = "",
            grandParentFolder = ""
        )
        assertTrue(bareInRoot.isSeries)
        assertFalse(bareInRoot.hasExplicitTitle)
        assertEquals(2, bareInRoot.season)
        assertEquals(13, bareInRoot.episode)

        val cjkAdjacent = MediaFilenameParser.parse("纸牌屋S02E11中字.mp4")
        assertTrue(cjkAdjacent.isSeries)
        assertEquals("纸牌屋", cjkAdjacent.cleanTitle)
        assertEquals(2, cjkAdjacent.season)
        assertEquals(11, cjkAdjacent.episode)
    }

    @Test
    fun `parses Chinese multi-episode ranges like Violet Evergarden compilation`() {
        val r1 = MediaFilenameParser.parse("紫罗兰永恒花园 剧场剪辑版 第01-03集 4K.mkv")
        assertTrue(r1.isSeries)
        assertEquals("紫罗兰永恒花园 剧场剪辑版", r1.cleanTitle)
        assertEquals(1, r1.season)
        assertEquals(1, r1.episode)
        assertEquals(3, r1.episodeEnd)
        assertEquals("第 1-3 集", r1.episodeLabel)
        assertEquals("4K", r1.techSpecs.resolution)

        val r2 = MediaFilenameParser.parse("紫罗兰永恒花园 剧场剪辑版 第11-13集 2160p.mp4")
        assertTrue(r2.isSeries)
        assertEquals("紫罗兰永恒花园 剧场剪辑版", r2.cleanTitle)
        assertEquals(11, r2.episode)
        assertEquals(13, r2.episodeEnd)
        assertEquals("第 11-13 集", r2.episodeLabel)
    }

    @Test
    fun `parses fansub bracketed anime episodes accurately`() {
        val r1 = MediaFilenameParser.parse("[动漫国][葬送的芙莉莲][08][1080P].mp4")
        assertTrue(r1.isSeries)
        assertEquals("葬送的芙莉莲", r1.cleanTitle)
        assertEquals(1, r1.season)
        assertEquals(8, r1.episode)

        val r2 = MediaFilenameParser.parse("[SubsPlease] Violet Evergarden - 10 (1080p).mkv")
        assertTrue(r2.isSeries)
        assertEquals("Violet Evergarden", r2.cleanTitle)
        assertEquals(10, r2.episode)
    }

    @Test
    fun `parses Chinese season and episode notation`() {
        val r1 = MediaFilenameParser.parse("三体 第一季第十二集 2160p 杜比视界 国粤双语.mkv")
        assertTrue(r1.isSeries)
        assertEquals("三体", r1.cleanTitle)
        assertEquals(1, r1.season)
        assertEquals(12, r1.episode)
        assertEquals("4K", r1.techSpecs.resolution)
        assertEquals("DV", r1.techSpecs.hdr)

        val r2 = MediaFilenameParser.parse("[字幕组] 葬送的芙莉莲 第05话 1080p AV1.mkv")
        assertTrue(r2.isSeries)
        assertEquals("葬送的芙莉莲", r2.cleanTitle)
        assertEquals(1, r2.season)
        assertEquals(5, r2.episode)
        assertEquals("AV1", r2.techSpecs.codec)
    }

    @Test
    fun `uses parent and grandparent folder context for numeric episode filenames`() {
        val r = MediaFilenameParser.parse(
            fileName = "08.mkv",
            parentFolder = "Season 02",
            grandParentFolder = "权力的游戏 (2011)"
        )
        assertTrue(r.isSeries)
        assertEquals("权力的游戏", r.cleanTitle)
        assertEquals(2011, r.year)
        assertEquals(2, r.season)
        assertEquals(8, r.episode)
    }

    @Test
    fun `parses EP notation and 1x02 notation`() {
        val r1 = MediaFilenameParser.parse("漫长的季节.2023.EP04.4K.HDR10.mp4")
        assertTrue(r1.isSeries)
        assertEquals("漫长的季节", r1.cleanTitle)
        assertEquals(1, r1.season)
        assertEquals(4, r1.episode)
        assertEquals("HDR10", r1.techSpecs.hdr)

        val r2 = MediaFilenameParser.parse("Breaking.Bad.2x10.Over.720p.mkv")
        assertTrue(r2.isSeries)
        assertEquals("Breaking Bad", r2.cleanTitle)
        assertEquals(2, r2.season)
        assertEquals(10, r2.episode)
        assertEquals("720P", r2.techSpecs.resolution)
    }

    @Test
    fun `parses Chinese numerals accurately`() {
        assertEquals(1, MediaFilenameParser.parseChineseOrArabicInt("一"))
        assertEquals(10, MediaFilenameParser.parseChineseOrArabicInt("十"))
        assertEquals(14, MediaFilenameParser.parseChineseOrArabicInt("十四"))
        assertEquals(23, MediaFilenameParser.parseChineseOrArabicInt("二十三"))
        assertEquals(105, MediaFilenameParser.parseChineseOrArabicInt("一百零五"))
        assertNull(MediaFilenameParser.parseChineseOrArabicInt(""))
    }

    @Test
    fun `skips macOS AppleDouble 4KB dot-underscore ghost files and BDRip menu or CM junk`() {
        assertTrue(MediaFilenameParser.shouldSkipMediaFile("._紫罗兰永恒花园 第01-03集.mkv", 4096L, isStrm = false))
        assertTrue(MediaFilenameParser.shouldSkipMediaFile("._Keiken Zumi [01].mkv", 4096L, isStrm = false))
        assertTrue(MediaFilenameParser.shouldSkipMediaFile("tiny_corrupt.mp4", 8192L, isStrm = false))
        assertTrue(MediaFilenameParser.shouldSkipMediaFile("[VCB-Studio] Show [Menu01][1080p].mkv", 40_000_000L, isStrm = false))
        assertTrue(MediaFilenameParser.shouldSkipMediaFile("[VCB-Studio] Show [CM02][1080p].mkv", 15_000_000L, isStrm = false))
        assertFalse(MediaFilenameParser.shouldSkipMediaFile("movie_stream.strm", 256L, isStrm = true))
        assertFalse(MediaFilenameParser.shouldSkipMediaFile("铃芽之旅.2022.1080p.mkv", 4_200_000_000L, isStrm = false))
    }

    @Test
    fun `routes BDRip NCOP NCED PV and SPs subfolder clips into Season 0 specials instead of Movies`() {
        val ncop = MediaFilenameParser.parse(
            fileName = "[VCB-Studio] Keiken Zumi na Kimi to Keiken Zero na Ore ga, Otsukiai Suru Hanashi. [NCOP01][Ma10p_1080p][x265_flac].mkv",
            parentFolder = "SPs",
            grandParentFolder = "经验丰富的你和经验为零的我交往的故事"
        )
        assertTrue(ncop.isSeries)
        assertTrue(ncop.isSpecialExtra)
        assertEquals(0, ncop.season)
        assertEquals("经验丰富的你和经验为零的我交往的故事", ncop.cleanTitle)

        val pv = MediaFilenameParser.parse(
            fileName = "[VCB-Studio] Keiken Zumi na Kimi to [PV02][Ma10p_1080p].mkv"
        )
        assertTrue(pv.isSeries)
        assertTrue(pv.isSpecialExtra)
        assertEquals(0, pv.season)
    }

    @Test
    fun `unifies multiple quality editions of the same movie into identical title and year with distinct labels`() {
        val hdrMkv = MediaFilenameParser.parse("紫罗兰永恒花园 剧场版 (2020) [4K HDR杜比全景声 多语中字].mkv")
        val sdrMp4 = MediaFilenameParser.parse("紫罗兰永恒花园 剧场版 (2020) [4K简中内嵌].mp4")

        assertFalse(hdrMkv.isSeries)
        assertFalse(sdrMp4.isSeries)
        assertEquals("紫罗兰永恒花园 剧场版", hdrMkv.cleanTitle)
        assertEquals(hdrMkv.cleanTitle, sdrMp4.cleanTitle)
        assertEquals(2020, hdrMkv.year)
        assertEquals(2020, sdrMp4.year)
        assertEquals("4K", hdrMkv.techSpecs.resolution)
        assertEquals("HDR", hdrMkv.techSpecs.hdr)
        assertEquals("Atmos", hdrMkv.techSpecs.audio)
        assertEquals("4K", sdrMp4.techSpecs.resolution)

        val mkvLabels = MediaFilenameParser.extractEditionLabels("紫罗兰永恒花园 剧场版 (2020) [4K HDR杜比全景声 多语中字].mkv")
        val mp4Labels = MediaFilenameParser.extractEditionLabels("紫罗兰永恒花园 剧场版 (2020) [4K简中内嵌].mp4")
        assertTrue(mkvLabels.containsAll(listOf("4K", "HDR", "Atmos", "多语中字", "MKV")))
        assertTrue(mp4Labels.containsAll(listOf("4K", "简中内嵌", "MP4")))
    }
}
