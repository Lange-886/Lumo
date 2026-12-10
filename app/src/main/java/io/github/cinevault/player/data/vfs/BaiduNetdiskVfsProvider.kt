package io.github.cinevault.player.data.vfs

import io.github.cinevault.player.data.model.SourceConfig
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class BaiduListPage(
    val errno: Int,
    val errorMsg: String,
    val items: List<VfsFile>,
    val directoryPathsByVirtual: Map<String, String>
)

class BaiduNetdiskVfsProvider(
    private val config: SourceConfig,
    private val httpClient: OkHttpClient
) : VfsProvider {

    private val effectiveWebUa: String = config.userAgent.trim().ifBlank { QuarkCloudVfsProvider.DEFAULT_DESKTOP_UA }
    private val rootBaiduPath: String = normalizeBaiduPath(
        config.rootFolderId.trim().takeIf { it.isNotBlank() && it != "0" }
            ?: config.basePath.trim().ifBlank { "/" }
    )
    private val accessToken: String = config.accessToken.trim()
    private val cookieSessionKey: String = config.authCookie.trim().hashCode().toString()

    init {
        val initial = config.authCookie.trim()
        if (initial.isNotEmpty()) {
            liveCookieMap.putIfAbsent(cookieSessionKey, initial)
        }
    }

    private fun currentCookie(): String =
        liveCookieMap[cookieSessionKey]?.takeIf { it.isNotBlank() } ?: config.authCookie.trim()

    private fun captureSetCookies(setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        val merged = QuarkCloudVfsProvider.mergeCookieHeader(currentCookie(), setCookieHeaders)
        if (merged.isNotBlank()) {
            liveCookieMap[cookieSessionKey] = merged
        }
    }

    private fun hasStokenCookie(): Boolean =
        currentCookie().split(';').any { seg ->
            val trimmed = seg.trim()
            trimmed.startsWith("STOKEN=", ignoreCase = true) && trimmed.substringAfter('=').isNotBlank()
        }

    private fun buildWebHeaders(referer: String = REFERER_DISK_MAIN): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        val cookie = currentCookie()
        if (cookie.isNotBlank()) {
            headers["Cookie"] = cookie
        }
        headers["User-Agent"] = effectiveWebUa
        headers["Referer"] = referer
        headers["Accept"] = "application/json, text/plain, */*"
        headers.putAll(config.customHeaders)
        return headers
    }

    private fun resolveBaiduDirPath(virtualPath: String): String {
        val normVirtual = normalizeBaiduPath(virtualPath)
        if (rootBaiduPath == "/") return normVirtual
        if (normVirtual == "/") return rootBaiduPath
        if (normVirtual == rootBaiduPath || normVirtual.startsWith("$rootBaiduPath/")) return normVirtual
        return normalizeBaiduPath("$rootBaiduPath$normVirtual")
    }

    private suspend fun ensureSessionBootstrapped(force: Boolean = false) {
        if (accessToken.isNotBlank() || currentCookie().isBlank()) return
        if (force || !hasStokenCookie()) {
            CloudRateLimiter.acquire("baidu", 220L)
            val req = Request.Builder()
                .url(REFERER_DISK_MAIN)
                .get()
                .apply { buildWebHeaders(REFERER_ROOT).forEach { (k, v) -> header(k, v) } }
                .build()
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    captureSetCookies(resp.headers("Set-Cookie"))
                }
            }
        }
        if (force || bdstokenCache[cookieSessionKey].isNullOrBlank()) {
            CloudRateLimiter.acquire("baidu", 180L)
            val url = "$TEMPLATE_VAR_ENDPOINT?fields=%5B%22bdstoken%22%2C%22username%22%5D&channel=chunlei&web=1&app_id=$BAIDU_APP_ID&clienttype=0"
            val req = Request.Builder()
                .url(url)
                .get()
                .apply { buildWebHeaders().forEach { (k, v) -> header(k, v) } }
                .build()
            runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    captureSetCookies(resp.headers("Set-Cookie"))
                    val body = resp.body?.string().orEmpty()
                    parseBdsToken(body)?.let { tok ->
                        bdstokenCache[cookieSessionKey] = tok
                    }
                }
            }
        }
    }

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (accessToken.isBlank() && currentCookie().isBlank()) {
                throw IOException("请先使用内置网页登录百度网盘，或手动填写 Cookie / Access Token")
            }
            val items = listDirectoryByPath(rootBaiduPath, "/")
            val dirs = items.count { it.isDirectory }
            val files = items.size - dirs
            "百度网盘连接成功（$rootBaiduPath：共 ${items.size} 项，含 $dirs 个文件夹 / $files 个文件）"
        }
    }

    suspend fun listDirectoryByPath(baiduDirPath: String, virtualPath: String = "/"): List<VfsFile> =
        withContext(Dispatchers.IO) {
            if (accessToken.isBlank() && currentCookie().isBlank()) {
                throw IOException("百度网盘未登录，请先完成扫码或网页登录")
            }
            val normReal = normalizeBaiduPath(baiduDirPath)
            val normVirtual = normalizeBaiduPath(virtualPath)
            if (accessToken.isNotBlank()) {
                fetchAllPagesOpenApi(normReal, normVirtual)
            } else {
                fetchAllPagesWebCookie(normReal, normVirtual)
            }
        }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank() && currentCookie().isBlank()) {
            throw IOException("百度网盘未登录，请先完成扫码或网页登录")
        }
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val (_, realPath) = parseCloudId(path)
            val targetReal = normalizeBaiduPath(realPath.ifBlank { rootBaiduPath })
            return@withContext listDirectoryByPath(targetReal, "/")
        }
        val normVirtual = normalizeBaiduPath(path)
        val realPath = resolveBaiduDirPath(normVirtual)
        listDirectoryByPath(realPath, normVirtual)
    }

    private suspend fun fetchAllPagesOpenApi(realDir: String, virtualParent: String): List<VfsFile> {
        val allItems = ArrayList<VfsFile>()
        val encodedDir = encodeQueryParam(realDir)
        val encodedToken = encodeQueryParam(accessToken)
        var start = 0
        for (pageIdx in 0 until MAX_PAGES) {
            CloudRateLimiter.acquire("baidu", CloudRateLimiter.BAIDU_INTERVAL_MS)
            val url = "$XPAN_FILE_ENDPOINT?method=list&dir=$encodedDir&order=name&desc=0&start=$start&limit=$PAGE_SIZE&web=web&folder=0&access_token=$encodedToken"
            val req = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", PCS_UA)
                .header("Accept", "application/json")
                .apply { config.customHeaders.forEach { (k, v) -> header(k, v) } }
                .build()

            val parsed = httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    throw IOException("百度网盘 OpenAPI 授权已过期 (HTTP ${resp.code})，请更新 Access Token")
                }
                if (!resp.isSuccessful && body.isBlank()) {
                    throw IOException("百度网盘目录读取失败: HTTP ${resp.code}")
                }
                parseListResponse(body, virtualParent)
            }
            if (parsed.errno != 0) {
                throw IOException(formatBaiduError(parsed.errno, parsed.errorMsg))
            }
            allItems.addAll(parsed.items)
            if (parsed.items.size < PAGE_SIZE) break
            start += parsed.items.size
        }
        return allItems.sortedWith(
            compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    private suspend fun fetchAllPagesWebCookie(realDir: String, virtualParent: String): List<VfsFile> {
        ensureSessionBootstrapped()
        val allItems = ArrayList<VfsFile>()
        val encodedDir = encodeQueryParam(realDir)
        var retriedBootstrap = false

        for (page in 1..MAX_PAGES) {
            suspend fun fetchPage(): BaiduListPage {
                CloudRateLimiter.acquire("baidu", CloudRateLimiter.BAIDU_INTERVAL_MS)
                val bdstokenPart = bdstokenCache[cookieSessionKey]
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "&bdstoken=${encodeQueryParam(it)}" }
                    .orEmpty()
                val url = "$WEB_LIST_ENDPOINT?order=name&desc=0&showempty=0&web=1&page=$page&num=$PAGE_SIZE&dir=$encodedDir&channel=chunlei&app_id=$BAIDU_APP_ID&clienttype=0$bdstokenPart"
                val req = Request.Builder()
                    .url(url)
                    .get()
                    .apply { buildWebHeaders().forEach { (k, v) -> header(k, v) } }
                    .build()

                return httpClient.newCall(req).execute().use { resp ->
                    captureSetCookies(resp.headers("Set-Cookie"))
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        throw IOException("百度网盘登录已过期或被拦截 (HTTP ${resp.code})，请重新登录")
                    }
                    if (!resp.isSuccessful && body.isBlank()) {
                        throw IOException("百度网盘目录读取失败: HTTP ${resp.code}")
                    }
                    parseListResponse(body, virtualParent)
                }
            }

            var parsed = fetchPage()
            if (parsed.errno == -6 && !retriedBootstrap) {
                retriedBootstrap = true
                ensureSessionBootstrapped(force = true)
                parsed = fetchPage()
            }
            if (parsed.errno != 0) {
                throw IOException(formatBaiduError(parsed.errno, parsed.errorMsg))
            }
            allItems.addAll(parsed.items)
            if (parsed.items.size < PAGE_SIZE) break
        }

        return allItems.sortedWith(
            compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    override suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget? =
        withContext(Dispatchers.IO) {
            val (fsId, realPath) = resolveFsIdAndRealPath(path, fileName)
            val resolvedName = fileName.ifBlank { realPath.substringAfterLast('/') }

            // Tier 1: OpenAPI xpan/multimedia?method=filemetas&dlink=1 (official dlink)
            if (accessToken.isNotBlank() && fsId.isNotBlank()) {
                val openApiTarget = requestOpenApiDlink(fsId, resolvedName)
                if (openApiTarget != null) return@withContext openApiTarget
            }

            // Tier 2: Web Cookie PCS locatedownload (high-speed direct CDN URLs)
            if (currentCookie().isNotBlank() && realPath.isNotBlank()) {
                ensureSessionBootstrapped()
                val locateTarget = requestPcsLocateDownload(realPath, resolvedName)
                if (locateTarget != null) return@withContext locateTarget

                // Tier 3: Web Cookie PCS method=download probe
                val directDownloadTarget = probePcsDirectDownload(realPath, resolvedName)
                if (directDownloadTarget != null) return@withContext directDownloadTarget

                // Tier 4: Web Cookie HLS streaming fallback for video files
                if (MediaExtensions.isVideo(resolvedName)) {
                    return@withContext buildStreamingFallbackTarget(realPath, resolvedName)
                }
            }

            null
        }

    private suspend fun resolveFsIdAndRealPath(path: String, fileName: String): Pair<String, String> {
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val (fsId, realPath) = parseCloudId(path)
            if (realPath.isNotBlank()) {
                return fsId to normalizeBaiduPath(realPath)
            }
            return fsId to ""
        }
        val normVirtual = normalizeBaiduPath(path)
        val guessedRealPath = resolveBaiduDirPath(normVirtual)
        if (accessToken.isBlank()) {
            return "" to guessedRealPath
        }
        // For OpenAPI dlink, we also need fs_id if caller passed virtual path instead of cloudid
        val parentVirtual = normVirtual.substringBeforeLast('/', "").ifEmpty { "/" }
        val targetName = fileName.ifBlank { normVirtual.substringAfterLast('/') }
        val siblings = runCatching { listDirectory(parentVirtual) }.getOrDefault(emptyList())
        val match = siblings.firstOrNull { !it.isDirectory && (it.path == normVirtual || it.name == targetName) }
        val (fsId, real) = parseCloudId(match?.extraUri.orEmpty())
        return fsId to normalizeBaiduPath(real.ifBlank { guessedRealPath })
    }

    private suspend fun requestOpenApiDlink(fsId: String, fileName: String): PlayableTarget? {
        CloudRateLimiter.acquire("baidu-dl", 250L)
        val encodedFsIds = encodeQueryParam("[$fsId]")
        val encodedToken = encodeQueryParam(accessToken)
        val url = "$XPAN_MULTIMEDIA_ENDPOINT?method=filemetas&fsids=$encodedFsIds&dlink=1&access_token=$encodedToken"
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", PCS_UA)
            .header("Accept", "application/json")
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && body.isBlank()) return@use null
                parseFileMetasDlink(
                    bodyJson = body,
                    accessToken = accessToken,
                    fileName = fileName,
                    extraHeaders = config.customHeaders
                )
            }
        }.getOrNull()
    }

    private suspend fun requestPcsLocateDownload(realPath: String, fileName: String): PlayableTarget? {
        CloudRateLimiter.acquire("baidu-dl", 250L)
        val encodedPath = encodeQueryParam(realPath)
        val url = "$PCS_FILE_ENDPOINT?method=locatedownload&app_id=$BAIDU_APP_ID&ver=2.0&dtype=0&esl=1&ehps=0&check_blue=1&clienttype=0&path=$encodedPath"
        val req = Request.Builder()
            .url(url)
            .get()
            .apply {
                buildPlaybackHeaders(currentCookie(), config.customHeaders).forEach { (k, v) -> header(k, v) }
            }
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && body.isBlank()) return@use null
                parseLocateDownloadResponse(
                    bodyJson = body,
                    cookie = currentCookie(),
                    fileName = fileName,
                    extraHeaders = config.customHeaders
                )
            }
        }.getOrNull()
    }

    private suspend fun probePcsDirectDownload(realPath: String, fileName: String): PlayableTarget? {
        CloudRateLimiter.acquire("baidu-dl", 250L)
        val encodedPath = encodeQueryParam(realPath)
        val downloadUrl = "$PCS_FILE_ENDPOINT?method=download&app_id=$BAIDU_APP_ID&path=$encodedPath"
        val headers = buildPlaybackHeaders(currentCookie(), config.customHeaders)
        val probeReq = Request.Builder()
            .url(downloadUrl)
            .get()
            .header("Range", "bytes=0-0")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()

        return runCatching {
            httpClient.newCall(probeReq).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
                if (resp.code == 200 || resp.code == 206) {
                    val resolvedUrl = resp.request.url.toString().ifBlank { downloadUrl }
                    PlayableTarget(
                        url = resolvedUrl,
                        headers = buildPlaybackHeaders(currentCookie(), config.customHeaders),
                        title = fileName,
                        mimeType = MediaExtensions.mimeTypeFor(fileName)
                    )
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun buildStreamingFallbackTarget(realPath: String, fileName: String): PlayableTarget {
        val encodedPath = encodeQueryParam(realPath)
        val streamUrl = "$WEB_STREAMING_ENDPOINT?path=$encodedPath&app_id=$BAIDU_APP_ID&clienttype=0&type=M3U8_AUTO_1080&vip=2"
        val headers = LinkedHashMap<String, String>()
        val cookie = currentCookie()
        if (cookie.isNotBlank()) {
            headers["Cookie"] = cookie
        }
        headers["User-Agent"] = effectiveWebUa
        headers["Referer"] = REFERER_DISK_MAIN
        headers.putAll(config.customHeaders)
        return PlayableTarget(
            url = streamUrl,
            headers = headers,
            title = fileName,
            mimeType = "application/x-mpegURL"
        )
    }

    override suspend fun readText(path: String, maxBytes: Int): String? = withContext(Dispatchers.IO) {
        val target = resolveDirectTarget(path, path.substringAfterLast('/')) ?: return@withContext null
        if (target.mimeType == "application/x-mpegURL") return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(target.url)
                .get()
                .header("Range", "bytes=0-${(maxBytes - 1).coerceAtLeast(0)}")
                .apply { target.headers.forEach { (k, v) -> header(k, v) } }
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) return@use null
                val stream = resp.body?.byteStream() ?: return@use null
                stream.use { input ->
                    val buf = ByteArray(maxBytes)
                    var total = 0
                    while (total < maxBytes) {
                        val read = input.read(buf, total, maxBytes - total)
                        if (read <= 0) break
                        total += read
                    }
                    buf.copyOf(total).toString(Charsets.UTF_8)
                }
            }
        }.getOrNull()
    }

    override suspend fun openSeekable(path: String): SeekableStream? = withContext(Dispatchers.IO) {
        val target = resolveDirectTarget(path, path.substringAfterLast('/')) ?: return@withContext null
        if (target.mimeType == "application/x-mpegURL") return@withContext null
        QuarkCloudVfsProvider.openHttpRangeSeekable(httpClient, target)
    }

    companion object {
        const val CLOUD_ID_PREFIX = "cloudid:"
        const val PCS_UA = "pan.baidu.com"
        private const val BAIDU_APP_ID = "250528"
        private const val REFERER_ROOT = "https://pan.baidu.com/"
        private const val REFERER_DISK_MAIN = "https://pan.baidu.com/disk/main"
        private const val TEMPLATE_VAR_ENDPOINT = "https://pan.baidu.com/api/gettemplatevariable"
        private const val WEB_LIST_ENDPOINT = "https://pan.baidu.com/api/list"
        private const val WEB_STREAMING_ENDPOINT = "https://pan.baidu.com/api/streaming"
        private const val XPAN_FILE_ENDPOINT = "https://pan.baidu.com/rest/2.0/xpan/file"
        private const val XPAN_MULTIMEDIA_ENDPOINT = "https://pan.baidu.com/rest/2.0/xpan/multimedia"
        private const val PCS_FILE_ENDPOINT = "https://d.pcs.baidu.com/rest/2.0/pcs/file"
        private const val PAGE_SIZE = 200
        private const val MAX_PAGES = 20
        private val json = Json { ignoreUnknownKeys = true }

        private val liveCookieMap = ConcurrentHashMap<String, String>()
        private val bdstokenCache = ConcurrentHashMap<String, String>()

        internal fun normalizeBaiduPath(raw: String): String =
            WebDavXmlParser.normalizePath(raw.trim().ifBlank { "/" })

        internal fun encodeQueryParam(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        internal fun parseCloudId(raw: String): Pair<String, String> {
            val body = raw.removePrefix(CLOUD_ID_PREFIX).trim()
            if (body.isEmpty()) return "" to ""
            val sep = body.indexOf('|')
            if (sep >= 0) {
                return body.substring(0, sep).trim() to body.substring(sep + 1).trim()
            }
            return if (body.startsWith("/")) "" to body else body to ""
        }

        internal fun buildPlaybackHeaders(
            cookie: String,
            extraHeaders: Map<String, String> = emptyMap()
        ): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            if (cookie.isNotBlank()) {
                map["Cookie"] = cookie
            }
            map["User-Agent"] = PCS_UA
            map["Referer"] = REFERER_ROOT
            map.putAll(extraHeaders)
            return map
        }

        internal fun parseBdsToken(bodyJson: String): String? {
            if (bodyJson.isBlank()) return null
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }.getOrNull() ?: return null
            val resultObj = root["result"] as? JsonObject ?: root
            return resultObj.bdStr("bdstoken").takeIf { it.isNotBlank() }
        }

        internal fun parseListResponse(bodyJson: String, virtualParent: String): BaiduListPage {
            if (bodyJson.isBlank()) throw IOException("百度网盘返回空响应")
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }
                .getOrElse { throw IOException("百度网盘响应格式异常") }

            val errno = root["errno"]?.jsonPrimitive?.intOrNull ?: 0
            val errorMsg = root.bdStr("errmsg").ifBlank { root.bdStr("show_msg") }
            if (errno != 0) {
                return BaiduListPage(
                    errno = errno,
                    errorMsg = errorMsg,
                    items = emptyList(),
                    directoryPathsByVirtual = emptyMap()
                )
            }

            val listArr = root["list"] as? JsonArray ?: JsonArray(emptyList())
            val normParent = normalizeBaiduPath(virtualParent)
            val items = ArrayList<VfsFile>(listArr.size)
            val dirMap = LinkedHashMap<String, String>()

            for (el in listArr) {
                val obj = el as? JsonObject ?: continue
                val realPath = normalizeBaiduPath(obj.bdStr("path"))
                val fileName = obj.bdStr("server_filename").ifBlank { realPath.substringAfterLast('/') }
                if (fileName.isBlank()) continue

                val fsId = obj.bdStr("fs_id")
                val isDir = obj.bdInt("isdir") == 1
                val size = if (isDir) 0L else obj.bdLong("size")
                val rawTime = obj.bdLong("server_mtime").let {
                    if (it == 0L) obj.bdLong("local_mtime") else it
                }
                val modifiedAt = if (rawTime in 1L..9_999_999_999L) rawTime * 1000L else rawTime
                val childVirtualPath = if (normParent == "/") "/$fileName" else "$normParent/$fileName"

                if (isDir) {
                    dirMap[childVirtualPath] = realPath
                }

                val thumbUrl = if (isDir) null else {
                    val thumbs = obj["thumbs"] as? JsonObject
                    listOf(
                        thumbs?.bdStr("url3").orEmpty(),
                        thumbs?.bdStr("url2").orEmpty(),
                        thumbs?.bdStr("url1").orEmpty(),
                        thumbs?.bdStr("icon").orEmpty()
                    ).firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
                        ?.replace("http://", "https://")
                }

                items += VfsFile(
                    name = fileName,
                    path = childVirtualPath,
                    isDirectory = isDir,
                    size = size,
                    modifiedAt = modifiedAt,
                    mimeType = if (isDir) "inode/directory" else MediaExtensions.mimeTypeFor(fileName),
                    extraUri = "$CLOUD_ID_PREFIX$fsId|$realPath",
                    thumbnailUrl = thumbUrl
                )
            }

            return BaiduListPage(
                errno = 0,
                errorMsg = "",
                items = items,
                directoryPathsByVirtual = dirMap
            )
        }

        internal fun parseFileMetasDlink(
            bodyJson: String,
            accessToken: String,
            fileName: String = "",
            extraHeaders: Map<String, String> = emptyMap()
        ): PlayableTarget? {
            if (bodyJson.isBlank()) return null
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }.getOrNull() ?: return null
            val errno = root["errno"]?.jsonPrimitive?.intOrNull ?: 0
            if (errno != 0) return null
            val listArr = root["list"] as? JsonArray ?: return null
            val firstObj = listArr.firstOrNull() as? JsonObject ?: return null
            val rawDlink = firstObj.bdStr("dlink").trim()
            if (rawDlink.isBlank()) return null

            val separator = if (rawDlink.contains('?')) "&" else "?"
            val finalUrl = if (rawDlink.contains("access_token=")) {
                rawDlink
            } else {
                "$rawDlink${separator}access_token=${encodeQueryParam(accessToken)}"
            }
            val resolvedTitle = fileName.ifBlank { firstObj.bdStr("filename") }
            return PlayableTarget(
                url = finalUrl,
                headers = buildPlaybackHeaders(cookie = "", extraHeaders = extraHeaders),
                title = resolvedTitle,
                mimeType = MediaExtensions.mimeTypeFor(resolvedTitle)
            )
        }

        internal fun parseLocateDownloadResponse(
            bodyJson: String,
            cookie: String,
            fileName: String = "",
            extraHeaders: Map<String, String> = emptyMap()
        ): PlayableTarget? {
            if (bodyJson.isBlank()) return null
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }.getOrNull() ?: return null
            if (root["error_code"] != null) return null

            val urlsArr = root["urls"] as? JsonArray
            val candidates = urlsArr?.mapNotNull { el ->
                (el as? JsonObject)?.bdStr("url")?.trim()?.takeIf { it.startsWith("http") }
            }.orEmpty()

            val chosenUrl = candidates.firstOrNull { it.startsWith("https://") }
                ?: candidates.firstOrNull()
                ?: run {
                    // Legacy PCS locatedownload shape: {"server": ["d11.baidupcs.com"], "path": "/file/..."}
                    val servers = (root["server"] as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotBlank) }
                        .orEmpty()
                    val serverPath = root.bdStr("path").trim()
                    if (servers.isNotEmpty() && serverPath.isNotBlank()) {
                        val host = servers.first().removePrefix("https://").removePrefix("http://").trimEnd('/')
                        val cleanPath = if (serverPath.startsWith("/")) serverPath else "/$serverPath"
                        "https://$host$cleanPath"
                    } else {
                        null
                    }
                }
                ?: return null

            return PlayableTarget(
                url = chosenUrl,
                headers = buildPlaybackHeaders(cookie = cookie, extraHeaders = extraHeaders),
                title = fileName,
                mimeType = MediaExtensions.mimeTypeFor(fileName)
            )
        }

        internal fun formatBaiduError(errno: Int, msg: String): String = when (errno) {
            -6 -> "百度网盘登录已失效 (errno=-6)，请重新登录账号"
            -7 -> "百度网盘文件名或路径参数异常 (errno=-7)"
            -9 -> "百度网盘目标文件夹不存在 (errno=-9)，请重新选择目录"
            2 -> "百度网盘参数错误或目录无权限访问 (errno=2)"
            31034, 31326 -> "百度网盘触发访问频率限制 (errno=$errno)，请稍后再试"
            else -> "百度网盘接口错误 (${msg.ifBlank { "errno=$errno" }})"
        }
    }
}

private fun JsonObject.bdStr(key: String): String =
    (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()

private fun JsonObject.bdInt(key: String): Int =
    (this[key] as? JsonPrimitive)?.intOrNull
        ?: (this[key] as? JsonPrimitive)?.content?.toIntOrNull()
        ?: 0

private fun JsonObject.bdLong(key: String): Long =
    (this[key] as? JsonPrimitive)?.longOrNull
        ?: (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
        ?: 0L
