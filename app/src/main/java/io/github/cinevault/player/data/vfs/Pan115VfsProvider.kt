package io.github.cinevault.player.data.vfs

import io.github.cinevault.player.data.model.SourceConfig
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class Pan115FilesPage(
    val state: Boolean,
    val errNo: Int,
    val errorMsg: String,
    val totalCount: Int,
    val items: List<VfsFile>,
    val directoryIdsByPath: Map<String, String>
)

class Pan115VfsProvider(
    private val config: SourceConfig,
    private val httpClient: OkHttpClient
) : VfsProvider {

    private val effectiveUa: String = config.userAgent.trim().ifBlank { DEFAULT_DESKTOP_UA }
    private val rootCid: String = config.rootFolderId.trim().ifBlank { "0" }
    private val cookieSessionKey: String = config.authCookie.trim().hashCode().toString()
    private val sourceKey: String = "115:${cookieSessionKey}:$rootCid"

    init {
        val initial = config.authCookie.trim()
        if (initial.isNotEmpty()) {
            liveCookieMap.putIfAbsent(cookieSessionKey, initial)
        }
        dirCidCache["$sourceKey:/"] = rootCid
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

    private fun buildCommonHeaders(): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        val cookie = currentCookie()
        if (cookie.isNotBlank()) {
            headers["Cookie"] = cookie
        }
        headers["User-Agent"] = effectiveUa
        headers["Referer"] = REFERER_115
        headers["Accept"] = "application/json, text/javascript, */*; q=0.01"
        headers.putAll(config.customHeaders)
        return headers
    }

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (currentCookie().isBlank()) {
                throw IOException("请先使用内置网页登录 115 网盘，或手动粘贴 Cookie")
            }
            val page = fetchSinglePageWithFallback(cid = rootCid, offset = 0, limit = 20, parentPath = "/")
            if (!page.state) {
                throw IOException(format115Error(page.errNo, page.errorMsg))
            }
            page.directoryIdsByPath.forEach { (p, id) -> dirCidCache["$sourceKey:$p"] = id }
            val count = if (page.totalCount > 0) page.totalCount else page.items.size
            "115网盘连接成功，当前目录共 $count 项"
        }
    }

    suspend fun listDirectoryByCid(folderCid: String, virtualPath: String = "/"): List<VfsFile> =
        withContext(Dispatchers.IO) {
            if (currentCookie().isBlank()) {
                throw IOException("115网盘未登录，请先完成扫码或网页登录")
            }
            val normPath = WebDavXmlParser.normalizePath(virtualPath)
            fetchAllPagesForCid(folderCid.trim().ifBlank { "0" }, normPath)
        }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        if (currentCookie().isBlank()) {
            throw IOException("115网盘未登录，请先完成扫码或网页登录")
        }
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val payload = path.removePrefix(CLOUD_ID_PREFIX)
            val cid = payload.substringAfterLast('|').trim().ifBlank { "0" }
            return@withContext fetchAllPagesForCid(cid, "/")
        }
        val normPath = WebDavXmlParser.normalizePath(path)
        val cid = resolveFolderCid(normPath) ?: return@withContext emptyList()
        fetchAllPagesForCid(cid, normPath)
    }

    private suspend fun resolveFolderCid(normPath: String): String? {
        if (normPath == "/") return rootCid
        dirCidCache["$sourceKey:$normPath"]?.let { return it }

        val segments = normPath.trim('/').split('/').filter { it.isNotEmpty() }
        var currentCid = rootCid
        var currentVirtual = ""
        for (seg in segments) {
            val nextVirtual = "$currentVirtual/$seg"
            val cached = dirCidCache["$sourceKey:$nextVirtual"]
            if (cached != null) {
                currentCid = cached
            } else {
                val parentNorm = currentVirtual.ifEmpty { "/" }
                val children = fetchAllPagesForCid(currentCid, parentNorm)
                val match = children.firstOrNull { it.isDirectory && it.name == seg }
                    ?: children.firstOrNull { it.isDirectory && it.name.equals(seg, ignoreCase = true) }
                    ?: return null
                val resolved = dirCidCache["$sourceKey:${match.path}"]
                    ?: match.extraUri?.removePrefix(CLOUD_ID_PREFIX)?.trim()
                    ?: return null
                currentCid = resolved
            }
            currentVirtual = nextVirtual
        }
        return currentCid
    }

    private suspend fun fetchAllPagesForCid(cid: String, parentPath: String): List<VfsFile> {
        val allItems = ArrayList<VfsFile>()
        var offset = 0
        for (pageIdx in 0 until MAX_PAGES) {
            val page = fetchSinglePageWithFallback(
                cid = cid,
                offset = offset,
                limit = PAGE_SIZE,
                parentPath = parentPath
            )
            if (!page.state) {
                if (pageIdx == 0) {
                    throw IOException(format115Error(page.errNo, page.errorMsg))
                }
                break
            }
            page.directoryIdsByPath.forEach { (p, id) -> dirCidCache["$sourceKey:$p"] = id }
            allItems.addAll(page.items)

            if (page.items.size < PAGE_SIZE) break
            offset += page.items.size
            if (page.totalCount > 0 && offset >= page.totalCount) break
        }
        return allItems.sortedWith(
            compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    private suspend fun fetchSinglePageWithFallback(
        cid: String,
        offset: Int,
        limit: Int,
        parentPath: String
    ): Pan115FilesPage {
        val encodedCid = URLEncoder.encode(cid, "UTF-8")
        CloudRateLimiter.acquire("pan115", CloudRateLimiter.PAN115_INTERVAL_MS)
        val primaryUrl =
            "$FILES_PRIMARY_ENDPOINT?aid=1&cid=$encodedCid&o=file_name&asc=1&offset=$offset&show_dir=1&limit=$limit&natsort=1&format=json"
        val primaryPage = executeFilesGet(primaryUrl, parentPath)
        if (primaryPage.state) {
            return primaryPage
        }
        // Auth errors (e.g. errNo == 99) should fail fast without hitting fallback
        if (primaryPage.errNo == 99) {
            return primaryPage
        }
        // Fallback to aps.115.com/natsort/files.php when state == false or errNo == 20130827
        CloudRateLimiter.acquire("pan115", CloudRateLimiter.PAN115_INTERVAL_MS)
        val fallbackUrl =
            "$FILES_NATSORT_FALLBACK_ENDPOINT?aid=1&cid=$encodedCid&o=file_name&asc=1&offset=$offset&show_dir=1&limit=$limit&format=json"
        return executeFilesGet(fallbackUrl, parentPath)
    }

    private fun executeFilesGet(url: String, parentPath: String): Pan115FilesPage {
        val req = Request.Builder().url(url).get().apply {
            buildCommonHeaders().forEach { (k, v) -> header(k, v) }
        }.build()

        return httpClient.newCall(req).execute().use { resp ->
            captureSetCookies(resp.headers("Set-Cookie"))
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful && body.isBlank()) {
                throw IOException("115网盘请求失败: HTTP ${resp.code}")
            }
            parseFilesResponse(body, parentPath)
        }
    }

    override suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget? =
        withContext(Dispatchers.IO) {
            val pickCode = resolvePickCode(path, fileName) ?: return@withContext null
            val encodedPick = URLEncoder.encode(pickCode, "UTF-8")

            // 1. Primary original binary stream endpoint
            CloudRateLimiter.acquire("pan115-dl", 300L)
            val dlUrl = "$DOWNLOAD_ENDPOINT?pickcode=$encodedPick"
            val dlTarget = executeResolveGet(dlUrl, fileName)
            if (dlTarget != null) return@withContext dlTarget

            // 2. Fallback video play stream endpoint
            CloudRateLimiter.acquire("pan115-dl", 300L)
            val videoUrl = "$VIDEO_PLAY_ENDPOINT?pickcode=$encodedPick"
            executeResolveGet(videoUrl, fileName)
        }

    private suspend fun resolvePickCode(path: String, fileName: String): String? {
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val (pickCode, _) = parseCloudId(path)
            if (pickCode.isNotBlank()) return pickCode
        }
        val normPath = WebDavXmlParser.normalizePath(path)
        val parentPath = normPath.substringBeforeLast('/', "").ifEmpty { "/" }
        val targetName = fileName.ifBlank { normPath.substringAfterLast('/') }
        val siblings = runCatching { listDirectory(parentPath) }.getOrDefault(emptyList())
        val match = siblings.firstOrNull { !it.isDirectory && (it.path == normPath || it.name == targetName) }
            ?: return null
        val extra = match.extraUri ?: return null
        return parseCloudId(extra).first.takeIf { it.isNotBlank() }
    }

    private fun executeResolveGet(url: String, fileName: String): PlayableTarget? {
        val req = Request.Builder().url(url).get().apply {
            buildCommonHeaders().forEach { (k, v) -> header(k, v) }
        }.build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && body.isBlank()) return@use null
                parseDownloadOrVideoResponse(
                    bodyJson = body,
                    cookie = currentCookie(),
                    userAgent = effectiveUa,
                    fileName = fileName,
                    extraHeaders = config.customHeaders
                )
            }
        }.getOrNull()
    }

    override suspend fun readText(path: String, maxBytes: Int): String? = withContext(Dispatchers.IO) {
        val target = resolveDirectTarget(path, path.substringAfterLast('/')) ?: return@withContext null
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
        QuarkCloudVfsProvider.openHttpRangeSeekable(httpClient, target)
    }

    private fun format115Error(errNo: Int, msg: String): String {
        if (errNo == 99 || msg.contains("登录", ignoreCase = true) || msg.contains("login", ignoreCase = true)) {
            return "115网盘登录已过期 (errNo=$errNo)，请重新扫码或网页登录"
        }
        return "115网盘访问异常: ${msg.ifBlank { "errNo=$errNo" }}"
    }

    companion object {
        const val CLOUD_ID_PREFIX = "cloudid:"
        const val DEFAULT_DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val REFERER_115 = "https://115.com/"
        private const val FILES_PRIMARY_ENDPOINT = "https://webapi.115.com/files"
        private const val FILES_NATSORT_FALLBACK_ENDPOINT = "https://aps.115.com/natsort/files.php"
        private const val DOWNLOAD_ENDPOINT = "https://webapi.115.com/files/download"
        private const val VIDEO_PLAY_ENDPOINT = "https://webapi.115.com/files/video"
        private const val PAGE_SIZE = 200
        private const val MAX_PAGES = 20
        private val json = Json { ignoreUnknownKeys = true }

        private val dirCidCache = ConcurrentHashMap<String, String>()
        private val liveCookieMap = ConcurrentHashMap<String, String>()

        /**
         * Returns `(pickCode, fid)` from `"cloudid:<pickCode>|<fid>"`.
         */
        internal fun parseCloudId(raw: String): Pair<String, String> {
            val clean = raw.removePrefix(CLOUD_ID_PREFIX).substringBefore('/').trim()
            val pickCode = clean.substringBefore('|').trim()
            val fid = clean.substringAfter('|', "").trim()
            return pickCode to fid
        }

        internal fun buildPlaybackHeaders(
            cookie: String,
            userAgent: String = DEFAULT_DESKTOP_UA,
            extraHeaders: Map<String, String> = emptyMap()
        ): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            if (cookie.isNotBlank()) {
                map["Cookie"] = cookie
            }
            map["User-Agent"] = userAgent.ifBlank { DEFAULT_DESKTOP_UA }
            map["Referer"] = REFERER_115
            map.putAll(extraHeaders)
            return map
        }

        internal fun parseFilesResponse(bodyJson: String, parentPath: String): Pan115FilesPage {
            if (bodyJson.isBlank()) {
                return Pan115FilesPage(false, -1, "115网盘返回空响应", 0, emptyList(), emptyMap())
            }
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }
                .getOrElse {
                    return Pan115FilesPage(false, -1, "115网盘响应解析失败", 0, emptyList(), emptyMap())
                }

            val state = root.bool("state")
            val errNo = root.int("errNo").let { if (it != 0) it else root.int("errCode") }
            val errorMsg = root.str("error").ifBlank { root.str("error_msg") }
            val totalCount = root.int("count")
            if (!state) {
                return Pan115FilesPage(false, errNo, errorMsg, totalCount, emptyList(), emptyMap())
            }

            val dataArr = root["data"] as? JsonArray ?: JsonArray(emptyList())
            val normParent = WebDavXmlParser.normalizePath(parentPath)
            val items = ArrayList<VfsFile>(dataArr.size)
            val dirIds = LinkedHashMap<String, String>()

            for (el in dataArr) {
                val obj = el as? JsonObject ?: continue
                val name = obj.str("n").ifBlank { obj.str("fn") }
                if (name.isBlank()) continue

                // Classic 115 distinction:
                // - A directory has "cid" (folder ID) and NO "fid"
                // - A file has "fid" (file ID), "cid" (parent folder ID), and "pc" (pick_code)
                val fid = obj.str("fid")
                val cid = obj.str("cid")
                val isFile = fid.isNotBlank() && fid != "0"
                val isDir = !isFile && cid.isNotBlank()
                if (!isFile && !isDir) continue

                val childPath = if (normParent == "/") "/$name" else "$normParent/$name"
                val rawTs = obj.long("te").let { if (it > 0L) it else obj.long("t") }
                val modifiedAt = if (rawTs in 1L..9_999_999_999L) rawTs * 1000L else rawTs

                if (isDir) {
                    dirIds[childPath] = cid
                    items += VfsFile(
                        name = name,
                        path = childPath,
                        isDirectory = true,
                        size = 0L,
                        modifiedAt = modifiedAt,
                        mimeType = "inode/directory",
                        extraUri = "$CLOUD_ID_PREFIX$cid"
                    )
                } else {
                    val pickCode = obj.str("pc")
                    val size = obj.long("s")
                    items += VfsFile(
                        name = name,
                        path = childPath,
                        isDirectory = false,
                        size = size,
                        modifiedAt = modifiedAt,
                        mimeType = MediaExtensions.mimeTypeFor(name),
                        extraUri = "$CLOUD_ID_PREFIX${pickCode}|$fid"
                    )
                }
            }

            return Pan115FilesPage(
                state = true,
                errNo = 0,
                errorMsg = "",
                totalCount = totalCount,
                items = items,
                directoryIdsByPath = dirIds
            )
        }

        internal fun parseDownloadOrVideoResponse(
            bodyJson: String,
            cookie: String,
            userAgent: String = DEFAULT_DESKTOP_UA,
            fileName: String = "",
            extraHeaders: Map<String, String> = emptyMap()
        ): PlayableTarget? {
            if (bodyJson.isBlank()) return null
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }.getOrNull() ?: return null
            if (root.containsKey("state") && !root.bool("state")) return null

            var resolvedUrl = root.str("file_url")
                .ifBlank { extractVideoUrl(root["video_url"]) }
                .ifBlank { root.str("url") }

            if (resolvedUrl.isBlank()) {
                val dataEl = root["data"]
                if (dataEl is JsonObject) {
                    resolvedUrl = dataEl.str("file_url")
                        .ifBlank { dataEl.str("url") }
                        .ifBlank { extractVideoUrl(dataEl["video_url"]) }
                    if (resolvedUrl.isBlank()) {
                        for ((_, entryVal) in dataEl) {
                            val entryObj = entryVal as? JsonObject ?: continue
                            val nestedUrlEl = entryObj["url"]
                            val nestedUrl = when (nestedUrlEl) {
                                is JsonPrimitive -> nestedUrlEl.content
                                is JsonObject -> nestedUrlEl.str("url")
                                else -> ""
                            }
                            if (nestedUrl.startsWith("http", ignoreCase = true)) {
                                resolvedUrl = nestedUrl
                                break
                            }
                        }
                    }
                }
            }

            if (resolvedUrl.isBlank()) {
                resolvedUrl = extractVideoUrl(root["definition_list"])
            }

            resolvedUrl = resolvedUrl.trim()
            if (resolvedUrl.isBlank() || !resolvedUrl.startsWith("http", ignoreCase = true)) {
                return null
            }

            val resolvedTitle = fileName.ifBlank { root.str("file_name") }
            val mimeType = if (resolvedUrl.contains(".m3u8", ignoreCase = true)) {
                "application/x-mpegURL"
            } else {
                MediaExtensions.mimeTypeFor(resolvedTitle)
            }
            return PlayableTarget(
                url = resolvedUrl,
                headers = buildPlaybackHeaders(cookie, userAgent, extraHeaders),
                title = resolvedTitle,
                mimeType = mimeType
            )
        }

        private fun extractVideoUrl(el: JsonElement?): String = when (el) {
            is JsonPrimitive -> el.content.takeUnless { it == "null" }.orEmpty()
            is JsonArray -> {
                el.mapNotNull { it as? JsonObject }
                    .filter { it.str("url").startsWith("http", ignoreCase = true) }
                    .maxByOrNull { it.int("height") * 10_000 + it.int("bit_rate") }
                    ?.str("url")
                    .orEmpty()
            }
            is JsonObject -> {
                el.str("url").ifBlank {
                    el.entries
                        .mapNotNull { (_, v) ->
                            when (v) {
                                is JsonPrimitive -> v.content.takeIf { it.startsWith("http", ignoreCase = true) }
                                is JsonObject -> v.str("url").takeIf { it.startsWith("http", ignoreCase = true) }
                                else -> null
                            }
                        }
                        .lastOrNull()
                        .orEmpty()
                }
            }
            else -> ""
        }
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()

private fun JsonObject.int(key: String): Int =
    (this[key] as? JsonPrimitive)?.intOrNull
        ?: (this[key] as? JsonPrimitive)?.content?.toIntOrNull()
        ?: 0

private fun JsonObject.long(key: String): Long =
    (this[key] as? JsonPrimitive)?.longOrNull
        ?: (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
        ?: 0L

private fun JsonObject.bool(key: String): Boolean {
    val prim = this[key] as? JsonPrimitive ?: return false
    return prim.booleanOrNull ?: (prim.content == "1" || prim.content.equals("true", ignoreCase = true))
}
