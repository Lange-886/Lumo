package io.github.cinevault.player

import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.vfs.AliyunDriveVfsProvider
import io.github.cinevault.player.data.vfs.BaiduNetdiskVfsProvider
import io.github.cinevault.player.data.vfs.CloudRateLimiter
import io.github.cinevault.player.data.vfs.Pan115VfsProvider
import io.github.cinevault.player.data.vfs.QuarkCloudVfsProvider
import io.github.cinevault.player.ui.components.buildFocusQrCardJs
import io.github.cinevault.player.ui.components.buildSetZoomJs
import io.github.cinevault.player.ui.components.has115AuthCookie
import io.github.cinevault.player.ui.components.hasBaiduAuthCookie
import io.github.cinevault.player.ui.components.hasBaiduFullSessionCookie
import io.github.cinevault.player.ui.components.hasQuarkAuthCookie
import io.github.cinevault.player.ui.components.hasQuarkFullSessionCookie
import io.github.cinevault.player.ui.components.mergeRawCookieStrings
import io.github.cinevault.player.ui.screens.sources.DirectCloudBrand
import io.github.cinevault.player.ui.screens.sources.appendEncodedWebDavSubpath
import io.github.cinevault.player.ui.screens.sources.buildAdditionalCloudFolderConfig
import io.github.cinevault.player.ui.screens.sources.buildAdditionalFolderSourceName
import io.github.cinevault.player.ui.screens.sources.buildCloudRootBrowsingConfig
import io.github.cinevault.player.ui.screens.sources.extractMountedCloudFolderKeys
import io.github.cinevault.player.ui.screens.sources.findReusableCloudConfig
import io.github.cinevault.player.ui.screens.sources.formatMountedCloudFolderDisplay
import java.net.URI
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudDriveProvidersTest {

    @Test
    fun `Quark sort response parses directories and video files with cloudid extraUri`() {
        val rawJson = """
            {
              "status": 200,
              "code": 0,
              "message": "ok",
              "metadata": { "_total": 3 },
              "data": {
                "list": [
                  {
                    "fid": "dir_violet_001",
                    "file_name": "紫罗兰永恒花园",
                    "dir": true,
                    "file": false,
                    "size": 0,
                    "updated_at": 1715000000000
                  },
                  {
                    "fid": "vid_ep01_abcdef",
                    "file_name": "Violet.Evergarden.S01E01.2160p.mkv",
                    "dir": false,
                    "file": true,
                    "size": 4831838208,
                    "updated_at": 1715000123000
                  },
                  {
                    "fid": "sub_ep01_zh",
                    "file_name": "Violet.Evergarden.S01E01.2160p.zh.ass",
                    "dir": false,
                    "file": true,
                    "size": 128400,
                    "updated_at": 1715000125
                  }
                ]
              }
            }
        """.trimIndent()

        val page = QuarkCloudVfsProvider.parseSortResponse(rawJson, "/番剧")
        assertEquals(3, page.total)
        assertEquals(3, page.items.size)
        assertEquals("dir_violet_001", page.directoryIdsByPath["/番剧/紫罗兰永恒花园"])

        val folder = page.items[0]
        assertTrue(folder.isDirectory)
        assertEquals("紫罗兰永恒花园", folder.name)
        assertEquals("/番剧/紫罗兰永恒花园", folder.path)
        assertEquals("cloudid:dir_violet_001", folder.extraUri)

        val video = page.items[1]
        assertFalse(video.isDirectory)
        assertEquals("/番剧/Violet.Evergarden.S01E01.2160p.mkv", video.path)
        assertEquals(4831838208L, video.size)
        assertEquals("video/x-matroska", video.mimeType)
        assertEquals("cloudid:vid_ep01_abcdef", video.extraUri)

        val sub = page.items[2]
        assertEquals(1715000125000L, sub.modifiedAt)
        assertEquals("vid_ep01_abcdef", QuarkCloudVfsProvider.extractFidFromCloudId("cloudid:vid_ep01_abcdef"))
        assertEquals("sub_ep01_zh", QuarkCloudVfsProvider.extractFidFromCloudId("cloudid:sub_ep01_zh/Violet.Evergarden.S01E01.2160p.zh.ass"))
    }

    @Test
    fun `Quark download response injects Cookie Referer User-Agent headers and merges refreshed puus`() {
        val mergedCookie = QuarkCloudVfsProvider.mergeCookieHeader(
            baseCookie = "__pus=init_pus; __puus=old_puus; kps=abc",
            setCookies = listOf("__puus=fresh_puus_token; Path=/; HttpOnly", "empty_key=deleted; Path=/")
        )
        assertEquals("__pus=init_pus; __puus=fresh_puus_token; kps=abc", mergedCookie)

        val downloadJson = """
            {
              "status": 200,
              "code": 0,
              "data": [
                {
                  "fid": "vid_ep01_abcdef",
                  "file_name": "流浪地球2.4K.mkv",
                  "download_url": "https://dl-pc-zb.quark.cn/stream/wandering_earth_2.mkv?auth_key=xyz"
                }
              ]
            }
        """.trimIndent()

        val ua = "CustomDesktopUA/1.0"
        val target = QuarkCloudVfsProvider.parseDownloadResponse(
            bodyJson = downloadJson,
            cookie = mergedCookie,
            userAgent = ua,
            fileName = "流浪地球2.4K.mkv"
        )
        assertNotNull(target)
        assertEquals("https://dl-pc-zb.quark.cn/stream/wandering_earth_2.mkv?auth_key=xyz", target!!.url)
        assertEquals(mergedCookie, target.headers["Cookie"])
        assertEquals("https://pan.quark.cn/", target.headers["Referer"])
        assertEquals(ua, target.headers["User-Agent"])
        assertEquals("video/x-matroska", target.mimeType)
    }

    @Test
    fun `Pan115 files response distinguishes cid-only folder from fid+pc file and handles natsort errNo`() {
        val natsortErrorJson = """
            {"state":false,"error":"请使用自然排序接口","errNo":20130827,"count":0}
        """.trimIndent()
        val errPage = Pan115VfsProvider.parseFilesResponse(natsortErrorJson, "/")
        assertFalse(errPage.state)
        assertEquals(20130827, errPage.errNo)

        val filesJson = """
            {
              "state": true,
              "count": 2,
              "data": [
                {
                  "cid": "288990011",
                  "aid": 1,
                  "pid": "0",
                  "n": "4K蓝光原盘",
                  "te": "1716000000"
                },
                {
                  "fid": "990011223344",
                  "cid": "288990011",
                  "n": "Interstellar.2014.2160p.UHD.mkv",
                  "pc": "ey8pickcode777",
                  "s": "32212254720",
                  "te": "1716000500"
                }
              ]
            }
        """.trimIndent()

        val page = Pan115VfsProvider.parseFilesResponse(filesJson, "/影视")
        assertTrue(page.state)
        assertEquals(2, page.items.size)
        assertEquals("288990011", page.directoryIdsByPath["/影视/4K蓝光原盘"])

        val folder = page.items[0]
        assertTrue(folder.isDirectory)
        assertEquals("4K蓝光原盘", folder.name)
        assertEquals("/影视/4K蓝光原盘", folder.path)
        assertEquals("cloudid:288990011", folder.extraUri)

        val file = page.items[1]
        assertFalse(file.isDirectory)
        assertEquals("Interstellar.2014.2160p.UHD.mkv", file.name)
        assertEquals("/影视/Interstellar.2014.2160p.UHD.mkv", file.path)
        assertEquals(32212254720L, file.size)
        assertEquals("cloudid:ey8pickcode777|990011223344", file.extraUri)
        assertEquals("ey8pickcode777" to "990011223344", Pan115VfsProvider.parseCloudId(file.extraUri!!))
    }

    @Test
    fun `Pan115 download and video fallback responses resolve highest quality URL with 115 headers`() {
        val cookie = "UID=1001_A1; CID=abcdef; SEID=xyz987"
        val dlJson = """
            {
              "state": true,
              "file_name": "Interstellar.mkv",
              "file_url": "https://cdnfhnfile.115.com/654321/Interstellar.mkv?t=1716009999&k=abc"
            }
        """.trimIndent()
        val dlTarget = Pan115VfsProvider.parseDownloadOrVideoResponse(dlJson, cookie, fileName = "Interstellar.mkv")
        assertNotNull(dlTarget)
        assertEquals("https://cdnfhnfile.115.com/654321/Interstellar.mkv?t=1716009999&k=abc", dlTarget!!.url)
        assertEquals(cookie, dlTarget.headers["Cookie"])
        assertEquals("https://115.com/", dlTarget.headers["Referer"])

        val videoPlayJson = """
            {
              "state": true,
              "video_url": [
                {"title": "高清", "height": 1080, "url": "https://v.115.com/play/1080p.m3u8"},
                {"title": "4K原画", "height": 2160, "url": "https://v.115.com/play/2160p.m3u8"}
              ]
            }
        """.trimIndent()
        val videoTarget = Pan115VfsProvider.parseDownloadOrVideoResponse(videoPlayJson, cookie, fileName = "Interstellar.mkv")
        assertNotNull(videoTarget)
        assertEquals("https://v.115.com/play/2160p.m3u8", videoTarget!!.url)
        assertEquals("application/x-mpegURL", videoTarget.mimeType)
    }

    @Test
    fun `Aliyun file list, download and live transcoding preview responses parse accurately`() {
        val listJson = """
            {
              "items": [
                {
                  "drive_id": "drive_res_88",
                  "file_id": "folder_dune_01",
                  "name": "沙丘2",
                  "type": "folder",
                  "updated_at": "2024-06-01T10:20:30.000Z"
                },
                {
                  "drive_id": "drive_res_88",
                  "file_id": "file_dune_4k",
                  "name": "Dune.Part.Two.2024.2160p.DV.mp4",
                  "type": "file",
                  "size": 19540011223,
                  "updated_at": "2024-06-01T10:25:00.000Z"
                },
                {
                  "drive_id": "drive_res_88",
                  "file_id": "trashed_ignore",
                  "name": "Deleted.mp4",
                  "type": "file",
                  "trashed": true
                }
              ],
              "next_marker": ""
            }
        """.trimIndent()

        val page = AliyunDriveVfsProvider.parseFileListResponse(listJson, "drive_res_88", "/电影")
        assertEquals(2, page.items.size)
        assertEquals("folder_dune_01", page.directoryIdsByPath["/电影/沙丘2"])
        assertTrue(page.items[0].isDirectory)
        assertFalse(page.items[1].isDirectory)
        assertEquals("cloudid:drive_res_88|file_dune_4k", page.items[1].extraUri)
        assertEquals("video/mp4", page.items[1].mimeType)

        val directJson = """{"url":"https://bj29.cn-beijing.data.alicloudccp.com/dune2.mp4?x-oss-expires=14400"}"""
        val directTarget = AliyunDriveVfsProvider.parseDownloadOrPreviewResponse(
            bodyJson = directJson,
            fileName = "Dune.Part.Two.2024.2160p.DV.mp4"
        )
        assertNotNull(directTarget)
        assertEquals("https://www.aliyundrive.com/", directTarget!!.headers["Referer"])
        assertEquals("video/mp4", directTarget.mimeType)

        val previewJson = """
            {
              "video_preview_play_info": {
                "live_transcoding_task_list": [
                  {"template_id": "HD", "status": "finished", "url": "https://alipan-transcode.com/hd.m3u8"},
                  {"template_id": "QHD", "status": "finished", "url": "https://alipan-transcode.com/qhd_2160p.m3u8"},
                  {"template_id": "FHD", "status": "finished", "url": "https://alipan-transcode.com/fhd.m3u8"}
                ]
              }
            }
        """.trimIndent()
        val previewTarget = AliyunDriveVfsProvider.parseDownloadOrPreviewResponse(
            bodyJson = previewJson,
            fileName = "Dune.Part.Two.2024.2160p.DV.mp4"
        )
        assertNotNull(previewTarget)
        assertEquals("https://alipan-transcode.com/qhd_2160p.m3u8", previewTarget!!.url)
        assertEquals("application/x-mpegURL", previewTarget.mimeType)
    }

    @Test
    fun `Aliyun localStorage token extractor handles both raw JSON and WebView double-escaped JSON`() {
        val rawLocalStorage = """{"access_token":"eyJ_access","refresh_token":"rf_token_998877","default_drive_id":"110022","resource_drive_id":"330044","nick_name":"CinemaFan"}"""
        val directExtracted = AliyunDriveVfsProvider.extractTokenFromLocalStorage(rawLocalStorage)
        assertNotNull(directExtracted)
        assertEquals("rf_token_998877", directExtracted!!.refreshToken)
        assertEquals("eyJ_access", directExtracted.accessToken)
        assertEquals("110022", directExtracted.defaultDriveId)
        assertEquals("330044", directExtracted.resourceDriveId)
        assertEquals("CinemaFan", directExtracted.nickName)

        // Android WebView evaluateJavascript wraps JS string return values as JSON string literals
        val webViewEscaped = "\"{\\\"access_token\\\":\\\"eyJ_wv\\\",\\\"refresh_token\\\":\\\"rf_wv_123456\\\",\\\"default_drive_id\\\":\\\"999\\\"}\""
        val wvExtracted = AliyunDriveVfsProvider.extractTokenFromLocalStorage(webViewEscaped)
        assertNotNull(wvExtracted)
        assertEquals("rf_wv_123456", wvExtracted!!.refreshToken)
        assertEquals("eyJ_wv", wvExtracted.accessToken)
        assertEquals("999", wvExtracted.defaultDriveId)

        assertNull(AliyunDriveVfsProvider.extractTokenFromLocalStorage("null"))
        assertNull(AliyunDriveVfsProvider.extractTokenFromLocalStorage("\"\""))
    }

    @Test
    fun `Quark sort response also detects folders via file_type 0 when dir flag omitted`() {
        val rawJson = """
            {
              "status": 200,
              "code": 0,
              "data": {
                "list": [
                  {
                    "fid": "dir_movies_99",
                    "file_name": "4K电影库",
                    "file_type": 0,
                    "size": 0
                  },
                  {
                    "fid": "file_movie_01",
                    "file_name": "Inception.2010.2160p.mkv",
                    "file_type": 1,
                    "size": 10737418240
                  }
                ]
              }
            }
        """.trimIndent()

        val page = QuarkCloudVfsProvider.parseSortResponse(rawJson, "/")
        assertEquals(2, page.items.size)
        assertTrue(page.items[0].isDirectory)
        assertEquals("dir_movies_99", page.directoryIdsByPath["/4K电影库"])
        assertFalse(page.items[1].isDirectory)
    }

    @Test
    fun `Quark upgrades generic browser UA to PC client UA and parses v2 play fallback streams`() {
        val upgraded = QuarkCloudVfsProvider.resolveDownloadUserAgent(QuarkCloudVfsProvider.DEFAULT_DESKTOP_UA)
        assertTrue(upgraded.contains("quark-cloud-drive/"))

        val customQuarkUa = "Mozilla/5.0 quark-cloud-drive/3.15.0 Electron/24.0"
        assertEquals(customQuarkUa, QuarkCloudVfsProvider.resolveDownloadUserAgent(customQuarkUa))

        val playJson = """
            {
              "status": 200,
              "code": 0,
              "data": {
                "video_list": [
                  {
                    "resolution": "high",
                    "video_info": { "url": "https://video-play-h-zb.drive.quark.cn/high.m3u8", "format": "m3u8" }
                  },
                  {
                    "resolution": "4k",
                    "video_info": { "url": "https://video-play-c-zb.drive.quark.cn/4k.mp4", "format": "mov,mp4" }
                  }
                ]
              }
            }
        """.trimIndent()

        val target = QuarkCloudVfsProvider.parseVideoPlayResponse(
            bodyJson = playJson,
            cookie = "__puus=test123",
            fileName = "Avatar.2025.mp4"
        )
        assertNotNull(target)
        assertEquals("https://video-play-c-zb.drive.quark.cn/4k.mp4", target!!.url)
        assertEquals("video/mp4", target.mimeType)
        assertTrue(target.headers["User-Agent"]!!.contains("quark-cloud-drive/"))
    }

    @Test
    fun `Baidu Netdisk list, OpenAPI dlink, and PCS locatedownload responses parse accurately`() {
        val listJson = """
            {
              "errno": 0,
              "list": [
                {
                  "fs_id": 100200300,
                  "path": "/影视/动漫番剧",
                  "server_filename": "动漫番剧",
                  "isdir": 1,
                  "size": 0,
                  "server_mtime": 1718000000
                },
                {
                  "fs_id": 9988776655,
                  "path": "/影视/Frieren.S01E01.2160p.mkv",
                  "server_filename": "Frieren.S01E01.2160p.mkv",
                  "isdir": 0,
                  "size": 5368709120,
                  "server_mtime": 1718000500
                }
              ]
            }
        """.trimIndent()

        val page = BaiduNetdiskVfsProvider.parseListResponse(listJson, "/")
        assertEquals(0, page.errno)
        assertEquals(2, page.items.size)
        assertTrue(page.items[0].isDirectory)
        assertEquals("/影视/动漫番剧", page.directoryPathsByVirtual["/动漫番剧"])
        assertEquals("cloudid:100200300|/影视/动漫番剧", page.items[0].extraUri)

        val video = page.items[1]
        assertFalse(video.isDirectory)
        assertEquals(5368709120L, video.size)
        assertEquals("video/x-matroska", video.mimeType)
        assertEquals("9988776655" to "/影视/Frieren.S01E01.2160p.mkv", BaiduNetdiskVfsProvider.parseCloudId(video.extraUri!!))

        val errPage = BaiduNetdiskVfsProvider.parseListResponse("""{"errno":-6,"errmsg":"not login"}""", "/")
        assertEquals(-6, errPage.errno)
        assertTrue(BaiduNetdiskVfsProvider.formatBaiduError(-6, "").contains("登录已失效"))

        val metasJson = """
            {
              "errno": 0,
              "list": [
                {
                  "fs_id": 9988776655,
                  "filename": "Frieren.S01E01.2160p.mkv",
                  "dlink": "https://d.pcs.baidu.com/file/abc123?fid=9988776655"
                }
              ]
            }
        """.trimIndent()
        val dlinkTarget = BaiduNetdiskVfsProvider.parseFileMetasDlink(
            bodyJson = metasJson,
            accessToken = "open_tok_xyz",
            fileName = "Frieren.S01E01.2160p.mkv"
        )
        assertNotNull(dlinkTarget)
        assertTrue(dlinkTarget!!.url.contains("access_token=open_tok_xyz"))
        assertEquals("pan.baidu.com", dlinkTarget.headers["User-Agent"])

        val locateJson = """
            {
              "urls": [
                {"url": "http://cdn1.baidupcs.com/file/frieren.mkv"},
                {"url": "https://d11.baidupcs.com/file/frieren.mkv?sign=ok"}
              ]
            }
        """.trimIndent()
        val cookie = "BDUSS=bduss_secret; STOKEN=stoken_secret"
        val locateTarget = BaiduNetdiskVfsProvider.parseLocateDownloadResponse(
            bodyJson = locateJson,
            cookie = cookie,
            fileName = "Frieren.S01E01.2160p.mkv"
        )
        assertNotNull(locateTarget)
        assertEquals("https://d11.baidupcs.com/file/frieren.mkv?sign=ok", locateTarget!!.url)
        assertEquals(cookie, locateTarget.headers["Cookie"])
        assertEquals("pan.baidu.com", locateTarget.headers["User-Agent"])
        assertEquals("https://pan.baidu.com/", locateTarget.headers["Referer"])

        val bdsToken = BaiduNetdiskVfsProvider.parseBdsToken("""{"errno":0,"result":{"bdstoken":"tok_bds_888"}}""")
        assertEquals("tok_bds_888", bdsToken)
    }

    @Test
    fun `cookie auth detectors, WebView zoom JS helpers, WebDAV subpath encoding, and CloudRateLimiter work reliably`() {
        val quarkDoubleUnderscore = mergeRawCookieStrings("__kps=123; __pus=tok_pus")
        assertTrue(hasQuarkAuthCookie(quarkDoubleUnderscore))
        assertFalse(hasQuarkFullSessionCookie(quarkDoubleUnderscore))

        val quarkFull = mergeRawCookieStrings(quarkDoubleUnderscore, "__puus=live_puus")
        assertTrue(hasQuarkAuthCookie(quarkFull))
        assertTrue(hasQuarkFullSessionCookie(quarkFull))
        assertTrue(hasQuarkAuthCookie("__kps=abc; __uid=9988"))
        assertFalse(hasQuarkAuthCookie("kps=123; other=456"))

        assertTrue(hasBaiduAuthCookie("BDUSS=abc123; BAIDUID=zzz"))
        assertFalse(hasBaiduFullSessionCookie("BDUSS=abc123"))
        assertTrue(hasBaiduFullSessionCookie("BDUSS_BFESS=abc123; STOKEN=stk789"))
        assertFalse(hasBaiduAuthCookie("BAIDUID=zzz; STOKEN=stk789"))

        val pan115Merged = mergeRawCookieStrings("UID=123_A1; CID=abc", "SEID=sec999")
        assertTrue(has115AuthCookie(pan115Merged))
        assertFalse(has115AuthCookie("UID=123_A1; CID=abc"))

        val focusJs = buildFocusQrCardJs(SourceType.QUARK, autoOnly = true)
        assertTrue(focusJs.contains("uop.quark.cn"))
        assertTrue(buildSetZoomJs(150).contains("1.5"))

        val encodedWebDav = appendEncodedWebDavSubpath("https://webdav.123pan.cn/webdav", "/影视/4K 电影")
        val parsedUri = URI(encodedWebDav)
        assertEquals("webdav.123pan.cn", parsedUri.host)
        assertEquals("/webdav/影视/4K 电影", parsedUri.path)

        CloudRateLimiter.resetForTests()
        runBlocking {
            val t0 = System.nanoTime()
            CloudRateLimiter.acquire("unit_test_key", 65L)
            CloudRateLimiter.acquire("unit_test_key", 65L)
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            assertTrue("Expected rate limiter wait >= 55ms, actual=${elapsedMs}ms", elapsedMs >= 55L)
        }
    }

    @Test
    fun `multi-folder cloud reuse preserves existing folders and builds independent additional mounts`() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val quarkMoviesCfg = SourceConfig(
            authCookie = "__pus=tok1; __puus=tok2",
            rootFolderId = "fid_movies_001",
            basePath = "/影视/电影",
            userAgent = "TestUA",
            presetTag = "QUARK"
        )
        val quarkMoviesSource = MediaSourceEntity(
            id = "src-quark-movies",
            name = "夸克网盘 · 电影",
            type = SourceType.QUARK.name,
            configJson = json.encodeToString(quarkMoviesCfg)
        )

        val pan123Cfg = SourceConfig(
            baseUrl = "https://webdav.123pan.cn/webdav/%E7%94%B5%E5%BD%B1",
            basePath = "/电影",
            username = "13800001111",
            password = "app-password",
            presetTag = "PAN123"
        )
        val pan123Source = MediaSourceEntity(
            id = "src-123-movies",
            name = "123云盘 · 电影",
            type = SourceType.WEBDAV.name,
            configJson = json.encodeToString(pan123Cfg)
        )
        val existingSources = listOf(quarkMoviesSource, pan123Source)

        // 1. Re-entering Quark finds saved credentials & root browsing config
        val reusableQuark = findReusableCloudConfig(existingSources, DirectCloudBrand.QUARK, json)
        assertNotNull(reusableQuark)
        assertEquals("__pus=tok1; __puus=tok2", reusableQuark!!.authCookie)
        val browseRoot = buildCloudRootBrowsingConfig(reusableQuark, DirectCloudBrand.QUARK)
        assertEquals("0", browseRoot.rootFolderId)
        assertEquals("/", browseRoot.basePath)

        // 2. Mounted folder tracker detects /影视/电影 without blocking /影视/动漫
        val (mountedIds, mountedPaths) = extractMountedCloudFolderKeys(existingSources, DirectCloudBrand.QUARK, json)
        assertTrue("fid_movies_001" in mountedIds)
        assertTrue("/影视/电影" in mountedPaths)
        assertFalse("/影视/动漫" in mountedPaths)

        // 3. Adding a second Quark folder keeps credentials intact and targets only the new folder
        val quarkAnimeCfg = buildAdditionalCloudFolderConfig(
            savedCfg = reusableQuark,
            brand = DirectCloudBrand.QUARK,
            folderId = "fid_anime_002",
            folderPath = "/影视/动漫"
        )
        assertEquals("__pus=tok1; __puus=tok2", quarkAnimeCfg.authCookie)
        assertEquals("fid_anime_002", quarkAnimeCfg.rootFolderId)
        assertEquals("/影视/动漫", quarkAnimeCfg.basePath)
        assertEquals("夸克网盘 · 动漫", buildAdditionalFolderSourceName(DirectCloudBrand.QUARK, "/影视/动漫", "动漫"))

        // 4. Concrete folder display formatting for 已添加 list
        val (title, subtitle) = formatMountedCloudFolderDisplay(quarkMoviesSource, quarkMoviesCfg, DirectCloudBrand.QUARK)
        assertEquals("电影", title)
        assertEquals("路径：/影视/电影", subtitle)

        // 5. WebDAV cloud preset (123云盘) also resets to drive root for browsing & appends new folder cleanly
        val reusable123 = findReusableCloudConfig(existingSources, DirectCloudBrand.PAN123, json)
        assertNotNull(reusable123)
        val browse123Root = buildCloudRootBrowsingConfig(reusable123!!, DirectCloudBrand.PAN123)
        assertEquals("https://webdav.123pan.cn/webdav", browse123Root.baseUrl)
        val extra123 = buildAdditionalCloudFolderConfig(reusable123, DirectCloudBrand.PAN123, "/动漫", "/动漫")
        assertEquals("/动漫", extra123.basePath)
        assertTrue(extra123.baseUrl.startsWith("https://webdav.123pan.cn/webdav/"))
        assertFalse(extra123.baseUrl.contains("%E7%94%B5%E5%BD%B1"))
    }
}
