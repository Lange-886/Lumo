package io.github.cinevault.player

import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.PlaybackProgressEntity
import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.data.model.HomeSectionId
import io.github.cinevault.player.data.model.SubtitleStyleConfig
import io.github.cinevault.player.data.scraper.isLumaSampleGridBlackOrFlat
import io.github.cinevault.player.data.scraper.sanitizeStillUrl
import io.github.cinevault.player.player.PlayerActivity
import io.github.cinevault.player.player.computeExternalSubtitleBottomMarginPx
import io.github.cinevault.player.player.computeExternalSubtitleFontPx
import io.github.cinevault.player.player.computeExternalSurfaceSizePx
import io.github.cinevault.player.player.computeMpvSubPos
import io.github.cinevault.player.player.computeMpvSubScale
import io.github.cinevault.player.player.computeMpvVideoZoom
import io.github.cinevault.player.player.formatMpvHeaderFields
import io.github.cinevault.player.ui.screens.library.isMediaItemWatched
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBrightnessAndHeadersTest {

    @Test
    fun `normalizeSystemBrightness handles standard 0_255 range and caps peak jump`() {
        assertEquals(0.04f, PlayerActivity.normalizeSystemBrightness(0), 0.0001f)
        assertEquals(0.04f, PlayerActivity.normalizeSystemBrightness(-5), 0.0001f)
        assertEquals(110f / 255f, PlayerActivity.normalizeSystemBrightness(110), 0.0005f)
        assertEquals(128f / 255f, PlayerActivity.normalizeSystemBrightness(128), 0.0005f)
        // Full 255 system brightness is capped at 0.85f so first gesture touch never locks at 100%
        assertEquals(0.85f, PlayerActivity.normalizeSystemBrightness(255), 0.0001f)
    }

    @Test
    fun `normalizeSystemBrightness handles OEM 2047 4095 and 16383 brightness ranges`() {
        // 0..2047 range (values > 255 and <= 2047)
        val mid2047 = PlayerActivity.normalizeSystemBrightness(1024)
        assertEquals(1024f / 2047f, mid2047, 0.0005f)
        assertEquals(0.85f, PlayerActivity.normalizeSystemBrightness(2047), 0.0001f)

        // 0..4095 range (values > 2047 and <= 4095)
        val mid4095 = PlayerActivity.normalizeSystemBrightness(2048)
        assertEquals(2048f / 4095f, mid4095, 0.0005f)
        assertEquals(0.85f, PlayerActivity.normalizeSystemBrightness(4095), 0.0001f)

        // 0..16383 range (values > 4095)
        val mid16383 = PlayerActivity.normalizeSystemBrightness(8192)
        assertEquals(8192f / 16383f, mid16383, 0.0005f)
        assertEquals(0.85f, PlayerActivity.normalizeSystemBrightness(16383), 0.0001f)
        assertEquals(0.85f, PlayerActivity.normalizeSystemBrightness(32768), 0.0001f)
    }

    @Test
    fun `formatMpvHeaderFields strips User-Agent and Referer case-insensitively`() {
        assertEquals("", formatMpvHeaderFields(emptyMap()))
        val onlyUaAndRef = linkedMapOf(
            "user-agent" to "Mozilla/5.0 QuarkPC",
            "REFERER" to "https://pan.quark.cn/"
        )
        assertEquals("", formatMpvHeaderFields(onlyUaAndRef))
    }

    @Test
    fun `formatMpvHeaderFields encodes cookies semicolons commas and UTF8 with mpv byte-length prefix`() {
        val headers = linkedMapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
            "Referer" to "https://pan.quark.cn/",
            "Cookie" to "__pus=abc123; kps=xyz,def; Expires=Tue, 02 Dec 2026 12:00:00 GMT",
            "Authorization" to "Bearer tok_999"
        )
        val formatted = formatMpvHeaderFields(headers)
        val expected =
            "%72%Cookie: __pus=abc123; kps=xyz,def; Expires=Tue, 02 Dec 2026 12:00:00 GMT" +
                "%29%Authorization: Bearer tok_999"
        assertEquals(expected, formatted)

        // Verify UTF-8 byte length (not UTF-16 char count) is used for non-ASCII header values
        val utf8Headers = linkedMapOf("X-Device-Name" to "夸克TV")
        assertEquals("%23%X-Device-Name: 夸克TV", formatMpvHeaderFields(utf8Headers))
    }

    @Test
    fun `computeExternalSurfaceSizePx fits 4K external monitor across aspect modes`() {
        // 2.40:1 cinema scope video inside 3840x2160 16:9 4K monitor -> letterboxed 3840x1600
        val (fitW, fitH) = computeExternalSurfaceSizePx(3840, 2160, 3840, 1600, AspectMode.FIT)
        assertEquals(3840, fitW)
        assertEquals(1600, fitH)

        // FILL stretches to full 3840x2160
        val (fillW, fillH) = computeExternalSurfaceSizePx(3840, 2160, 3840, 1600, AspectMode.FILL)
        assertEquals(3840, fillW)
        assertEquals(2160, fillH)

        // ZOOM crops width beyond 3840 while matching 2160 height
        val (zoomW, zoomH) = computeExternalSurfaceSizePx(3840, 2160, 3840, 1600, AspectMode.ZOOM)
        assertTrue(zoomW > 3840)
        assertEquals(2160, zoomH)

        // 4:3 pillarboxed inside 3840x2160 -> 2880x2160
        val (r43W, r43H) = computeExternalSurfaceSizePx(3840, 2160, 1920, 1080, AspectMode.RATIO_4_3)
        assertEquals(2880, r43W)
        assertEquals(2160, r43H)

        // Video scale 0.75 shrinks Media3 surface cleanly, 1.25 enlarges cleanly, clamped to [0.50, 1.50]
        val (smallW, smallH) = computeExternalSurfaceSizePx(3840, 2160, 3840, 1600, AspectMode.FIT, videoScale = 0.75f)
        assertEquals(2880, smallW)
        assertEquals(1200, smallH)

        val (bigW, bigH) = computeExternalSurfaceSizePx(3840, 2160, 3840, 1600, AspectMode.FIT, videoScale = 1.25f)
        assertEquals(4800, bigW)
        assertEquals(2000, bigH)

        // libmpv keeps full-screen SurfaceView so GPU video-zoom + margins subtitles never double-scale or clip
        val (mpvW, mpvH) = computeExternalSurfaceSizePx(
            containerW = 3840,
            containerH = 2160,
            videoW = 3840,
            videoH = 1600,
            aspectMode = AspectMode.RATIO_4_3,
            videoScale = 0.70f,
            isMpvEngine = true
        )
        assertEquals(3840, mpvW)
        assertEquals(2160, mpvH)
    }

    @Test
    fun `AppSettings isolates normal_mirror and external display profiles cleanly`() {
        val base = AppSettings()
        val updatedNormal = base.withDisplayProfile(
            isExternalOutput = false,
            aspectMode = AspectMode.RATIO_21_9,
            videoScale = 0.85f,
            subtitleStyle = SubtitleStyleConfig(fontSizeSp = 18f, bottomPaddingDp = 12f)
        )
        val updatedBoth = updatedNormal.withDisplayProfile(
            isExternalOutput = true,
            aspectMode = AspectMode.FIT,
            videoScale = 1.15f,
            subtitleStyle = SubtitleStyleConfig(fontSizeSp = 44f, bottomPaddingDp = 160f)
        )

        assertEquals(AspectMode.RATIO_21_9, updatedBoth.effectiveAspectMode(false))
        assertEquals(0.85f, updatedBoth.effectiveVideoScale(false), 0.001f)
        assertEquals(18f, updatedBoth.effectiveSubtitleStyle(false).fontSizeSp, 0.001f)
        assertEquals(12f, updatedBoth.effectiveSubtitleStyle(false).bottomPaddingDp, 0.001f)

        assertEquals(AspectMode.FIT, updatedBoth.effectiveAspectMode(true))
        assertEquals(1.15f, updatedBoth.effectiveVideoScale(true), 0.001f)
        assertEquals(44f, updatedBoth.effectiveSubtitleStyle(true).fontSizeSp, 0.001f)
        assertEquals(160f, updatedBoth.effectiveSubtitleStyle(true).bottomPaddingDp, 0.001f)

        // Clamping out-of-range scales to 0.50..1.50
        val clamped = base.withDisplayProfile(isExternalOutput = true, videoScale = 3.0f)
        assertEquals(1.50f, clamped.effectiveVideoScale(true), 0.001f)
        val clampedLow = base.withDisplayProfile(isExternalOutput = false, videoScale = 0.10f)
        assertEquals(0.50f, clampedLow.effectiveVideoScale(false), 0.001f)
    }

    @Test
    fun `external display subtitle sizing and 0_100 vertical margin scale proportionally`() {
        val px1080 = computeExternalSubtitleFontPx(fontSizeSp = 24f, containerHeightPx = 1080)
        val px4k = computeExternalSubtitleFontPx(fontSizeSp = 24f, containerHeightPx = 2160)
        assertEquals(px1080 * 2f, px4k, 0.5f)
        assertTrue(computeExternalSubtitleFontPx(72f, 1080) > computeExternalSubtitleFontPx(8f, 1080) * 6f)

        assertEquals(0, computeExternalSubtitleBottomMarginPx(0f, containerHeightPx = 1080, subtitleHeightPx = 80))
        assertEquals(500, computeExternalSubtitleBottomMarginPx(100f, containerHeightPx = 1080, subtitleHeightPx = 80))
        assertEquals(1000, computeExternalSubtitleBottomMarginPx(200f, containerHeightPx = 1080, subtitleHeightPx = 80))
    }

    @Test
    fun `mpv zoom sub-scale and sub-pos cover widened freedom ranges`() {
        assertEquals(0.0, computeMpvVideoZoom(AspectMode.FIT, 1.0f), 0.0001)
        assertEquals(-1.0, computeMpvVideoZoom(AspectMode.FIT, 0.50f), 0.0001)
        assertTrue(computeMpvVideoZoom(AspectMode.FIT, 1.50f) > 0.58)
        assertTrue(computeMpvVideoZoom(AspectMode.ORIGINAL, 1.0f) < 0.0)

        assertEquals(1.0, computeMpvSubScale(20f), 0.001)
        assertEquals(0.4, computeMpvSubScale(8f), 0.001)
        assertEquals(3.6, computeMpvSubScale(72f), 0.001)

        assertEquals(100, computeMpvSubPos(0f))
        assertEquals(50, computeMpvSubPos(100f))
        assertEquals(0, computeMpvSubPos(200f))
    }

    @Test
    fun `sanitizeStillUrl invalidates legacy black frame caches and keeps v2 and remote URLs`() {
        assertNull(sanitizeStillUrl(null))
        assertNull(sanitizeStillUrl("   "))
        assertNull(sanitizeStillUrl("file:///data/user/0/io.github.cinevault.player.debug/cache/video_thumbs/frame_abc123.jpg"))
        assertNull(sanitizeStillUrl("file:///data/user/0/io.github.cinevault.player.debug/cache/video_thumbs/cover_abc123.jpg"))

        val v2 = "file:///data/user/0/io.github.cinevault.player.debug/cache/video_thumbs/frame_v2_abc123.jpg"
        assertEquals(v2, sanitizeStillUrl(v2))
        val remote = "https://image.tmdb.org/t/p/w780/still.jpg"
        assertEquals(remote, sanitizeStillUrl(remote))
    }

    @Test
    fun `isLumaSampleGridBlackOrFlat rejects pure black and flat frames and accepts real scenes`() {
        assertTrue(isLumaSampleGridBlackOrFlat(emptyList()))
        assertTrue(isLumaSampleGridBlackOrFlat(List(24) { 2.0 }))
        assertTrue(isLumaSampleGridBlackOrFlat(List(24) { 25.0 })) // flat dark gray
        assertTrue(isLumaSampleGridBlackOrFlat(List(24) { 250.0 })) // flat pure white flash
        assertFalse(isLumaSampleGridBlackOrFlat(listOf(22.0, 48.0, 95.0, 140.0, 180.0, 64.0)))
    }

    @Test
    fun `AppSettings home section visibility ordering and watched classification work accurately`() {
        val def = AppSettings()
        assertEquals(HomeSectionId.entries, def.resolvedHomeSections())
        assertTrue(def.isHomeSectionVisible(HomeSectionId.WATCHED))
        assertTrue(def.isHomeSectionVisible(HomeSectionId.UNWATCHED))

        val hidden = def.withHomeSectionVisibility(HomeSectionId.OTHER, false)
        assertFalse(hidden.isHomeSectionVisible(HomeSectionId.OTHER))
        assertTrue(hidden.isHomeSectionVisible(HomeSectionId.MOVIES))

        val moved = hidden.withMovedHomeSection(HomeSectionId.ANIME, -2)
        assertEquals(HomeSectionId.ANIME, moved.resolvedHomeSections()[1])

        val dragReordered = hidden.withVisibleHomeSectionsOrder(
            listOf(
                HomeSectionId.ANIME,
                HomeSectionId.CONTINUE_WATCHING,
                HomeSectionId.MOVIES,
                HomeSectionId.SERIES,
                HomeSectionId.WATCHED,
                HomeSectionId.UNWATCHED
            )
        )
        assertEquals(HomeSectionId.ANIME, dragReordered.resolvedHomeSections().first())
        assertFalse(dragReordered.isHomeSectionVisible(HomeSectionId.OTHER))
        val reAdded = dragReordered.withHomeSectionVisibility(HomeSectionId.OTHER, true)
        assertTrue(reAdded.isHomeSectionVisible(HomeSectionId.OTHER))
        assertEquals(HomeSectionId.OTHER, reAdded.resolvedHomeSections().last())

        val reset = moved.withResetHomeSections()
        assertEquals(HomeSectionId.entries, reset.resolvedHomeSections())
        assertTrue(reset.isHomeSectionVisible(HomeSectionId.OTHER))

        val ep1 = MediaFileEntity(
            id = "f1", sourceId = "s1", mediaItemId = "m1", remotePath = "/ep1.mkv",
            fileName = "ep1.mkv", parentFolder = "/", fileSize = 500_000_000L, seasonNumber = 1, episodeNumber = 1
        )
        val ep2 = MediaFileEntity(
            id = "f2", sourceId = "s1", mediaItemId = "m1", remotePath = "/ep2.mkv",
            fileName = "ep2.mkv", parentFolder = "/", fileSize = 500_000_000L, seasonNumber = 1, episodeNumber = 2
        )
        val sp = MediaFileEntity(
            id = "f0", sourceId = "s1", mediaItemId = "m1", remotePath = "/ncop.mkv",
            fileName = "ncop.mkv", parentFolder = "/", fileSize = 50_000_000L, seasonNumber = 0, episodeNumber = 1
        )
        val p1 = PlaybackProgressEntity(fileId = "f1", mediaItemId = "m1", positionMs = 1000L, durationMs = 1000L, isWatched = true)
        val p2 = PlaybackProgressEntity(fileId = "f2", mediaItemId = "m1", positionMs = 1000L, durationMs = 1000L, isWatched = true)

        assertFalse(isMediaItemWatched(listOf(ep1, ep2, sp), mapOf("f1" to p1)))
        // Watching all main episodes marks series watched even when Season 0 bonus is unwatched
        assertTrue(isMediaItemWatched(listOf(ep1, ep2, sp), mapOf("f1" to p1, "f2" to p2)))
    }

    @Test
    fun `AppSettings detects TMDB personal key and custom proxy mirror access cleanly`() {
        val def = AppSettings()
        assertFalse(def.hasCustomTmdbMirror)
        assertFalse(def.hasTmdbAccess)

        val withKey = def.copy(tmdbApiKey = "abc123key")
        assertFalse(withKey.hasCustomTmdbMirror)
        assertTrue(withKey.hasTmdbAccess)

        val withProxyOnly = def.copy(tmdbApiBaseUrl = "https://tmdb.example.com/3")
        assertTrue(withProxyOnly.hasCustomTmdbMirror)
        assertTrue(withProxyOnly.hasTmdbAccess)
    }

    @Test
    fun `AppSettings withHomeConfig commits visible order hidden sections and sort mode atomically`() {
        val updated = AppSettings().withHomeConfig(
            visibleOrdered = listOf(HomeSectionId.SERIES, HomeSectionId.ANIME, HomeSectionId.MOVIES),
            hiddenOrdered = listOf(HomeSectionId.OTHER, HomeSectionId.WATCHED),
            sortModeName = "RATING_DESC"
        )
        assertEquals("RATING_DESC", updated.homeSortMode)
        assertEquals(
            listOf(HomeSectionId.SERIES, HomeSectionId.ANIME, HomeSectionId.MOVIES),
            updated.resolvedHomeSections().filter { updated.isHomeSectionVisible(it) }
        )
        assertFalse(updated.isHomeSectionVisible(HomeSectionId.OTHER))
        assertFalse(updated.isHomeSectionVisible(HomeSectionId.WATCHED))
        assertFalse(updated.isHomeSectionVisible(HomeSectionId.CONTINUE_WATCHING))
        assertFalse(updated.isHomeSectionVisible(HomeSectionId.UNWATCHED))
        assertEquals(HomeSectionId.entries.size, updated.resolvedHomeSections().size)
    }
}
