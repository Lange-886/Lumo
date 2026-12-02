package io.github.cinevault.player.data.vfs

import io.github.cinevault.player.data.model.SourceConfig
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class WebDavVfsProvider(
    private val config: SourceConfig,
    baseHttpClient: OkHttpClient
) : VfsProvider {

    private val httpClient: OkHttpClient = buildHttpClientForSource(baseHttpClient, config.ignoreSslErrors)
    private val rootOrigin: String
    private val rootBasePath: String

    init {
        val rawUrl = config.baseUrl.ifBlank {
            val scheme = if (config.useHttps) "https" else "http"
            val portPart = if (config.port > 0) ":${config.port}" else ""
            val pathPart = config.basePath.ifBlank { "/" }
            "$scheme://${config.host}$portPart$pathPart"
        }.trim()

        val uri = runCatching { URI(rawUrl) }.getOrNull()
        if (uri != null && uri.scheme != null && uri.host != null) {
            val portSuffix = if (uri.port > 0) ":${uri.port}" else ""
            rootOrigin = "${uri.scheme}://${uri.host}$portSuffix"
            rootBasePath = WebDavXmlParser.normalizePath(uri.path ?: "/")
        } else {
            rootOrigin = rawUrl.trimEnd('/')
            rootBasePath = "/"
        }
    }

    private fun buildHeaders(): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        if (config.username.isNotBlank() || config.password.isNotBlank()) {
            headers["Authorization"] = Credentials.basic(config.username, config.password)
        }
        headers.putAll(config.customHeaders)
        return headers
    }

    private fun buildFullUrl(relativeOrAbsolutePath: String): String {
        val norm = WebDavXmlParser.normalizePath(relativeOrAbsolutePath)
        val combined = when {
            norm == "/" -> rootBasePath
            rootBasePath == "/" -> norm
            norm == rootBasePath || norm.startsWith("$rootBasePath/") -> norm
            else -> WebDavXmlParser.normalizePath("$rootBasePath/$norm")
        }
        val encodedSegments = combined.split('/').joinToString("/") { seg ->
            if (seg.isEmpty()) "" else URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        return "$rootOrigin$encodedSegments"
    }

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = listDirectory("/")
            "连接成功，根目录发现 ${entries.size} 个条目"
        }
    }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        val url = buildFullUrl(path).let { if (it.endsWith("/")) it else "$it/" }
        val propfindBody = """
            <?xml version="1.0" encoding="utf-8" ?>
            <D:propfind xmlns:D="DAV:">
              <D:prop>
                <D:displayname/>
                <D:getcontentlength/>
                <D:getlastmodified/>
                <D:getcontenttype/>
                <D:resourcetype/>
              </D:prop>
            </D:propfind>
        """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

        val reqBuilder = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
        buildHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                throw IOException("WebDAV PROPFIND 失败: HTTP ${resp.code} ${resp.message}")
            }
            val xml = resp.body?.string().orEmpty()
            val reqPath = URI(url).path ?: "/"
            WebDavXmlParser.parseMultiStatus(xml, reqPath)
        }
    }

    override suspend fun readText(path: String, maxBytes: Int): String? = withContext(Dispatchers.IO) {
        runCatching {
            val reqBuilder = Request.Builder().url(buildFullUrl(path)).get()
            buildHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val bytes = body.byteStream().use { input ->
                    val buf = ByteArray(maxBytes)
                    var total = 0
                    while (total < maxBytes) {
                        val read = input.read(buf, total, maxBytes - total)
                        if (read <= 0) break
                        total += read
                    }
                    buf.copyOf(total)
                }
                bytes.toString(Charsets.UTF_8)
            }
        }.getOrNull()
    }

    override suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget =
        withContext(Dispatchers.IO) {
            val initialUrl = buildFullUrl(path)
            val headers = buildHeaders()
            val origHost = initialUrl.toHttpUrlOrNull()?.host

            // Probe multi-hop 302 redirects (OpenList / AList / CloudDrive2 -> Quark / Aliyun / 115 CDN)
            val noRedirectClient = httpClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()

            var currentUrl = initialUrl
            var hops = 0
            while (hops < 5) {
                val isSameOrigin = currentUrl.toHttpUrlOrNull()?.host.equals(origHost, ignoreCase = true)
                val hopHeaders = if (isSameOrigin) headers else config.customHeaders

                // Prefer HEAD first; if server rejects HEAD (405/403/400/501) or returns 200 on first OpenList hop,
                // fall back to Range GET (bytes=0-0) because some cloud WebDAV gateways only emit 302 on GET!
                var nextLocation: String? = null
                val headReq = Request.Builder().url(currentUrl).head().apply {
                    hopHeaders.forEach { (k, v) -> header(k, v) }
                }.build()
                val headCode = runCatching {
                    noRedirectClient.newCall(headReq).execute().use { resp ->
                        if (resp.code in 301..308) {
                            val loc = resp.header("Location")?.trim()
                            if (!loc.isNullOrBlank()) {
                                nextLocation = resp.request.url.resolve(loc)?.toString() ?: loc
                            }
                        }
                        resp.code
                    }
                }.getOrDefault(-1)

                if (nextLocation == null && (headCode in setOf(400, 403, 405, 501, -1) || (hops == 0 && config.presetTag == "OPENLIST"))) {
                    val getReq = Request.Builder()
                        .url(currentUrl)
                        .get()
                        .header("Range", "bytes=0-0")
                        .apply { hopHeaders.forEach { (k, v) -> header(k, v) } }
                        .build()
                    runCatching {
                        noRedirectClient.newCall(getReq).execute().use { resp ->
                            if (resp.code in 301..308) {
                                val loc = resp.header("Location")?.trim()
                                if (!loc.isNullOrBlank()) {
                                    nextLocation = resp.request.url.resolve(loc)?.toString() ?: loc
                                }
                            }
                        }
                    }
                }

                val targetNext = nextLocation
                if (targetNext.isNullOrBlank() || targetNext == currentUrl) break
                currentUrl = targetNext
                hops++
            }

            // Strip WebDAV Basic Auth header when redirected to a third-party cloud CDN host
            val finalSameOrigin = currentUrl.toHttpUrlOrNull()?.host.equals(origHost, ignoreCase = true)
            val finalHeaders = if (finalSameOrigin) headers else config.customHeaders

            PlayableTarget(
                url = currentUrl,
                headers = finalHeaders,
                title = fileName,
                mimeType = MediaExtensions.mimeTypeFor(fileName)
            )
        }

    override suspend fun openSeekable(path: String): SeekableStream? = withContext(Dispatchers.IO) {
        val target = resolveDirectTarget(path, path.substringAfterLast('/'))
        val headReq = Request.Builder().url(target.url).head().apply {
            target.headers.forEach { (k, v) -> header(k, v) }
        }.build()

        val (size, contentType) = runCatching {
            httpClient.newCall(headReq).execute().use { resp ->
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val ct = resp.header("Content-Type") ?: (target.mimeType ?: "application/octet-stream")
                len to ct
            }
        }.getOrDefault(-1L to (target.mimeType ?: "application/octet-stream"))

        if (size <= 0L) return@withContext null

        object : SeekableStream {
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
                        throw IOException("Range GET failed: ${resp.code}")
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

    override suspend fun rename(path: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = WebDavXmlParser.normalizePath(path)
            val parent = normalized.substringBeforeLast('/', "")
            val newPath = WebDavXmlParser.normalizePath("$parent/$newName")
            val sourceUrl = buildFullUrl(normalized)
            val destUrl = buildFullUrl(newPath)

            val req = Request.Builder()
                .url(sourceUrl)
                .method("MOVE", "".toRequestBody(null))
                .header("Destination", destUrl)
                .header("Overwrite", "F")
                .apply { buildHeaders().forEach { (k, v) -> header(k, v) } }
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("WebDAV MOVE 失败: HTTP ${resp.code}")
                }
            }
            newPath
        }
    }

    companion object {
        internal fun buildHttpClientForSource(base: OkHttpClient, ignoreSslErrors: Boolean): OkHttpClient {
            if (!ignoreSslErrors) return base
            return runCatching {
                val trustAll = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                }
                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
                base.newBuilder()
                    .sslSocketFactory(sslContext.socketFactory, trustAll)
                    .hostnameVerifier { _, _ -> true }
                    .build()
            }.getOrDefault(base)
        }
    }
}
