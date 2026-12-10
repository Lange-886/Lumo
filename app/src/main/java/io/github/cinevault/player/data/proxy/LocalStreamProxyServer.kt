package io.github.cinevault.player.data.proxy

import io.github.cinevault.player.data.vfs.SeekableStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Lightweight local loopback HTTP/1.1 Range proxy server (127.0.0.1).
 * Bridges SMB, Local SAF DocumentFile, or cloud bounded-Range streams into standard
 * HTTP Range URLs with a bounded LRU chunk cache and optional parallel read-ahead
 * prefetching so Media3, libmpv, and external players stream 4K files smoothly.
 */
class LocalStreamProxyServer(
    private val chunkSizeBytes: Int = 512 * 1024,
    private val maxCacheBytes: Int = 48 * 1024 * 1024
) {
    private data class RegisteredEntry(
        val token: String,
        val chunkSizeBytes: Int,
        val prefetchAhead: Int,
        val factory: () -> SeekableStream
    )

    private data class ChunkKey(val token: String, val chunkIndex: Long)

    private val entries = ConcurrentHashMap<String, RegisteredEntry>()
    private val inFlight = ConcurrentHashMap<ChunkKey, CompletableFuture<ByteArray?>>()
    private val chunkCache = object : LinkedHashMap<ChunkKey, ByteArray>(64, 0.75f, true) {
        private var currentBytes = 0L

        override fun put(key: ChunkKey, value: ByteArray): ByteArray? {
            val prev = super.put(key, value)
            if (prev != null) currentBytes -= prev.size
            currentBytes += value.size
            evictIfNeeded()
            return prev
        }

        private fun evictIfNeeded() {
            val it = entries.iterator()
            while (currentBytes > maxCacheBytes && it.hasNext()) {
                val eldest = it.next()
                currentBytes -= eldest.value.size
                it.remove()
            }
        }
    }

    private val cacheLock = Any()
    private val executor: ExecutorService = Executors.newCachedThreadPool()
    private val prefetchExecutor: ExecutorService = Executors.newFixedThreadPool(4)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running = false

    val port: Int
        get() = serverSocket?.localPort ?: -1

    @Synchronized
    fun start(): Int {
        if (running && serverSocket != null && !serverSocket!!.isClosed) {
            return serverSocket!!.localPort
        }
        val socket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        running = true
        executor.execute {
            while (running && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    executor.execute {
                        runCatching { handleClient(client) }
                    }
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }
        return socket.localPort
    }

    @Synchronized
    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        entries.clear()
        inFlight.clear()
        synchronized(cacheLock) { chunkCache.clear() }
    }

    fun registerStream(
        chunkSizeBytes: Int = this.chunkSizeBytes,
        prefetchAhead: Int = 0,
        streamFactory: () -> SeekableStream
    ): String {
        val activePort = start()
        val token = UUID.randomUUID().toString().replace("-", "")
        entries[token] = RegisteredEntry(
            token = token,
            chunkSizeBytes = chunkSizeBytes.coerceAtLeast(64 * 1024),
            prefetchAhead = prefetchAhead.coerceIn(0, 4),
            factory = streamFactory
        )
        return "http://127.0.0.1:$activePort/stream/$token"
    }

    fun unregisterAll() {
        entries.clear()
        inFlight.clear()
        synchronized(cacheLock) { chunkCache.clear() }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(BufferedInputStream(client.getInputStream())))
            val out = BufferedOutputStream(client.getOutputStream(), 64 * 1024)

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore('?')

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            if (!path.startsWith("/stream/")) {
                writeSimpleStatus(out, 404, "Not Found")
                return
            }
            val token = path.removePrefix("/stream/").substringBefore('/')
            val entry = entries[token]
            if (entry == null) {
                writeSimpleStatus(out, 404, "Stream Not Found")
                return
            }

            val stream = runCatching { entry.factory() }.getOrElse {
                writeSimpleStatus(out, 502, "Upstream Error")
                return
            }

            stream.use { s ->
                val totalSize = s.size
                if (totalSize < 0) {
                    writeSimpleStatus(out, 502, "Unknown Stream Length")
                    return
                }
                val rangeHeader = headers["range"]
                var start = 0L
                var end = (totalSize - 1).coerceAtLeast(0L)
                var isPartial = false

                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                    val spec = rangeHeader.substring(6).substringBefore(',').trim()
                    val dash = spec.indexOf('-')
                    if (dash >= 0) {
                        val startStr = spec.substring(0, dash).trim()
                        val endStr = spec.substring(dash + 1).trim()
                        if (startStr.isEmpty() && endStr.isNotEmpty()) {
                            val suffix = endStr.toLongOrNull() ?: 0L
                            start = (totalSize - suffix).coerceAtLeast(0L)
                        } else {
                            start = startStr.toLongOrNull() ?: 0L
                            if (endStr.isNotEmpty()) {
                                end = endStr.toLongOrNull()?.coerceAtMost(totalSize - 1) ?: (totalSize - 1)
                            }
                        }
                        isPartial = true
                    }
                }

                if (totalSize > 0 && (start >= totalSize || start > end)) {
                    val resp = buildString {
                        append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                        append("Content-Range: bytes */$totalSize\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(resp.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    return
                }

                val contentLength = if (totalSize == 0L) 0L else (end - start + 1)
                val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                val responseHeaders = buildString {
                    append(statusLine).append("\r\n")
                    append("Content-Type: ").append(s.contentType).append("\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: ").append(contentLength).append("\r\n")
                    if (isPartial) {
                        append("Content-Range: bytes ").append(start).append("-").append(end)
                            .append("/").append(totalSize).append("\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                out.write(responseHeaders.toByteArray(Charsets.US_ASCII))
                if (method == "HEAD" || contentLength == 0L) {
                    out.flush()
                    return
                }

                var cursor = start
                var remaining = contentLength
                val effectiveChunkSize = entry.chunkSizeBytes
                val shouldPrefetch = entry.prefetchAhead > 0 && contentLength > 256 * 1024L
                while (remaining > 0L) {
                    val chunkIndex = cursor / effectiveChunkSize
                    val offsetInChunk = (cursor % effectiveChunkSize).toInt()
                    if (shouldPrefetch) {
                        schedulePrefetch(entry, chunkIndex, s)
                    }
                    val chunkData = loadChunk(entry, chunkIndex, s) ?: break
                    if (offsetInChunk >= chunkData.size) break
                    val toWrite = minOf(remaining, (chunkData.size - offsetInChunk).toLong()).toInt()
                    out.write(chunkData, offsetInChunk, toWrite)
                    out.flush()
                    cursor += toWrite
                    remaining -= toWrite
                }
                out.flush()
            }
        }
    }

    private fun schedulePrefetch(entry: RegisteredEntry, currentChunkIndex: Long, stream: SeekableStream) {
        val totalSize = stream.size
        if (totalSize <= 0L) return
        val maxChunkIdx = (totalSize - 1L) / entry.chunkSizeBytes
        for (ahead in 1..entry.prefetchAhead) {
            val nextIdx = currentChunkIndex + ahead
            if (nextIdx > maxChunkIdx) break
            val key = ChunkKey(entry.token, nextIdx)
            val cached = synchronized(cacheLock) { chunkCache.containsKey(key) }
            if (cached || inFlight.containsKey(key)) continue
            val future = CompletableFuture<ByteArray?>()
            if (inFlight.putIfAbsent(key, future) == null) {
                prefetchExecutor.execute {
                    try {
                        val bytes = fetchChunkFromStream(entry, nextIdx, stream)
                        if (bytes != null) {
                            synchronized(cacheLock) { chunkCache[key] = bytes }
                        }
                        future.complete(bytes)
                    } catch (_: Throwable) {
                        future.complete(null)
                    } finally {
                        inFlight.remove(key, future)
                    }
                }
            }
        }
    }

    private fun loadChunk(entry: RegisteredEntry, chunkIndex: Long, stream: SeekableStream): ByteArray? {
        val key = ChunkKey(entry.token, chunkIndex)
        synchronized(cacheLock) {
            chunkCache[key]?.let { return it }
        }
        inFlight[key]?.let { pending ->
            return runCatching { pending.get() }.getOrNull()
        }
        val future = CompletableFuture<ByteArray?>()
        val existing = inFlight.putIfAbsent(key, future)
        if (existing != null) {
            return runCatching { existing.get() }.getOrNull()
        }
        return try {
            val exact = fetchChunkFromStream(entry, chunkIndex, stream)
            if (exact != null) {
                synchronized(cacheLock) { chunkCache[key] = exact }
            }
            future.complete(exact)
            exact
        } catch (ex: Throwable) {
            future.complete(null)
            throw ex
        } finally {
            inFlight.remove(key, future)
        }
    }

    private fun fetchChunkFromStream(entry: RegisteredEntry, chunkIndex: Long, stream: SeekableStream): ByteArray? {
        val chunkStart = chunkIndex * entry.chunkSizeBytes.toLong()
        if (chunkStart >= stream.size) return null
        val expectedLen = minOf(entry.chunkSizeBytes.toLong(), stream.size - chunkStart).toInt()
        val buf = ByteArray(expectedLen)
        var filled = 0
        while (filled < expectedLen) {
            val read = stream.readAt(chunkStart + filled, buf, filled, expectedLen - filled)
            if (read <= 0) break
            filled += read
        }
        if (filled <= 0) return null
        return if (filled == expectedLen) buf else buf.copyOf(filled)
    }

    private fun writeSimpleStatus(out: BufferedOutputStream, code: Int, message: String) {
        val resp = "HTTP/1.1 $code $message\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.US_ASCII))
        out.flush()
    }
}
