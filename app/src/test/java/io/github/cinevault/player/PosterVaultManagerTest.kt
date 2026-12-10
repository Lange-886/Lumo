package io.github.cinevault.player

import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.scraper.PosterVaultManager
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterVaultManagerTest {

    private fun fakeJpegBytes(): ByteArray {
        val bytes = ByteArray(1024)
        bytes[0] = 0xFF.toByte()
        bytes[1] = 0xD8.toByte()
        bytes[2] = 0xFF.toByte()
        bytes[3] = 0xE0.toByte()
        for (i in 4 until bytes.size) {
            bytes[i] = (i % 127).toByte()
        }
        return bytes
    }

    @Test
    fun `PosterVaultManager archives posters by title, retains after removal, and supports selective delete`() = runBlocking {
        val tempRoot = Files.createTempDirectory("lumo_poster_vault_test").toFile()
        try {
            val vaultDir = File(tempRoot, PosterVaultManager.VAULT_DIR_NAME)
            val srcPoster1 = File(tempRoot, "interstellar.jpg").apply { writeBytes(fakeJpegBytes()) }
            val srcPoster2 = File(tempRoot, "frieren.jpg").apply { writeBytes(fakeJpegBytes()) }

            val manager = PosterVaultManager(
                vaultRootDir = vaultDir,
                contentResolver = null,
                httpClient = OkHttpClient()
            )

            val movie = MediaItemEntity(
                id = "tmdb:movie:157336",
                mediaType = MediaType.MOVIE.name,
                tmdbId = 157336,
                title = "星际穿越",
                originalTitle = "Interstellar",
                year = 2014,
                rating = 9.4f,
                overview = "穿越虫洞寻找新家园",
                posterUrl = PosterVaultManager.fileToLocalUri(srcPoster1),
                sourceId = "src-1",
                isMatched = true
            )
            val anime = MediaItemEntity(
                id = "tmdb:series:209867",
                mediaType = MediaType.ANIME.name,
                tmdbId = 209867,
                title = "葬送的芙莉莲",
                originalTitle = "Sousou no Frieren",
                year = 2023,
                posterUrl = PosterVaultManager.fileToLocalUri(srcPoster2),
                sourceId = "src-1",
                isMatched = true
            )

            val res1 = manager.archiveItem(movie)
            val res2 = manager.archiveItem(anime)

            assertTrue(res1.vaultKey.startsWith("星际穿越_"))
            assertTrue(res2.vaultKey.startsWith("葬送的芙莉莲_"))
            assertNotNull(res1.localPosterUri)
            assertTrue(manager.isVaultUri(res1.localPosterUri))
            assertEquals(res1.vaultKey, PosterVaultManager.extractVaultKeyFromUri(res1.localPosterUri))

            // Even if original source file disappears (e.g. USB unplugged), vault copy persists
            srcPoster1.delete()
            val foundByZh = manager.findByTitle("星际穿越")
            assertNotNull(foundByZh)
            assertEquals(2014, foundByZh?.metadata?.year)
            assertEquals("穿越虫洞寻找新家园", foundByZh?.metadata?.overview)
            assertNotNull(foundByZh?.posterUri)

            // Also matches by original English title
            val foundByEn = manager.findByTitle("Interstellar")
            assertNotNull(foundByEn)
            assertEquals(res1.vaultKey, foundByEn?.vaultKey)

            // Simulate movie removed from active library while anime stays active
            val records = manager.listVaultRecords(activeItems = listOf(anime))
            assertEquals(2, records.size)
            val movieRec = records.first { it.vaultKey == res1.vaultKey }
            val animeRec = records.first { it.vaultKey == res2.vaultKey }
            assertFalse(movieRec.isInActiveLibrary)
            assertTrue(animeRec.isInActiveLibrary)

            // User explicitly deletes only the removed movie's poster
            val freed = manager.deleteVaultEntries(listOf(res1.vaultKey))
            assertTrue(freed > 1000L)
            assertNull(manager.findByTitle("星际穿越"))
            assertNotNull(manager.findByTitle("葬送的芙莉莲"))

            val afterDelete = manager.listVaultRecords(activeItems = listOf(anime))
            assertEquals(1, afterDelete.size)
            assertEquals(res2.vaultKey, afterDelete.single().vaultKey)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `PosterVaultManager buildTitleVaultKey sanitizes illegal characters cleanly`() {
        val key = PosterVaultManager.buildTitleVaultKey("蜘蛛侠：纵横宇宙 / Spider-Man: Across?")
        assertFalse(key.contains('/'))
        assertFalse(key.contains(':'))
        assertFalse(key.contains('?'))
        assertTrue(key.startsWith("蜘蛛侠：纵横宇宙"))
    }
}
