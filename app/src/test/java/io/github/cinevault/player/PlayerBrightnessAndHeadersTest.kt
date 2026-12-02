package io.github.cinevault.player

import io.github.cinevault.player.data.model.AspectMode
import io.github.cinevault.player.player.PlayerActivity
import io.github.cinevault.player.player.computeExternalSurfaceSizePx
import io.github.cinevault.player.player.formatMpvHeaderFields
import org.junit.Assert.assertEquals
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
    }
}
