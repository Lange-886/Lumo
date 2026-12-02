package io.github.cinevault.player.data.vfs

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import io.github.cinevault.player.data.model.SourceConfig
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SmbVfsProvider(
    private val config: SourceConfig
) : VfsProvider {

    private val smbConfig: SmbConfig = SmbConfig.builder()
        .withTimeout(15, TimeUnit.SECONDS)
        .withSoTimeout(20, TimeUnit.SECONDS)
        .withBufferSize(1024 * 1024)
        .withReadBufferSize(1024 * 1024)
        .withMultiProtocolNegotiate(true)
        .build()

    private fun authContext(): AuthenticationContext =
        if (config.username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(
                config.username,
                config.password.toCharArray(),
                config.domain.ifBlank { null }
            )
        }

    private fun smbPort(): Int = if (config.port > 0) config.port else 445

    private fun normalizeSmbSubPath(path: String): String {
        val base = config.basePath.trim('/', '\\')
        val rel = path.trim('/', '\\')
        val joined = when {
            rel.isEmpty() -> base
            base.isEmpty() -> rel
            rel.equals(base, ignoreCase = true) || rel.startsWith("$base\\", ignoreCase = true) -> rel
            else -> "$base\\$rel"
        }
        return joined.replace('/', '\\')
    }

    private inline fun <T> withShare(block: (DiskShare) -> T): T {
        val shareName = config.shareName.trim('/', '\\')
        if (shareName.isEmpty()) {
            throw IOException("SMB 配置缺少共享文件夹名称 (Share Name)")
        }
        SMBClient(smbConfig).use { client ->
            client.connect(config.host.trim(), smbPort()).use { connection ->
                connection.authenticate(authContext()).use { session ->
                    (session.connectShare(shareName) as? DiskShare
                        ?: throw IOException("无法连接到 SMB 共享目录: $shareName")).use { share ->
                        return block(share)
                    }
                }
            }
        }
    }

    override suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val count = withShare { share ->
                share.list(normalizeSmbSubPath("")).count {
                    it.fileName != "." && it.fileName != ".."
                }
            }
            "SMB 连接成功（${config.host}/${config.shareName}），发现 $count 个条目"
        }
    }

    override suspend fun listDirectory(path: String): List<VfsFile> = withContext(Dispatchers.IO) {
        withShare { share ->
            val subPath = normalizeSmbSubPath(path)
            val entries = share.list(subPath)
            val displayBase = subPath.replace('\\', '/').trim('/')
            entries.mapNotNull { info ->
                val name = info.fileName ?: return@mapNotNull null
                if (name == "." || name == "..") return@mapNotNull null
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                val fullPath = if (displayBase.isEmpty()) "/$name" else "/$displayBase/$name"
                VfsFile(
                    name = name,
                    path = fullPath,
                    isDirectory = isDir,
                    size = info.endOfFile,
                    modifiedAt = info.lastWriteTime?.toEpochMillis() ?: 0L,
                    mimeType = MediaExtensions.mimeTypeFor(name)
                )
            }.sortedWith(compareByDescending<VfsFile> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    override suspend fun readText(path: String, maxBytes: Int): String? = withContext(Dispatchers.IO) {
        runCatching {
            withShare { share ->
                val smbPath = normalizeSmbSubPath(path)
                share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                ).use { file ->
                    val size = file.fileInformation.standardInformation.endOfFile
                        .coerceAtMost(maxBytes.toLong()).toInt()
                    if (size <= 0) return@use ""
                    val buf = ByteArray(size)
                    var offset = 0
                    while (offset < size) {
                        val read = file.read(buf, offset.toLong(), offset, size - offset)
                        if (read <= 0) break
                        offset += read
                    }
                    buf.copyOf(offset).toString(Charsets.UTF_8)
                }
            }
        }.getOrNull()
    }

    override suspend fun openSeekable(path: String): SeekableStream? = withContext(Dispatchers.IO) {
        val shareName = config.shareName.trim('/', '\\')
        val smbPath = normalizeSmbSubPath(path)
        val client = SMBClient(smbConfig)
        try {
            val connection = client.connect(config.host.trim(), smbPort())
            val session = connection.authenticate(authContext())
            val share = session.connectShare(shareName) as? DiskShare
                ?: throw IOException("无法打开共享: $shareName")
            val file = share.openFile(
                smbPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            val fileSize = file.fileInformation.standardInformation.endOfFile
            val mimeType = MediaExtensions.mimeTypeFor(path.substringAfterLast('/'))

            object : SeekableStream {
                override val size: Long = fileSize
                override val contentType: String = mimeType
                private val lock = Any()

                override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
                    synchronized(lock) {
                        if (offset >= size) return -1
                        val toRead = minOf(length.toLong(), size - offset).toInt()
                        val read = file.read(buffer, offset, bufferOffset, toRead)
                        return if (read <= 0) -1 else read
                    }
                }

                override fun close() {
                    synchronized(lock) {
                        runCatching { file.close() }
                        runCatching { share.close() }
                        runCatching { session.close() }
                        runCatching { connection.close() }
                        runCatching { client.close() }
                    }
                }
            }
        } catch (ex: Exception) {
            runCatching { client.close() }
            throw ex
        }
    }

    override suspend fun rename(path: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val smbPath = normalizeSmbSubPath(path)
            val parentSmb = smbPath.substringBeforeLast('\\', "")
            val targetSmb = if (parentSmb.isEmpty()) newName else "$parentSmb\\$newName"
            withShare { share ->
                share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                ).use { file ->
                    file.rename(targetSmb, false)
                }
            }
            "/" + targetSmb.replace('\\', '/')
        }
    }
}
