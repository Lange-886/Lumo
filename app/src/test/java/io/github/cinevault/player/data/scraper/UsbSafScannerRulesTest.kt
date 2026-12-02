package io.github.cinevault.player.data.scraper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbSafScannerRulesTest {

    @Test
    fun `skips USB FAT32 exFAT Windows macOS and Android sandbox junk folders`() {
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "\$RECYCLE.BIN"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "System Volume Information"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "LOST.DIR"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "FOUND.000"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "found.012"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", ".Trashes"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", ".Spotlight-V100"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "@eaDir"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "#recycle"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/", "thumbnails"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/Android", "data"))
        assertTrue(MediaScannerAndScraper.shouldSkipDirectory("/Android", "obb"))
    }

    @Test
    fun `keeps real movie series camera and Android media folders`() {
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/", "电影"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/", "电视剧"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/", "Movies"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/", "DCIM"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/", "Download"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/Android", "media"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/绝命毒师", "Season 01"))
        assertFalse(MediaScannerAndScraper.shouldSkipDirectory("/Movies", "data")) // non-Android "data" folder is kept
    }

    @Test
    fun `formats USB OTG and internal SAF display names cleanly`() {
        assertEquals(
            "外接U盘 (0AD2-3DA1)",
            MediaScannerAndScraper.formatSafTreeDisplayName("0AD2-3DA1:", "0AD2-3DA1")
        )
        assertEquals(
            "电影 (0AD2-3DA1)",
            MediaScannerAndScraper.formatSafTreeDisplayName("0AD2-3DA1:电影", "电影")
        )
        assertEquals(
            "内部存储",
            MediaScannerAndScraper.formatSafTreeDisplayName("primary:", null)
        )
        assertEquals(
            "Movies",
            MediaScannerAndScraper.formatSafTreeDisplayName("primary:Movies", "Movies")
        )
        assertEquals(
            "外接U盘 (0AD2-3DA1)",
            MediaScannerAndScraper.formatSafTreeDisplayName(null, "0AD2-3DA1")
        )
    }
}
