package io.github.cinevault.player.data.proxy

import io.github.cinevault.player.data.model.AppSettings
import io.github.cinevault.player.data.model.EnginePreference
import io.github.cinevault.player.data.sync.BackupItemPrefEntry
import io.github.cinevault.player.data.sync.BackupProgressEntry
import io.github.cinevault.player.data.sync.LumoBackupPayload
import io.github.cinevault.player.data.sync.SyncMergeLogic
import io.github.cinevault.player.data.sync.SyncProgressRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import io.github.cinevault.player.data.vfs.ExternalSubtitleRef
import io.github.cinevault.player.data.vfs.PlayableTarget
import io.github.cinevault.player.data.vfs.SeekableStream
import io.github.cinevault.player.player.ActiveEngineType
import io.github.cinevault.player.player.SmartEngineRouter
import java.net.HttpURLConnection
import java.net.URL
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ProxyAndSyncAndRouterTest {

    private lateinit var proxy: LocalStreamProxyServer
    private lateinit var syntheticBytes: ByteArray

    @Before
    fun setUp() {
        proxy = LocalStreamProxyServer(chunkSizeBytes = 4096, maxCacheBytes = 64 * 1024)
        syntheticBytes = ByteArray(25_000) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
    }

    @After
    fun tearDown() {
        proxy.stop()
    }

    private fun byteArrayStream(data: ByteArray): SeekableStream = object : SeekableStream {
        override val size: Long = data.size.toLong()
        override val contentType: String = "video/x-matroska"
        override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
            if (offset >= size) return -1
            val n = minOf(length.toLong(), size - offset).toInt()
            System.arraycopy(data, offset.toInt(), buffer, bufferOffset, n)
            return n
        }
        override fun close() = Unit
    }

    @Test
    fun `proxy serves full 200 and cross-chunk 206 partial content accurately`() {
        val urlStr = proxy.registerStream { byteArrayStream(syntheticBytes) }

        // 1. HEAD request
        val headConn = (URL(urlStr).openConnection() as HttpURLConnection).apply { requestMethod = "HEAD" }
        assertEquals(200, headConn.responseCode)
        assertEquals("bytes", headConn.getHeaderField("Accept-Ranges"))
        assertEquals(syntheticBytes.size.toString(), headConn.getHeaderField("Content-Length"))
        headConn.disconnect()

        // 2. Partial Range crossing 4096-byte chunk boundaries (bytes 3000..9500)
        val rangeConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=3000-9500")
        }
        assertEquals(206, rangeConn.responseCode)
        assertEquals("bytes 3000-9500/${syntheticBytes.size}", rangeConn.getHeaderField("Content-Range"))
        val slice = rangeConn.inputStream.readBytes()
        assertArrayEquals(syntheticBytes.copyOfRange(3000, 9501), slice)
        rangeConn.disconnect()

        // 3. Invalid range -> 416
        val badConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=99999-100050")
        }
        assertEquals(416, badConn.responseCode)
        badConn.disconnect()

        // 4. Abrupt client disconnect mid-stream (simulates libmpv seek aborting old TCP stream)
        val abruptConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=0-24999")
        }
        assertEquals(206, abruptConn.responseCode)
        abruptConn.inputStream.read() // read 1 byte then abruptly close
        abruptConn.disconnect()

        // Proxy must remain healthy after abrupt disconnect
        val followUpConn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=100-199")
        }
        assertEquals(206, followUpConn.responseCode)
        assertArrayEquals(syntheticBytes.copyOfRange(100, 200), followUpConn.inputStream.readBytes())
        followUpConn.disconnect()
    }

    @Test
    fun `webdav sync merge resolves conflicts by latest timestamp`() {
        val local = listOf(
            SyncProgressRecord("f1", "m1", 10_000L, 100_000L, false, updatedAt = 1000L),
            SyncProgressRecord("f2", "m2", 50_000L, 100_000L, false, updatedAt = 3000L)
        )
        val remote = listOf(
            SyncProgressRecord("f1", "m1", 80_000L, 100_000L, false, updatedAt = 2000L),
            SyncProgressRecord("f2", "m2", 20_000L, 100_000L, false, updatedAt = 1500L),
            SyncProgressRecord("f3", "m3", 99_000L, 100_000L, true, updatedAt = 2500L)
        )
        val merged = SyncMergeLogic.mergeProgress(local, remote).associateBy { it.fileId }
        assertEquals(3, merged.size)
        assertEquals(80_000L, merged["f1"]?.positionMs) // remote newer
        assertEquals(50_000L, merged["f2"]?.positionMs) // local newer
        assertEquals(true, merged["f3"]?.isWatched) // added from remote
    }

    @Test
    fun `smart engine router picks media3 for MP4 and MKV with ASS, mpv for RMVB, and honors explicit preferences`() {
        val mp4Target = PlayableTarget(url = "https://example.com/movie.mp4", title = "movie.mp4")
        assertEquals(ActiveEngineType.MEDIA3, SmartEngineRouter.chooseEngine(EnginePreference.AUTO, mp4Target, "movie.mp4"))

        val rmvbTarget = PlayableTarget(url = "http://127.0.0.1/stream/1", title = "old.rmvb")
        assertEquals(ActiveEngineType.MPV, SmartEngineRouter.chooseEngine(EnginePreference.AUTO, rmvbTarget, "old.rmvb"))

        val assTarget = PlayableTarget(
            url = "https://example.com/anime.mkv",
            title = "anime.mkv",
            subtitles = listOf(ExternalSubtitleRef("anime.chs.ass", "http://127.0.0.1/sub", "text/x-ssa"))
        )
        // Media3 now natively supports libass ASS/SSA rendering, so AUTO routes standard MKV + ASS to Media3
        assertEquals(ActiveEngineType.MEDIA3, SmartEngineRouter.chooseEngine(EnginePreference.AUTO, assTarget, "anime.mkv"))
        // Explicit user preference always overrides AUTO cleanly for both engines
        assertEquals(ActiveEngineType.MPV, SmartEngineRouter.chooseEngine(EnginePreference.MPV, assTarget, "anime.mkv"))
        assertEquals(ActiveEngineType.MEDIA3, SmartEngineRouter.chooseEngine(EnginePreference.MEDIA3, rmvbTarget, "old.rmvb"))
    }

    @Test
    fun `backup payload serializes and deserializes settings progress and preferences losslessly`() {
        val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val payload = LumoBackupPayload(
            schemaVersion = 1,
            appVersionName = "2.5.0",
            appVersionCode = 7,
            exportedAt = 1796050000000L,
            settings = AppSettings(fastForwardSec = 15, darkThemeMode = "DARK", networkBufferSec = 30),
            progress = listOf(
                BackupProgressEntry(
                    fileId = "file:1",
                    mediaItemId = "movie:1",
                    fileName = "Violet.mkv",
                    mediaTitle = "紫罗兰永恒花园 剧场版",
                    positionMs = 123_456L,
                    durationMs = 8_400_000L,
                    isWatched = false,
                    updatedAt = 1796050000000L
                )
            ),
            itemPreferences = listOf(
                BackupItemPrefEntry(itemId = "movie:1", title = "紫罗兰永恒花园 剧场版", mediaType = "MOVIE", isFavorite = true, skipIntroSec = 90)
            )
        )
        val encoded = codec.encodeToString(payload)
        val decoded = codec.decodeFromString<LumoBackupPayload>(encoded)
        assertEquals(15, decoded.settings.fastForwardSec)
        assertEquals("DARK", decoded.settings.darkThemeMode)
        assertEquals(30, decoded.settings.networkBufferSec)
        assertEquals(1, decoded.progress.size)
        assertEquals(123_456L, decoded.progress.first().positionMs)
        assertEquals("Violet.mkv", decoded.progress.first().fileName)
        assertEquals(true, decoded.itemPreferences.first().isFavorite)
        assertEquals(90, decoded.itemPreferences.first().skipIntroSec)
    }
}
