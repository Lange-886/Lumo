package io.github.cinevault.player.data.vfs

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalVfsProvider(
    private val context: Context,
    private val sourceType: SourceType,
    private val config: SourceConfig
) : VfsProvider {

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val files = listDirectory("/")
            "本地访问正常，当前目录包含 ${files.size} 个条目"
        }
    }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        when (sourceType) {
            SourceType.LOCAL_MEDIASTORE -> listMediaStoreVideos()
            SourceType.LOCAL_FILES -> listSelectedVideoFiles()
            else -> listSafDirectory(path)
        }
    }

    private fun listSelectedVideoFiles(): List<VfsFile> {
        return config.fileUris.mapNotNull { uriStr ->
            runCatching {
                val uri = Uri.parse(uriStr)
                var name = uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
                var size = 0L
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
                VfsFile(
                    name = name,
                    path = "/$name",
                    isDirectory = false,
                    size = size,
                    modifiedAt = System.currentTimeMillis(),
                    mimeType = context.contentResolver.getType(uri) ?: MediaExtensions.mimeTypeFor(name),
                    extraUri = uriStr
                )
            }.getOrNull()
        }
    }

    private fun listMediaStoreVideos(): List<VfsFile> {
        val result = mutableListOf<VfsFile>()
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = if (!cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                    val mod = if (!cursor.isNull(modCol)) cursor.getLong(modCol) * 1000L else 0L
                    val mime = cursor.getString(mimeCol) ?: MediaExtensions.mimeTypeFor(name)
                    val rel = if (relCol >= 0) cursor.getString(relCol).orEmpty().trim('/') else "Movies"
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val logicalPath = if (rel.isNotEmpty()) "/$rel/$name" else "/$name"
                    result += VfsFile(
                        name = name,
                        path = logicalPath,
                        isDirectory = false,
                        size = size,
                        modifiedAt = mod,
                        mimeType = mime,
                        extraUri = uri.toString()
                    )
                }
            }
        }
        return result
    }

    /**
     * High-throughput SAF / USB OTG directory listing via DocumentsContract single-Cursor query.
     * Avoids DocumentFile's O(N^2) per-file Binder IPC storm on FAT32/exFAT external USB drives.
     */
    private fun listSafDirectory(path: String): List<VfsFile> {
        if (config.treeUri.isBlank()) return emptyList()
        val treeUri = Uri.parse(config.treeUri)
        val normPath = normalizePath(path)

        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: IllegalArgumentException) {
            return listSafDirectoryFallback(treeUri, normPath)
        }

        val cache = docCacheFor(config.treeUri)
        cache["/"] = rootDocId

        val targetDocId = resolveSafDocumentId(treeUri, rootDocId, normPath, cache)
            ?: if (normPath == "/") {
                throw IOException("无法访问外接存储或目录，请确认 U 盘已插稳或在「来源」中重新授权")
            } else {
                return emptyList()
            }

        return querySafChildren(
            treeUri = treeUri,
            parentDocId = targetDocId,
            parentLogicalPath = normPath,
            cache = cache,
            failOnInaccessible = normPath == "/"
        )
    }

    private fun resolveSafDocumentId(
        treeUri: Uri,
        rootDocId: String,
        normPath: String,
        cache: ConcurrentHashMap<String, String>
    ): String? {
        if (normPath == "/") return rootDocId
        cache[normPath]?.let { return it }

        var currentPath = "/"
        var currentDocId = rootDocId
        for (segment in normPath.trim('/').split('/')) {
            if (segment.isBlank()) continue
            val nextPath = if (currentPath == "/") "/$segment" else "$currentPath/$segment"
            val cachedNext = cache[nextPath]
            if (cachedNext != null) {
                currentDocId = cachedNext
                currentPath = nextPath
                continue
            }
            val children = querySafChildren(
                treeUri = treeUri,
                parentDocId = currentDocId,
                parentLogicalPath = currentPath,
                cache = cache,
                failOnInaccessible = false
            )
            val matched = children.firstOrNull { it.name == segment }
                ?: children.firstOrNull { it.name.equals(segment, ignoreCase = true) }
                ?: return null
            val matchedDocId = cache[matched.path] ?: return null
            currentDocId = matchedDocId
            currentPath = matched.path
        }
        return currentDocId
    }

    private fun querySafChildren(
        treeUri: Uri,
        parentDocId: String,
        parentLogicalPath: String,
        cache: ConcurrentHashMap<String, String>,
        failOnInaccessible: Boolean
    ): List<VfsFile> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val cursor = try {
            context.contentResolver.query(childrenUri, SAF_PROJECTION, null, null, null)
        } catch (se: SecurityException) {
            if (failOnInaccessible) {
                throw IOException("外接存储或目录授权已失效，请在「来源」中重新选择目录授权", se)
            }
            return emptyList()
        } catch (ex: Exception) {
            if (failOnInaccessible) {
                throw IOException("无法读取外接存储目录，请确认 U 盘连接正常 (${ex.localizedMessage ?: ex.javaClass.simpleName})", ex)
            }
            return emptyList()
        }

        if (cursor == null) {
            if (failOnInaccessible) {
                throw IOException("无法读取存储目录，请确认 U 盘未拔出且系统文件访问正常")
            }
            return emptyList()
        }

        val normBase = parentLogicalPath.trim('/')
        val results = ArrayList<VfsFile>(cursor.count.coerceAtLeast(0))
        cursor.use { c ->
            val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (c.moveToNext()) {
                val docId = if (idCol >= 0 && !c.isNull(idCol)) c.getString(idCol) else null
                if (docId.isNullOrBlank()) continue
                val rawName = if (nameCol >= 0 && !c.isNull(nameCol)) c.getString(nameCol) else null
                val name = rawName?.takeIf { it.isNotBlank() }
                    ?: docId.substringAfterLast('/').substringAfterLast(':').takeIf { it.isNotBlank() }
                    ?: continue
                val mime = if (mimeCol >= 0 && !c.isNull(mimeCol)) c.getString(mimeCol) else null
                val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                val size = if (!isDir && sizeCol >= 0 && !c.isNull(sizeCol)) c.getLong(sizeCol).coerceAtLeast(0L) else 0L
                val modifiedAt = if (modCol >= 0 && !c.isNull(modCol)) c.getLong(modCol).coerceAtLeast(0L) else 0L

                val childPath = if (normBase.isEmpty()) "/$name" else "/$normBase/$name"
                cache[childPath] = docId
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

                results += VfsFile(
                    name = name,
                    path = childPath,
                    isDirectory = isDir,
                    size = size,
                    modifiedAt = modifiedAt,
                    mimeType = mime ?: MediaExtensions.mimeTypeFor(name),
                    extraUri = childUri.toString()
                )
            }
        }
        results.sortWith(compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() })
        return results
    }

    private fun listSafDirectoryFallback(treeUri: Uri, normPath: String): List<VfsFile> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val cleaned = normPath.trim('/')
        var current: DocumentFile = root
        if (cleaned.isNotEmpty()) {
            for (segment in cleaned.split('/')) {
                if (segment.isBlank()) continue
                current = current.findFile(segment) ?: return emptyList()
            }
        }
        return current.listFiles().mapNotNull { doc ->
            val name = doc.name ?: return@mapNotNull null
            val childPath = if (cleaned.isEmpty()) "/$name" else "/$cleaned/$name"
            VfsFile(
                name = name,
                path = childPath,
                isDirectory = doc.isDirectory,
                size = doc.length(),
                modifiedAt = doc.lastModified(),
                mimeType = doc.type ?: MediaExtensions.mimeTypeFor(name),
                extraUri = doc.uri.toString()
            )
        }.sortedWith(compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    override suspend fun readText(path: String, maxBytes: Int): String? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = resolveUri(path) ?: return@withContext null
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(maxBytes)
                var total = 0
                while (total < maxBytes) {
                    val r = input.read(buf, total, maxBytes - total)
                    if (r <= 0) break
                    total += r
                }
                buf.copyOf(total).toString(Charsets.UTF_8)
            }
        }.getOrNull()
    }

    override suspend fun resolveDirectTarget(path: String, fileName: String): PlayableTarget? =
        withContext(Dispatchers.IO) {
            val uri = resolveUri(path) ?: return@withContext null
            PlayableTarget(
                url = uri.toString(),
                title = fileName,
                mimeType = MediaExtensions.mimeTypeFor(fileName)
            )
        }

    override suspend fun openSeekable(path: String): SeekableStream? = withContext(Dispatchers.IO) {
        val uri = resolveUri(path) ?: return@withContext null
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext null
        val channel = FileInputStream(pfd.fileDescriptor).channel
        val totalSize = pfd.statSize.takeIf { it > 0L }
            ?: runCatching { channel.size() }.getOrNull()?.takeIf { it > 0L }
            ?: queryOpenableSize(uri)?.takeIf { it > 0L }
            ?: -1L
        if (totalSize <= 0L) {
            runCatching { channel.close() }
            runCatching { pfd.close() }
            return@withContext null
        }
        val mime = context.contentResolver.getType(uri)
            ?: MediaExtensions.mimeTypeFor(path.substringAfterLast('/'))

        object : SeekableStream {
            override val size: Long = totalSize
            override val contentType: String = mime
            private val lock = Any()

            override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
                synchronized(lock) {
                    if (offset >= size) return -1
                    val bb = java.nio.ByteBuffer.wrap(buffer, bufferOffset, length)
                    val read = channel.read(bb, offset)
                    return if (read <= 0) -1 else read
                }
            }

            override fun close() {
                synchronized(lock) {
                    runCatching { channel.close() }
                    runCatching { pfd.close() }
                }
            }
        }
    }

    override suspend fun rename(path: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        if (sourceType == SourceType.LOCAL_MEDIASTORE) {
            return@withContext Result.failure(UnsupportedOperationException("MediaStore 扫描源请改用本地目录源执行重命名"))
        }
        runCatching {
            val targetUri = resolveUri(path) ?: throw IOException("找不到本地文件: $path")
            val renamedUri = runCatching {
                DocumentsContract.renameDocument(context.contentResolver, targetUri, newName)
            }.getOrNull() ?: run {
                val doc = DocumentFile.fromSingleUri(context, targetUri)
                    ?: throw IOException("无法解析待重命名文件: $path")
                if (!doc.renameTo(newName)) {
                    throw IOException("系统拒绝重命名文件: $newName")
                }
                doc.uri
            }

            if (config.treeUri.isNotBlank()) {
                docCacheFor(config.treeUri).clear()
            }

            if (path.startsWith("content://")) {
                renamedUri.toString()
            } else {
                val parent = path.trimEnd('/').substringBeforeLast('/', "")
                if (parent.isEmpty()) "/$newName" else "$parent/$newName"
            }
        }
    }

    private fun resolveUri(pathOrUri: String): Uri? {
        if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
            return Uri.parse(pathOrUri)
        }
        if (config.treeUri.isBlank()) return null
        val treeUri = Uri.parse(config.treeUri)
        val normPath = normalizePath(pathOrUri)
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: IllegalArgumentException) {
            return DocumentFile.fromTreeUri(context, treeUri)?.let { root ->
                var cur: DocumentFile = root
                for (seg in normPath.trim('/').split('/')) {
                    if (seg.isBlank()) continue
                    cur = cur.findFile(seg) ?: return null
                }
                cur.uri
            }
        }
        val cache = docCacheFor(config.treeUri)
        cache["/"] = rootDocId
        val docId = resolveSafDocumentId(treeUri, rootDocId, normPath, cache) ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    }

    private fun queryOpenableSize(uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    }.getOrNull()

    private fun normalizePath(path: String): String {
        val cleaned = path.trim('/')
        return if (cleaned.isEmpty()) "/" else "/$cleaned"
    }

    companion object {
        private val SAF_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        private val treeDocIdCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

        private fun docCacheFor(treeUri: String): ConcurrentHashMap<String, String> {
            if (treeDocIdCache.size > 32) {
                treeDocIdCache.clear()
            }
            return treeDocIdCache.getOrPut(treeUri) { ConcurrentHashMap() }
        }
    }
}
