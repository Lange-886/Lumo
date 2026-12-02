package io.github.cinevault.player

import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.MediaCategoryClassifier
import io.github.cinevault.player.data.scraper.MediaFilenameParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCategoryClassifierTest {

    @Test
    fun `live action movies and series remain in MOVIE and SERIES`() {
        val movie = MediaItemEntity(
            id = "pub:movie:12345678",
            mediaType = MediaType.MOVIE.name,
            tmdbId = -12345678,
            title = "壮志凌云：独行侠",
            year = 2022,
            genres = "动作 / 剧情",
            sourceId = "s1",
            isMatched = true
        )
        assertEquals(MediaType.MOVIE, MediaCategoryClassifier.resolveCategory(movie))
        assertFalse(MediaCategoryClassifier.isEpisodic(movie))

        val series = MediaItemEntity(
            id = "tmdb:series:1425",
            mediaType = MediaType.SERIES.name,
            tmdbId = 1425,
            title = "纸牌屋",
            year = 2014,
            genres = "剧情",
            totalEpisodes = 13,
            sourceId = "s1",
            isMatched = true
        )
        assertEquals(MediaType.SERIES, MediaCategoryClassifier.resolveCategory(series))
        assertTrue(MediaCategoryClassifier.isEpisodic(series))
    }

    @Test
    fun `existing Bangumi and animation genre items automatically resolve to ANIME while preserving episodic vs movie layout`() {
        val keikenSeries = MediaItemEntity(
            id = "pub:series:395432",
            mediaType = MediaType.SERIES.name,
            tmdbId = -395432,
            title = "经验丰富的你和经验为零的我交往的故事",
            year = 2023,
            genres = "校园 / 恋爱",
            totalEpisodes = 12,
            sourceId = "s1",
            isMatched = true
        )
        val epFiles = listOf(
            MediaFileEntity(
                id = "f1",
                sourceId = "s1",
                mediaItemId = keikenSeries.id,
                remotePath = "/Anime/S01E01.mkv",
                fileName = "[ANi] S01E01.mkv",
                seasonNumber = 1,
                episodeNumber = 1
            )
        )
        assertEquals(MediaType.ANIME, MediaCategoryClassifier.resolveCategory(keikenSeries, epFiles))
        assertTrue(MediaCategoryClassifier.isEpisodic(keikenSeries, epFiles))

        val violetMovie = MediaItemEntity(
            id = "movie:abc12345",
            mediaType = MediaType.ANIME.name,
            tmdbId = -283643,
            title = "紫罗兰永恒花园 剧场版",
            year = 2020,
            genres = "动画 / 剧情",
            sourceId = "s1",
            isMatched = true
        )
        val movieEditions = listOf(
            MediaFileEntity(
                id = "m1",
                sourceId = "s1",
                mediaItemId = violetMovie.id,
                remotePath = "/Movies/紫罗兰永恒花园 剧场版 (2020) [4K HDR].mkv",
                fileName = "紫罗兰永恒花园 剧场版 (2020) [4K HDR].mkv"
            ),
            MediaFileEntity(
                id = "m2",
                sourceId = "s1",
                mediaItemId = violetMovie.id,
                remotePath = "/Movies/紫罗兰永恒花园 剧场版 (2020) [4K简中].mp4",
                fileName = "紫罗兰永恒花园 剧场版 (2020) [4K简中].mp4"
            )
        )
        assertEquals(MediaType.ANIME, MediaCategoryClassifier.resolveCategory(violetMovie, movieEditions))
        assertFalse(MediaCategoryClassifier.isEpisodic(violetMovie, movieEditions))
    }

    @Test
    fun `camera clips screen recordings and tutorials resolve to OTHER`() {
        val parsedCam = MediaFilenameParser.parse("VID_20261201_213015.mp4", "Camera")
        assertEquals(
            MediaType.OTHER,
            MediaCategoryClassifier.inferPass1MediaType(parsedCam, "VID_20261201_213015.mp4", "Camera", "DCIM")
        )

        val screenRecItem = MediaItemEntity(
            id = "movie:rec1",
            mediaType = MediaType.MOVIE.name,
            title = "Screenrecorder-2026-12-01",
            sourceId = "s1",
            isMatched = false
        )
        assertEquals(MediaType.OTHER, MediaCategoryClassifier.resolveCategory(screenRecItem))
    }

    @Test
    fun `user manual override takes precedence over automatic anime detection`() {
        val overridden = MediaItemEntity(
            id = "pub:movie:999",
            mediaType = MediaType.MOVIE.name,
            tmdbId = -999,
            title = "铃芽之旅",
            genres = "动画 / 奇幻",
            sourceId = "s1",
            externalServerItemId = MediaCategoryClassifier.USER_OVERRIDE_TAG,
            isMatched = true
        )
        assertEquals(MediaType.MOVIE, MediaCategoryClassifier.resolveCategory(overridden))
    }
}
