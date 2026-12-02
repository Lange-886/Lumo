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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal data class QuarkSortPage(
    val total: Int,
    val items: List<VfsFile>,
    val directoryIdsByPath: Map<String, String>
)

class QuarkCloudVfsProvider(
    private val config: SourceConfig,
    private val httpClient: OkHttpClient
) : VfsProvider {

    private val effectiveUa: String = config.userAgent.trim().ifBlank { DEFAULT_DESKTOP_UA }
    private val rootFid: String = config.rootFolderId.trim().ifBlank { "0" }
    private val cookieSessionKey: String = config.authCookie.trim().hashCode().toString()
    private val sourceKey: String = "quark:${cookieSessionKey}:$rootFid"

    init {
        val initial = config.authCookie.trim()
        if (initial.isNotEmpty()) {
            liveCookieMap.putIfAbsent(cookieSessionKey, initial)
        }
        dirFidCache["$sourceKey:/"] = rootFid
    }

    private fun currentCookie(): String =
        liveCookieMap[cookieSessionKey]?.takeIf { it.isNotBlank() } ?: config.authCookie.trim()

    private fun captureSetCookies(setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        val merged = mergeCookieHeader(currentCookie(), setCookieHeaders)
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
        headers["Referer"] = REFERER_QUARK
        headers["Origin"] = ORIGIN_QUARK
        headers["Accept"] = "application/json, text/plain, */*"
        headers.putAll(config.customHeaders)
        return headers
    }

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (currentCookie().isBlank()) {
                throw IOException("请先使用内置网页登录夸克网盘，或手动填写 Cookie")
            }
            CloudRateLimiter.acquire("quark", CloudRateLimiter.QUARK_INTERVAL_MS)
            val encodedFid = URLEncoder.encode(rootFid, "UTF-8")
            val url = "$SORT_ENDPOINT?pr=ucpro&fr=pc&pdir_fid=$encodedFid&_page=1&_size=20&_fetch_total=1&_sort=file_type:asc,file_name:asc"
            val req = Request.Builder().url(url).get().apply {
                buildCommonHeaders().forEach { (k, v) -> header(k, v) }
            }.build()

            httpClient.newCall(req).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    throw IOException("夸克网盘登录已过期或拒绝访问 (HTTP ${resp.code})，请重新登录")
                }
                if (!resp.isSuccessful) {
                    throw IOException("夸克网盘连接失败: HTTP ${resp.code}")
                }
                val page = parseSortResponse(body, "/")
                page.directoryIdsByPath.forEach { (p, id) -> dirFidCache["$sourceKey:$p"] = id }
                val count = if (page.total > 0) page.total else page.items.size
                "夸克网盘连接成功，当前目录共 $count 项"
            }
        }
    }

    suspend fun listDirectoryByFid(folderId: String, virtualPath: String = "/"): List<VfsFile> =
        withContext(Dispatchers.IO) {
            if (currentCookie().isBlank()) {
                throw IOException("夸克网盘未登录，请先完成扫码或账号登录")
            }
            val normPath = WebDavXmlParser.normalizePath(virtualPath)
            val targetFid = folderId.trim().ifBlank { "0" }
            fetchAllPagesForFid(targetFid, normPath)
        }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        if (currentCookie().isBlank()) {
            throw IOException("夸克网盘未登录，请先完成扫码或账号登录")
        }
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val fid = extractFidFromCloudId(path)
            return@withContext fetchAllPagesForFid(fid, "/")
        }
        val normPath = WebDavXmlParser.normalizePath(path)
        val fid = resolveFolderId(normPath)
            ?: return@withContext emptyList()
        fetchAllPagesForFid(fid, normPath)
    }

    private suspend fun resolveFolderId(normPath: String): String? {
        if (normPath == "/") return rootFid
        dirFidCache["$sourceKey:$normPath"]?.let { return it }

        val segments = normPath.trim('/').split('/').filter { it.isNotEmpty() }
        var currentFid = rootFid
        var currentVirtual = ""
        for (seg in segments) {
            val nextVirtual = "$currentVirtual/$seg"
            val cached = dirFidCache["$sourceKey:$nextVirtual"]
            if (cached != null) {
                currentFid = cached
            } else {
                val parentNorm = currentVirtual.ifEmpty { "/" }
                val children = fetchAllPagesForFid(currentFid, parentNorm)
                val match = children.firstOrNull { it.isDirectory && it.name == seg }
                    ?: children.firstOrNull { it.isDirectory && it.name.equals(seg, ignoreCase = true) }
                    ?: return null
                val resolved = dirFidCache["$sourceKey:${match.path}"]
                    ?: match.extraUri?.let { extractFidFromCloudId(it) }
                    ?: return null
                currentFid = resolved
            }
            currentVirtual = nextVirtual
        }
        return currentFid
    }

    private suspend fun fetchAllPagesForFid(fid: String, parentPath: String): List<VfsFile> {
        val allItems = ArrayList<VfsFile>()
        val encodedFid = URLEncoder.encode(fid, "UTF-8")
        for (page in 1..MAX_PAGES) {
            CloudRateLimiter.acquire("quark", CloudRateLimiter.QUARK_INTERVAL_MS)
            val url = "$SORT_ENDPOINT?pr=ucpro&fr=pc&pdir_fid=$encodedFid&_page=$page&_size=$PAGE_SIZE&_fetch_total=1&_sort=file_type:asc,file_name:asc"
            val req = Request.Builder().url(url).get().apply {
                buildCommonHeaders().forEach { (k, v) -> header(k, v) }
            }.build()

            val parsedPage = httpClient.newCall(req).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && body.isBlank()) {
                    throw IOException("夸克目录读取失败: HTTP ${resp.code}")
                }
                parseSortResponse(body, parentPath)
            }
            parsedPage.directoryIdsByPath.forEach { (p, id) -> dirFidCache["$sourceKey:$p"] = id }
            allItems.addAll(parsedPage.items)

            if (parsedPage.items.size < PAGE_SIZE) break
            if (parsedPage.total > 0 && allItems.size >= parsedPage.total) break
        }
        return allItems.sortedWith(
            compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    override suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget? =
        withContext(Dispatchers.IO) {
            val fid = resolveFileFid(path, fileName) ?: return@withContext null
            val payload = buildJsonObject {
                putJsonArray("fids") { add(JsonPrimitive(fid)) }
            }.toString()

            val primary = requestDownloadTarget(DOWNLOAD_ENDPOINT_PRIMARY, payload, fileName)
            if (primary != null) return@withContext primary

            requestDownloadTarget(DOWNLOAD_ENDPOINT_FALLBACK, payload, fileName)
        }

    private suspend fun resolveFileFid(path: String, fileName: String): String? {
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            return extractFidFromCloudId(path).takeIf { it.isNotBlank() }
        }
        val normPath = WebDavXmlParser.normalizePath(path)
        val parentPath = normPath.substringBeforeLast('/', "").ifEmpty { "/" }
        val targetName = fileName.ifBlank { normPath.substringAfterLast('/') }
        val siblings = runCatching { listDirectory(parentPath) }.getOrDefault(emptyList())
        val match = siblings.firstOrNull { !it.isDirectory && (it.path == normPath || it.name == targetName) }
            ?: return null
        return match.extraUri?.let { extractFidFromCloudId(it) }?.takeIf { it.isNotBlank() }
    }

    private suspend fun requestDownloadTarget(
        endpointUrl: String,
        payloadJson: String,
        fileName: String
    ): PlayableTarget? {
        CloudRateLimiter.acquire("quark-dl", 200L)
        val reqBody = payloadJson.toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url(endpointUrl)
            .post(reqBody)
            .apply { buildCommonHeaders().forEach { (k, v) -> header(k, v) } }
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                captureSetCookies(resp.headers("Set-Cookie"))
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful && body.isBlank()) return@use null
                parseDownloadResponse(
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
        openHttpRangeSeekable(httpClient, target)
    }

    companion object {
        const val CLOUD_ID_PREFIX = "cloudid:"
        const val DEFAULT_DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val REFERER_QUARK = "https://pan.quark.cn/"
        private const val ORIGIN_QUARK = "https://pan.quark.cn"
        private const val SORT_ENDPOINT = "https://drive-pc.quark.cn/1/clouddrive/file/sort"
        private const val DOWNLOAD_ENDPOINT_PRIMARY =
            "https://drive-pc.quark.cn/1/clouddrive/file/download?pr=ucpro&fr=pc"
        private const val DOWNLOAD_ENDPOINT_FALLBACK =
            "https://drive.quark.cn/1/clouddrive/file/download?pr=ucpro&fr=pc"
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 20
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        private val dirFidCache = ConcurrentHashMap<String, String>()
        private val liveCookieMap = ConcurrentHashMap<String, String>()

        internal fun extractFidFromCloudId(raw: String): String =
            raw.removePrefix(CLOUD_ID_PREFIX).substringBefore('/').substringBefore('|').trim()

        internal fun mergeCookieHeader(baseCookie: String, setCookies: List<String>): String {
            val map = LinkedHashMap<String, String>()
            baseCookie.split(';').forEach { pair ->
                val trimmed = pair.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val k = trimmed.substring(0, eq).trim()
                    val v = trimmed.substring(eq + 1).trim()
                    if (k.isNotEmpty()) map[k] = v
                }
            }
            for (sc in setCookies) {
                val firstPart = sc.substringBefore(';').trim()
                val eq = firstPart.indexOf('=')
                if (eq > 0) {
                    val k = firstPart.substring(0, eq).trim()
                    val v = firstPart.substring(eq + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty() && !v.equals("deleted", ignoreCase = true)) {
                        map[k] = v
                    }
                }
            }
            return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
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
            map["Referer"] = REFERER_QUARK
            map.putAll(extraHeaders)
            return map
        }

        internal fun parseSortResponse(bodyJson: String, parentPath: String): QuarkSortPage {
            if (bodyJson.isBlank()) throw IOException("夸克网盘返回空响应")
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }
                .getOrElse { throw IOException("夸克网盘响应格式异常") }

            val status = root["status"]?.jsonPrimitive?.intOrNull ?: 200
            val code = root["code"]?.jsonPrimitive?.intOrNull ?: -1
            val message = root["message"]?.jsonPrimitive?.content.orEmpty()
            if (status == 401 || status == 403 || code == 401 || code == 13001 || code == 31001) {
                throw IOException("夸克网盘登录已失效 (${message.ifBlank { "code=$code" }})，请重新登录")
            }
            if (status != 200 || code != 0) {
                throw IOException("夸克网盘接口返回错误: ${message.ifBlank { "status=$status, code=$code" }}")
            }

            val total = root["metadata"]?.let { it as? JsonObject }
                ?.get("_total")?.jsonPrimitive?.intOrNull ?: 0
            val dataObj = root["data"] as? JsonObject
            val listArr = dataObj?.get("list") as? JsonArray ?: JsonArray(emptyList())

            val normParent = WebDavXmlParser.normalizePath(parentPath)
            val items = ArrayList<VfsFile>(listArr.size)
            val dirMap = LinkedHashMap<String, String>()

            for (el in listArr) {
                val obj = el as? JsonObject ?: continue
                val fid = obj.str("fid")
                val fileName = obj.str("file_name")
                if (fid.isBlank() || fileName.isBlank()) continue

                val isDir = obj.boolOrNull("dir") ?: (obj.boolOrNull("file") == false)
                val size = if (isDir) 0L else obj.long("size")
                val rawTime = obj.long("updated_at").let {
                    if (it == 0L) obj.long("created_at") else it
                }
                val modifiedAt = if (rawTime in 1L..9_999_999_999L) rawTime * 1000L else rawTime
                val childPath = if (normParent == "/") "/$fileName" else "$normParent/$fileName"

                if (isDir) {
                    dirMap[childPath] = fid
                }
                items += VfsFile(
                    name = fileName,
                    path = childPath,
                    isDirectory = isDir,
                    size = size,
                    modifiedAt = modifiedAt,
                    mimeType = if (isDir) "inode/directory" else MediaExtensions.mimeTypeFor(fileName),
                    extraUri = "$CLOUD_ID_PREFIX$fid"
                )
            }
            return QuarkSortPage(total = total, items = items, directoryIdsByPath = dirMap)
        }

        internal fun parseDownloadResponse(
            bodyJson: String,
            cookie: String,
            userAgent: String = DEFAULT_DESKTOP_UA,
            fileName: String = "",
            extraHeaders: Map<String, String> = emptyMap()
        ): PlayableTarget? {
            if (bodyJson.isBlank()) return null
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }.getOrNull() ?: return null
            val status = root["status"]?.jsonPrimitive?.intOrNull ?: 200
            val code = root["code"]?.jsonPrimitive?.intOrNull ?: 0
            if (status != 200 || code != 0) return null

            val dataEl: JsonElement? = root["data"]
            val firstObj: JsonObject? = when (dataEl) {
                is JsonArray -> dataEl.firstOrNull() as? JsonObject
                is JsonObject -> (dataEl["list"] as? JsonArray)?.firstOrNull() as? JsonObject ?: dataEl
                else -> null
            }
            val downloadUrl = firstObj?.str("download_url").orEmpty().trim()
            if (downloadUrl.isBlank()) return null

            val resolvedTitle = fileName.ifBlank { firstObj?.str("file_name").orEmpty() }
            return PlayableTarget(
                url = downloadUrl,
                headers = buildPlaybackHeaders(cookie, userAgent, extraHeaders),
                title = resolvedTitle,
                mimeType = MediaExtensions.mimeTypeFor(resolvedTitle)
            )
        }

        internal fun openHttpRangeSeekable(
            httpClient: OkHttpClient,
            target: PlayableTarget
        ): SeekableStream? {
            val probeReq = Request.Builder()
                .url(target.url)
                .get()
                .header("Range", "bytes=0-0")
                .apply { target.headers.forEach { (k, v) -> header(k, v) } }
                .build()

            val (size, contentType) = runCatching {
                httpClient.newCall(probeReq).execute().use { resp ->
                    val contentRange = resp.header("Content-Range").orEmpty()
                    val totalFromRange = contentRange.substringAfter('/', "").trim().toLongOrNull()
                    val len = totalFromRange ?: resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val ct = resp.header("Content-Type") ?: (target.mimeType ?: "application/octet-stream")
                    len to ct
                }
            }.getOrDefault(-1L to (target.mimeType ?: "application/octet-stream"))

            if (size <= 0L) return null

            return object : SeekableStream {
                override val size: Long = size
                override val contentType: String = contentType

                override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
                    if (offset >= size) return -1
                    val end = (offset + length - 1).coerceAtMost(size - 1)
                    val req = Request.Builder()
                        .url(target.url)
                        .get()
                        .header("Range", "bytes=$offset-$end")
                        .apply { target.headers.forEach { (k, v) -> header(k, v) } }
                        .build()

                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful && resp.code != 206) {
                            throw IOException("Cloud Range GET failed: HTTP ${resp.code}")
                        }
                        val stream = resp.body?.byteStream() ?: return -1
                        var total = 0
                        while (total < length) {
                            val r = stream.read(buffer, bufferOffset + total, length - total)
                            if (r <= 0) break
                            total += r
                        }
                        return if (total == 0) -1 else total
                    }
                }

                override fun close() = Unit
            }
        }
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()

private fun JsonObject.long(key: String): Long =
    (this[key] as? JsonPrimitive)?.longOrNull
        ?: (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
        ?: 0L

private fun JsonObject.boolOrNull(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.booleanOrNull
