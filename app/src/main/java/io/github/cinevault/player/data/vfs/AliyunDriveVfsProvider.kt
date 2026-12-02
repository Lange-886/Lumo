package io.github.cinevault.player.data.vfs

import io.github.cinevault.player.data.model.SourceConfig
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class AliyunExtractedToken(
    val refreshToken: String,
    val accessToken: String = "",
    val defaultDriveId: String = "",
    val resourceDriveId: String = "",
    val nickName: String = ""
)

internal data class AliyunFileListPage(
    val items: List<VfsFile>,
    val nextMarker: String,
    val directoryIdsByPath: Map<String, String>
)

private data class AliyunSessionState(
    val accessToken: String,
    val refreshToken: String,
    val driveId: String,
    val isOpenApi: Boolean = false,
    val expiresAtMs: Long = 0L
)

class AliyunDriveVfsProvider(
    private val config: SourceConfig,
    private val httpClient: OkHttpClient
) : VfsProvider {

    private val effectiveUa: String = config.userAgent.trim().ifBlank { DEFAULT_DESKTOP_UA }
    private val rootFolderId: String = config.rootFolderId.trim().ifBlank { "root" }
    private val preferResourceDrive: Boolean = config.presetTag != "ALIYUN_BACKUP"
    private val accountKey: String =
        (config.refreshToken.trim().ifBlank { config.accessToken.trim() }).hashCode().toString()
    private val sourceKey: String =
        "aliyun:$accountKey:${config.driveId.trim().ifBlank { config.presetTag }}:$rootFolderId"

    init {
        dirFileIdCache["$sourceKey:/"] = rootFolderId
    }

    private fun tokenMutex(): Mutex = sessionMutexes.computeIfAbsent(accountKey) { Mutex() }

    private suspend fun ensureSession(forceRefresh: Boolean = false): AliyunSessionState =
        tokenMutex().withLock {
            val now = System.currentTimeMillis()
            val cached = sessionCache[accountKey]
            val currentRefresh = cached?.refreshToken?.takeIf { it.isNotBlank() }
                ?: config.refreshToken.trim()
            val currentAccess = cached?.accessToken?.takeIf { it.isNotBlank() }
                ?: config.accessToken.trim()
            val configuredDrive = config.driveId.trim()

            if (!forceRefresh && currentAccess.isNotBlank()) {
                val notExpired = cached == null || cached.expiresAtMs == 0L || now < cached.expiresAtMs
                if (notExpired) {
                    val knownDrive = configuredDrive.ifBlank { cached?.driveId.orEmpty() }
                    if (knownDrive.isNotBlank()) {
                        val ready = AliyunSessionState(
                            accessToken = currentAccess,
                            refreshToken = currentRefresh,
                            driveId = knownDrive,
                            isOpenApi = cached?.isOpenApi ?: false,
                            expiresAtMs = cached?.expiresAtMs ?: (now + 3600_000L)
                        )
                        sessionCache[accountKey] = ready
                        return@withLock ready
                    }
                    // Discover driveId using current accessToken
                    val discovered = discoverDriveId(currentAccess)
                    if (discovered != null) {
                        val (resolvedDrive, isOpen) = discovered
                        val ready = AliyunSessionState(
                            accessToken = currentAccess,
                            refreshToken = currentRefresh,
                            driveId = resolvedDrive,
                            isOpenApi = isOpen,
                            expiresAtMs = cached?.expiresAtMs ?: (now + 3600_000L)
                        )
                        sessionCache[accountKey] = ready
                        return@withLock ready
                    }
                }
            }

            if (currentRefresh.isBlank()) {
                if (currentAccess.isBlank()) {
                    throw IOException("请先使用内置网页登录阿里云盘，或填写 Refresh Token")
                }
                throw IOException("阿里云盘 Access Token 已过期，请重新登录或补充 Refresh Token")
            }

            val refreshed = refreshAccessToken(currentRefresh, configuredDrive)
            sessionCache[accountKey] = refreshed
            refreshed
        }

    private fun refreshAccessToken(refreshToken: String, explicitDriveId: String): AliyunSessionState {
        val payload = buildJsonObject {
            put("refresh_token", refreshToken)
            put("grant_type", "refresh_token")
        }.toString()

        // 1. Try Web auth endpoint
        for (url in listOf(WEB_TOKEN_REFRESH_PRIMARY, WEB_TOKEN_REFRESH_FALLBACK)) {
            val parsed = executeTokenPost(url, payload, isOpenApi = false)
            if (parsed != null) {
                val chosenDrive = explicitDriveId.ifBlank {
                    chooseDriveId(parsed.first, parsed.second, preferResourceDrive)
                }.ifBlank {
                    discoverDriveId(parsed.third.accessToken)?.first.orEmpty()
                }
                if (chosenDrive.isBlank()) {
                    throw IOException("未能获取阿里云盘 Drive ID，请检查账号状态")
                }
                return parsed.third.copy(driveId = chosenDrive)
            }
        }

        // 2. Try OpenAPI OAuth endpoint
        val openParsed = executeTokenPost(OPENAPI_TOKEN_REFRESH, payload, isOpenApi = true)
        if (openParsed != null) {
            val chosenDrive = explicitDriveId.ifBlank {
                chooseDriveId(openParsed.first, openParsed.second, preferResourceDrive)
            }.ifBlank {
                discoverDriveId(openParsed.third.accessToken)?.first.orEmpty()
            }
            if (chosenDrive.isBlank()) {
                throw IOException("未能获取阿里云盘 OpenAPI Drive ID")
            }
            return openParsed.third.copy(driveId = chosenDrive, isOpenApi = true)
        }

        throw IOException("阿里云盘 Refresh Token 无效或已过期，请重新使用内置网页登录")
    }

    private fun executeTokenPost(
        url: String,
        payloadJson: String,
        isOpenApi: Boolean
    ): Triple<String, String, AliyunSessionState>? {
        val req = Request.Builder()
            .url(url)
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", effectiveUa)
            .header("Referer", REFERER_ALIYUN)
            .header("Origin", ORIGIN_ALIYUN)
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful || body.isBlank()) return@use null
                val obj = json.parseToJsonElement(body).jsonObject
                val access = obj.str("access_token")
                if (access.isBlank()) return@use null
                val nextRefresh = obj.str("refresh_token").ifBlank {
                    config.refreshToken.trim()
                }
                val defaultDrive = obj.str("default_drive_id")
                val resourceDrive = obj.str("resource_drive_id")
                val expiresSec = obj.long("expires_in").let { if (it > 120L) it - 60L else 3600L }
                val state = AliyunSessionState(
                    accessToken = access,
                    refreshToken = nextRefresh,
                    driveId = "",
                    isOpenApi = isOpenApi,
                    expiresAtMs = System.currentTimeMillis() + expiresSec * 1000L
                )
                Triple(defaultDrive, resourceDrive, state)
            }
        }.getOrNull()
    }

    private fun discoverDriveId(accessToken: String): Pair<String, Boolean>? {
        // 1. Web user/get
        for (url in listOf("https://user.aliyundrive.com/v2/user/get", "https://api.aliyundrive.com/v2/user/get")) {
            val req = Request.Builder()
                .url(url)
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .apply { buildWebHeaders(accessToken).forEach { (k, v) -> header(k, v) } }
                .build()
            val res = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val drive = chooseDriveId(
                        defaultDriveId = obj.str("default_drive_id"),
                        resourceDriveId = obj.str("resource_drive_id"),
                        preferResource = preferResourceDrive
                    )
                    drive.takeIf { it.isNotBlank() }?.let { it to false }
                }
            }.getOrNull()
            if (res != null) return res
        }

        // 2. OpenAPI getDriveInfo
        val openReq = Request.Builder()
            .url("https://openapi.alipan.com/adrive/v1.0/user/getDriveInfo")
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $accessToken")
            .header("User-Agent", effectiveUa)
            .build()
        return runCatching {
            httpClient.newCall(openReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val drive = chooseDriveId(
                    defaultDriveId = obj.str("default_drive_id").ifBlank { obj.str("backup_drive_id") },
                    resourceDriveId = obj.str("resource_drive_id"),
                    preferResource = preferResourceDrive
                )
                drive.takeIf { it.isNotBlank() }?.let { it to true }
            }
        }.getOrNull()
    }

    private fun buildWebHeaders(accessToken: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Authorization"] = "Bearer $accessToken"
        map["Referer"] = REFERER_ALIYUN
        map["Origin"] = ORIGIN_ALIYUN
        map["X-Canary"] = CANARY_HEADER
        map["User-Agent"] = effectiveUa
        map.putAll(config.customHeaders)
        return map
    }

    private fun buildOpenApiHeaders(accessToken: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Authorization"] = "Bearer $accessToken"
        map["User-Agent"] = effectiveUa
        map.putAll(config.customHeaders)
        return map
    }

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val session = ensureSession()
            val page = fetchSingleListPage(
                session = session,
                folderId = rootFolderId,
                marker = "",
                limit = 20,
                parentPath = "/"
            )
            page.directoryIdsByPath.forEach { (p, id) -> dirFileIdCache["$sourceKey:$p"] = id }
            "阿里云盘连接成功 (Drive ${session.driveId})，当前目录发现 ${page.items.size} 项"
        }
    }

    suspend fun listDirectoryByFolderId(folderId: String, virtualPath: String = "/"): List<VfsFile> =
        withContext(Dispatchers.IO) {
            val normPath = WebDavXmlParser.normalizePath(virtualPath)
            fetchAllPagesForFolderId(folderId.trim().ifBlank { "root" }, normPath)
        }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val (_, fileId) = parseCloudId(path, config.driveId)
            return@withContext fetchAllPagesForFolderId(fileId.ifBlank { "root" }, "/")
        }
        val normPath = WebDavXmlParser.normalizePath(path)
        val folderId = resolveFolderId(normPath) ?: return@withContext emptyList()
        fetchAllPagesForFolderId(folderId, normPath)
    }

    private suspend fun resolveFolderId(normPath: String): String? {
        if (normPath == "/") return rootFolderId
        dirFileIdCache["$sourceKey:$normPath"]?.let { return it }

        val segments = normPath.trim('/').split('/').filter { it.isNotEmpty() }
        var currentFolderId = rootFolderId
        var currentVirtual = ""
        for (seg in segments) {
            val nextVirtual = "$currentVirtual/$seg"
            val cached = dirFileIdCache["$sourceKey:$nextVirtual"]
            if (cached != null) {
                currentFolderId = cached
            } else {
                val parentNorm = currentVirtual.ifEmpty { "/" }
                val children = fetchAllPagesForFolderId(currentFolderId, parentNorm)
                val match = children.firstOrNull { it.isDirectory && it.name == seg }
                    ?: children.firstOrNull { it.isDirectory && it.name.equals(seg, ignoreCase = true) }
                    ?: return null
                val resolved = dirFileIdCache["$sourceKey:${match.path}"]
                    ?: match.extraUri?.let { parseCloudId(it, "").second }
                    ?: return null
                currentFolderId = resolved
            }
            currentVirtual = nextVirtual
        }
        return currentFolderId
    }

    private suspend fun fetchAllPagesForFolderId(folderId: String, parentPath: String): List<VfsFile> {
        var session = ensureSession()
        val allItems = ArrayList<VfsFile>()
        var marker = ""
        for (pageIdx in 0 until MAX_PAGES) {
            val page = try {
                fetchSingleListPage(session, folderId, marker, PAGE_SIZE, parentPath)
            } catch (e: AliyunAuthExpiredException) {
                session = ensureSession(forceRefresh = true)
                fetchSingleListPage(session, folderId, marker, PAGE_SIZE, parentPath)
            }
            page.directoryIdsByPath.forEach { (p, id) -> dirFileIdCache["$sourceKey:$p"] = id }
            allItems.addAll(page.items)
            if (page.nextMarker.isBlank() || page.items.isEmpty()) break
            marker = page.nextMarker
        }
        return allItems.sortedWith(
            compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() }
        )
    }

    private suspend fun fetchSingleListPage(
        session: AliyunSessionState,
        folderId: String,
        marker: String,
        limit: Int,
        parentPath: String
    ): AliyunFileListPage {
        CloudRateLimiter.acquire("aliyun", CloudRateLimiter.ALIYUN_INTERVAL_MS)
        val payload = buildJsonObject {
            put("drive_id", session.driveId)
            put("parent_file_id", folderId)
            put("limit", limit)
            put("all", false)
            put("url_expire_sec", 14400)
            put("fields", "*")
            put("order_by", "name")
            put("order_direction", "ASC")
            if (marker.isNotBlank()) {
                put("marker", marker)
            }
        }.toString()

        if (!session.isOpenApi) {
            val webReq = Request.Builder()
                .url(WEB_LIST_ENDPOINT)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .apply { buildWebHeaders(session.accessToken).forEach { (k, v) -> header(k, v) } }
                .build()
            httpClient.newCall(webReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    return parseFileListResponse(body, session.driveId, parentPath)
                }
                if (resp.code == 401 || body.contains("AccessTokenInvalid") || body.contains("AccessTokenExpired")) {
                    throw AliyunAuthExpiredException()
                }
                // Fall through to OpenAPI endpoint if token is an OpenAPI token
            }
            CloudRateLimiter.acquire("aliyun", CloudRateLimiter.ALIYUN_INTERVAL_MS)
        }

        val openReq = Request.Builder()
            .url(OPENAPI_LIST_ENDPOINT)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .apply { buildOpenApiHeaders(session.accessToken).forEach { (k, v) -> header(k, v) } }
            .build()
        httpClient.newCall(openReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401 || body.contains("AccessTokenInvalid") || body.contains("AccessTokenExpired")) {
                throw AliyunAuthExpiredException()
            }
            if (!resp.isSuccessful) {
                throw IOException("阿里云盘目录读取失败: HTTP ${resp.code} ${extractAliyunErrorMessage(body)}")
            }
            return parseFileListResponse(body, session.driveId, parentPath)
        }
    }

    override suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget? =
        withContext(Dispatchers.IO) {
            var session = ensureSession()
            val (driveId, fileId) = resolveDriveAndFileId(path, fileName, session.driveId)
                ?: return@withContext null

            try {
                resolveTargetWithSession(session, driveId, fileId, fileName)
            } catch (_: AliyunAuthExpiredException) {
                session = ensureSession(forceRefresh = true)
                resolveTargetWithSession(session, driveId, fileId, fileName)
            }
        }

    private suspend fun resolveDriveAndFileId(
        path: String,
        fileName: String,
        fallbackDriveId: String
    ): Pair<String, String>? {
        if (path.startsWith(CLOUD_ID_PREFIX)) {
            val (d, f) = parseCloudId(path, fallbackDriveId)
            if (f.isNotBlank()) return d.ifBlank { fallbackDriveId } to f
        }
        val normPath = WebDavXmlParser.normalizePath(path)
        val parentPath = normPath.substringBeforeLast('/', "").ifEmpty { "/" }
        val targetName = fileName.ifBlank { normPath.substringAfterLast('/') }
        val siblings = runCatching { listDirectory(parentPath) }.getOrDefault(emptyList())
        val match = siblings.firstOrNull { !it.isDirectory && (it.path == normPath || it.name == targetName) }
            ?: return null
        val extra = match.extraUri ?: return null
        val (d, f) = parseCloudId(extra, fallbackDriveId)
        return if (f.isNotBlank()) d.ifBlank { fallbackDriveId } to f else null
    }

    private suspend fun resolveTargetWithSession(
        session: AliyunSessionState,
        driveId: String,
        fileId: String,
        fileName: String
    ): PlayableTarget? {
        val dlPayload = buildJsonObject {
            put("drive_id", driveId)
            put("file_id", fileId)
            put("expire_sec", 14400)
        }.toString()

        // 1. Web get_download_url
        if (!session.isOpenApi) {
            CloudRateLimiter.acquire("aliyun-dl", 200L)
            val webDl = executeTargetPost(
                url = WEB_DOWNLOAD_URL_ENDPOINT,
                payloadJson = dlPayload,
                headers = buildWebHeaders(session.accessToken),
                fileName = fileName
            )
            if (webDl != null) return webDl
        }

        // 2. OpenAPI getDownloadUrl
        CloudRateLimiter.acquire("aliyun-dl", 200L)
        val openDl = executeTargetPost(
            url = OPENAPI_DOWNLOAD_URL_ENDPOINT,
            payloadJson = dlPayload,
            headers = buildOpenApiHeaders(session.accessToken),
            fileName = fileName
        )
        if (openDl != null) return openDl

        // 3. Fallback: live_transcoding highest definition preview URL
        val previewPayload = buildJsonObject {
            put("drive_id", driveId)
            put("file_id", fileId)
            put("category", "live_transcoding")
            put("get_subtitle_info", true)
            put("url_expire_sec", 14400)
        }.toString()

        val previewEndpoint = if (session.isOpenApi) OPENAPI_PREVIEW_ENDPOINT else WEB_PREVIEW_ENDPOINT
        val previewHeaders = if (session.isOpenApi) {
            buildOpenApiHeaders(session.accessToken)
        } else {
            buildWebHeaders(session.accessToken)
        }
        CloudRateLimiter.acquire("aliyun-dl", 200L)
        return executeTargetPost(
            url = previewEndpoint,
            payloadJson = previewPayload,
            headers = previewHeaders,
            fileName = fileName
        )
    }

    private fun executeTargetPost(
        url: String,
        payloadJson: String,
        headers: Map<String, String>,
        fileName: String
    ): PlayableTarget? {
        val req = Request.Builder()
            .url(url)
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401 || body.contains("AccessTokenInvalid") || body.contains("AccessTokenExpired")) {
                throw AliyunAuthExpiredException()
            }
            if (!resp.isSuccessful && body.isBlank()) return null
            return parseDownloadOrPreviewResponse(
                bodyJson = body,
                userAgent = effectiveUa,
                fileName = fileName,
                extraHeaders = config.customHeaders
            )
        }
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

    private class AliyunAuthExpiredException : IOException("Aliyun AccessToken expired")

    companion object {
        const val CLOUD_ID_PREFIX = "cloudid:"
        const val DEFAULT_DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val REFERER_ALIYUN = "https://www.aliyundrive.com/"
        private const val ORIGIN_ALIYUN = "https://www.aliyundrive.com"
        private const val CANARY_HEADER = "client=web,app=adrive,version=v4.9.0"

        private const val WEB_TOKEN_REFRESH_PRIMARY = "https://auth.aliyundrive.com/v2/account/token"
        private const val WEB_TOKEN_REFRESH_FALLBACK = "https://api.aliyundrive.com/token/refresh"
        private const val OPENAPI_TOKEN_REFRESH = "https://openapi.alipan.com/oauth/access_token"

        private const val WEB_LIST_ENDPOINT = "https://api.aliyundrive.com/adrive/v3/file/list"
        private const val OPENAPI_LIST_ENDPOINT = "https://openapi.alipan.com/adrive/v1.0/openFile/list"

        private const val WEB_DOWNLOAD_URL_ENDPOINT = "https://api.aliyundrive.com/v2/file/get_download_url"
        private const val OPENAPI_DOWNLOAD_URL_ENDPOINT =
            "https://openapi.alipan.com/adrive/v1.0/openFile/getDownloadUrl"

        private const val WEB_PREVIEW_ENDPOINT =
            "https://api.aliyundrive.com/v2/file/get_video_preview_play_info"
        private const val OPENAPI_PREVIEW_ENDPOINT =
            "https://openapi.alipan.com/adrive/v1.0/openFile/getVideoPreviewPlayInfo"

        private const val PAGE_SIZE = 200
        private const val MAX_PAGES = 20
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        private val dirFileIdCache = ConcurrentHashMap<String, String>()
        private val sessionCache = ConcurrentHashMap<String, AliyunSessionState>()
        private val sessionMutexes = ConcurrentHashMap<String, Mutex>()

        internal fun chooseDriveId(
            defaultDriveId: String,
            resourceDriveId: String,
            preferResource: Boolean
        ): String = if (preferResource) {
            resourceDriveId.ifBlank { defaultDriveId }
        } else {
            defaultDriveId.ifBlank { resourceDriveId }
        }

        /**
         * Returns `(driveId, fileId)` from `"cloudid:<driveId>|<fileId>"`.
         */
        internal fun parseCloudId(raw: String, fallbackDriveId: String = ""): Pair<String, String> {
            val clean = raw.removePrefix(CLOUD_ID_PREFIX).substringBefore('/').trim()
            return if ('|' in clean) {
                clean.substringBefore('|').trim() to clean.substringAfter('|').trim()
            } else {
                fallbackDriveId to clean
            }
        }

        internal fun buildPlaybackHeaders(
            userAgent: String = DEFAULT_DESKTOP_UA,
            extraHeaders: Map<String, String> = emptyMap()
        ): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            map["Referer"] = REFERER_ALIYUN
            map["User-Agent"] = userAgent.ifBlank { DEFAULT_DESKTOP_UA }
            map.putAll(extraHeaders)
            return map
        }

        /**
         * Parses `window.localStorage.getItem('token')` from either raw JSON or Android WebView's
         * `evaluateJavascript` double-encoded JSON string.
         */
        internal fun extractTokenFromLocalStorage(rawValue: String): AliyunExtractedToken? {
            val trimmed = rawValue.trim()
            if (trimmed.isEmpty() || trimmed == "null" || trimmed == "\"\"") return null
            val obj = runCatching {
                val firstPass = json.parseToJsonElement(trimmed)
                when (firstPass) {
                    is JsonObject -> firstPass
                    is JsonPrimitive -> {
                        val inner = firstPass.content.trim()
                        if (inner.isEmpty() || inner == "null") return null
                        json.parseToJsonElement(inner).jsonObject
                    }
                    else -> return null
                }
            }.getOrNull() ?: return null

            val refreshToken = obj.str("refresh_token").trim()
            if (refreshToken.isBlank()) return null
            return AliyunExtractedToken(
                refreshToken = refreshToken,
                accessToken = obj.str("access_token").trim(),
                defaultDriveId = obj.str("default_drive_id").trim(),
                resourceDriveId = obj.str("resource_drive_id").trim(),
                nickName = obj.str("nick_name").ifBlank { obj.str("user_name") }.trim()
            )
        }

        internal fun parseFileListResponse(
            bodyJson: String,
            defaultDriveId: String,
            parentPath: String
        ): AliyunFileListPage {
            if (bodyJson.isBlank()) throw IOException("阿里云盘返回空响应")
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }
                .getOrElse { throw IOException("阿里云盘响应格式异常") }

            if (root.containsKey("code") && root["items"] == null) {
                throw IOException("阿里云盘错误: ${extractAliyunErrorMessage(bodyJson)}")
            }

            val itemsArr = root["items"] as? JsonArray ?: JsonArray(emptyList())
            val nextMarker = root.str("next_marker")
            val normParent = WebDavXmlParser.normalizePath(parentPath)
            val files = ArrayList<VfsFile>(itemsArr.size)
            val dirMap = LinkedHashMap<String, String>()

            for (el in itemsArr) {
                val obj = el as? JsonObject ?: continue
                val fileId = obj.str("file_id")
                val name = obj.str("name")
                if (fileId.isBlank() || name.isBlank()) continue
                if (obj.str("trashed").equals("true", ignoreCase = true)) continue

                val driveId = obj.str("drive_id").ifBlank { defaultDriveId }
                val isDir = obj.str("type").equals("folder", ignoreCase = true)
                val size = if (isDir) 0L else obj.long("size")
                val modifiedAt = parseIsoMillis(obj.str("updated_at"))
                val childPath = if (normParent == "/") "/$name" else "$normParent/$name"

                if (isDir) {
                    dirMap[childPath] = fileId
                }
                files += VfsFile(
                    name = name,
                    path = childPath,
                    isDirectory = isDir,
                    size = size,
                    modifiedAt = modifiedAt,
                    mimeType = if (isDir) "inode/directory" else MediaExtensions.mimeTypeFor(name),
                    extraUri = "$CLOUD_ID_PREFIX${driveId}|$fileId"
                )
            }
            return AliyunFileListPage(items = files, nextMarker = nextMarker, directoryIdsByPath = dirMap)
        }

        internal fun parseDownloadOrPreviewResponse(
            bodyJson: String,
            userAgent: String = DEFAULT_DESKTOP_UA,
            fileName: String = "",
            extraHeaders: Map<String, String> = emptyMap()
        ): PlayableTarget? {
            if (bodyJson.isBlank()) return null
            val root = runCatching { json.parseToJsonElement(bodyJson).jsonObject }.getOrNull() ?: return null

            var resolvedUrl = root.str("url").ifBlank { root.str("download_url") }
            if (resolvedUrl.isBlank()) {
                val previewInfo = (root["video_preview_play_info"] as? JsonObject) ?: root
                val tasks = previewInfo["live_transcoding_task_list"] as? JsonArray
                if (tasks != null) {
                    resolvedUrl = tasks.mapNotNull { it as? JsonObject }
                        .filter { it.str("url").startsWith("http", ignoreCase = true) }
                        .maxByOrNull { rankTemplateId(it.str("template_id"), it.int("template_height")) }
                        ?.str("url")
                        .orEmpty()
                }
            }

            resolvedUrl = resolvedUrl.trim()
            if (resolvedUrl.isBlank() || !resolvedUrl.startsWith("http", ignoreCase = true)) {
                return null
            }

            val mimeType = if (resolvedUrl.contains(".m3u8", ignoreCase = true)) {
                "application/x-mpegURL"
            } else {
                MediaExtensions.mimeTypeFor(fileName)
            }
            return PlayableTarget(
                url = resolvedUrl,
                headers = buildPlaybackHeaders(userAgent, extraHeaders),
                title = fileName,
                mimeType = mimeType
            )
        }

        private fun rankTemplateId(templateId: String, templateHeight: Int): Int {
            if (templateHeight > 0) return templateHeight
            return when (templateId.uppercase()) {
                "4K", "2160P", "QHD" -> 2160
                "2K", "1440P" -> 1440
                "FHD", "1080P" -> 1080
                "HD", "720P" -> 720
                "SD", "540P", "480P" -> 480
                "LD", "360P" -> 360
                else -> 100
            }
        }

        private fun extractAliyunErrorMessage(bodyJson: String): String =
            runCatching {
                val obj = json.parseToJsonElement(bodyJson).jsonObject
                val code = obj.str("code")
                val msg = obj.str("message")
                listOf(code, msg).filter { it.isNotBlank() }.joinToString(": ")
            }.getOrDefault("")

        private fun parseIsoMillis(iso: String): Long {
            if (iso.isBlank()) return 0L
            return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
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
