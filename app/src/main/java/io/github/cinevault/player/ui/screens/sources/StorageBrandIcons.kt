package io.github.cinevault.player.ui.screens.sources

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.vfs.WebDavXmlParser
import java.net.URI
import java.net.URLDecoder
import kotlinx.serialization.json.Json

internal enum class DirectCloudBrand(
    val title: String,
    val badge: String,
    val sourceType: SourceType,
    val presetTag: String,
    val defaultWebDavEndpoint: String = ""
) {
    QUARK("夸克网盘", "内置扫码", SourceType.QUARK, "QUARK"),
    BAIDU("百度网盘", "内置扫码", SourceType.BAIDU, "BAIDU"),
    ALIYUN("阿里云盘", "自动提取", SourceType.ALIYUN, "ALIYUN_RESOURCE"),
    PAN115("115网盘", "内置扫码", SourceType.PAN115, "PAN115"),
    PAN123("123云盘", "官方WebDAV", SourceType.WEBDAV, "PAN123", "https://webdav.123pan.cn/webdav"),
    PIKPAK("PikPak", "官方WebDAV", SourceType.WEBDAV, "PIKPAK", "https://dav.mypikpak.com"),
    JIANGUOYUN("坚果云", "官方WebDAV", SourceType.WEBDAV, "JIANGUOYUN", "https://dav.jianguoyun.com/dav/");

    fun rootFolderId(): String = when (sourceType) {
        SourceType.QUARK, SourceType.PAN115 -> "0"
        SourceType.ALIYUN -> "root"
        else -> "/"
    }

    fun matchesSource(source: MediaSourceEntity, cfg: SourceConfig): Boolean =
        if (sourceType.isCloudDrive) {
            source.type == sourceType.name
        } else {
            source.type == SourceType.WEBDAV.name && cfg.presetTag == presetTag
        }

    fun hasValidCredentials(cfg: SourceConfig): Boolean = when (this) {
        QUARK, PAN115 -> cfg.authCookie.isNotBlank()
        BAIDU -> cfg.authCookie.isNotBlank() || cfg.accessToken.isNotBlank()
        ALIYUN -> cfg.refreshToken.isNotBlank() || cfg.accessToken.isNotBlank()
        PAN123, PIKPAK, JIANGUOYUN ->
            cfg.baseUrl.isNotBlank() && cfg.username.isNotBlank() && cfg.password.isNotBlank()
    }

    fun badgeKind(): StorageBadgeKind = when (this) {
        QUARK -> StorageBadgeKind.QUARK
        BAIDU -> StorageBadgeKind.BAIDU
        ALIYUN -> StorageBadgeKind.ALIYUN
        PAN115 -> StorageBadgeKind.PAN115
        PAN123 -> StorageBadgeKind.PAN123
        PIKPAK -> StorageBadgeKind.PIKPAK
        JIANGUOYUN -> StorageBadgeKind.JIANGUOYUN
    }

    companion object {
        fun fromSource(source: MediaSourceEntity, cfg: SourceConfig): DirectCloudBrand? =
            entries.firstOrNull { it.matchesSource(source, cfg) }
    }
}

internal enum class StorageBadgeKind {
    SMB,
    WEBDAV,
    SYNOLOGY,
    EMBY,
    JELLYFIN,
    QUARK,
    BAIDU,
    ALIYUN,
    PAN115,
    PAN123,
    PIKPAK,
    JIANGUOYUN,
    LOCAL_FOLDER,
    LOCAL_FILE,
    DEMO
}

internal fun resolveWebDavCloudRootEndpoint(savedBaseUrl: String, brand: DirectCloudBrand): String {
    if (brand.defaultWebDavEndpoint.isNotBlank()) {
        val savedUri = runCatching { URI(savedBaseUrl.trim()) }.getOrNull()
        val defUri = runCatching { URI(brand.defaultWebDavEndpoint) }.getOrNull()
        if (savedUri != null && defUri != null && savedUri.host.equals(defUri.host, ignoreCase = true)) {
            return brand.defaultWebDavEndpoint
        }
    }
    val uri = runCatching { URI(savedBaseUrl.trim()) }.getOrNull()
    if (uri != null && uri.scheme != null && uri.host != null) {
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        return "${uri.scheme}://${uri.host}$portPart"
    }
    return savedBaseUrl.trim().ifBlank { brand.defaultWebDavEndpoint }
}

internal fun extractWebDavCloudSubpath(savedBaseUrl: String, brand: DirectCloudBrand): String {
    val savedUri = runCatching { URI(savedBaseUrl.trim()) }.getOrNull() ?: return "/"
    val decodedSaved = runCatching {
        URLDecoder.decode(savedUri.rawPath.orEmpty().ifBlank { "/" }, "UTF-8")
    }.getOrDefault(savedUri.path.orEmpty().ifBlank { "/" })
    val normSaved = WebDavXmlParser.normalizePath(decodedSaved)
    val defUri = runCatching { URI(brand.defaultWebDavEndpoint) }.getOrNull()
    val defPath = defUri?.path?.let { WebDavXmlParser.normalizePath(it) } ?: "/"
    return when {
        defPath == "/" -> normSaved
        normSaved == defPath -> "/"
        normSaved.startsWith("$defPath/") -> WebDavXmlParser.normalizePath(normSaved.removePrefix(defPath))
        else -> normSaved
    }
}

internal fun findReusableCloudConfig(
    sources: List<MediaSourceEntity>,
    brand: DirectCloudBrand,
    json: Json = Json { ignoreUnknownKeys = true }
): SourceConfig? {
    for (src in sources.asReversed()) {
        val cfg = runCatching { json.decodeFromString<SourceConfig>(src.configJson) }.getOrNull() ?: continue
        if (brand.matchesSource(src, cfg) && brand.hasValidCredentials(cfg)) {
            return cfg
        }
    }
    return null
}

internal fun buildCloudRootBrowsingConfig(
    savedCfg: SourceConfig,
    brand: DirectCloudBrand
): SourceConfig = when (brand) {
    DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> savedCfg.copy(rootFolderId = "0", basePath = "/")
    DirectCloudBrand.BAIDU -> savedCfg.copy(rootFolderId = "/", basePath = "/")
    DirectCloudBrand.ALIYUN -> savedCfg.copy(rootFolderId = "root", basePath = "/")
    DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN -> savedCfg.copy(
        baseUrl = resolveWebDavCloudRootEndpoint(savedCfg.baseUrl, brand),
        basePath = "/"
    )
}

internal fun buildAdditionalCloudFolderConfig(
    savedCfg: SourceConfig,
    brand: DirectCloudBrand,
    folderId: String,
    folderPath: String
): SourceConfig {
    val normPath = WebDavXmlParser.normalizePath(folderPath)
    return when (brand) {
        DirectCloudBrand.QUARK, DirectCloudBrand.PAN115 -> savedCfg.copy(
            rootFolderId = folderId.trim().ifBlank { "0" },
            basePath = normPath,
            presetTag = brand.presetTag
        )

        DirectCloudBrand.BAIDU -> savedCfg.copy(
            rootFolderId = normPath,
            basePath = normPath,
            presetTag = brand.presetTag
        )

        DirectCloudBrand.ALIYUN -> savedCfg.copy(
            rootFolderId = folderId.trim().ifBlank { "root" },
            basePath = normPath,
            presetTag = savedCfg.presetTag.ifBlank { brand.presetTag }
        )

        DirectCloudBrand.PAN123, DirectCloudBrand.PIKPAK, DirectCloudBrand.JIANGUOYUN -> {
            val rootEndpoint = resolveWebDavCloudRootEndpoint(savedCfg.baseUrl, brand)
            savedCfg.copy(
                baseUrl = appendEncodedWebDavSubpath(rootEndpoint, normPath),
                basePath = normPath,
                presetTag = brand.presetTag
            )
        }
    }
}

internal fun extractMountedCloudFolderKeys(
    sources: List<MediaSourceEntity>,
    brand: DirectCloudBrand,
    json: Json = Json { ignoreUnknownKeys = true }
): Pair<Set<String>, Set<String>> {
    val ids = LinkedHashSet<String>()
    val paths = LinkedHashSet<String>()
    for (src in sources) {
        val cfg = runCatching { json.decodeFromString<SourceConfig>(src.configJson) }.getOrNull() ?: continue
        if (!brand.matchesSource(src, cfg)) continue
        val resolvedPath = if (brand.sourceType == SourceType.WEBDAV) {
            cfg.basePath.trim().takeIf { it.isNotBlank() && it != "/" }
                ?: extractWebDavCloudSubpath(cfg.baseUrl, brand)
        } else {
            WebDavXmlParser.normalizePath(cfg.basePath)
        }
        paths += resolvedPath
        val fid = cfg.rootFolderId.trim()
        if (fid.isNotBlank()) {
            ids += fid
        } else {
            ids += brand.rootFolderId()
        }
    }
    return ids to paths
}

internal fun buildAdditionalFolderSourceName(
    brand: DirectCloudBrand,
    folderPath: String,
    displayName: String
): String {
    val normPath = WebDavXmlParser.normalizePath(folderPath)
    if (normPath == "/") return "${brand.title} · 根目录"
    val leaf = displayName.trim().ifBlank { normPath.substringAfterLast('/') }
    return "${brand.title} · $leaf"
}

internal fun formatMountedCloudFolderDisplay(
    source: MediaSourceEntity,
    cfg: SourceConfig,
    brand: DirectCloudBrand
): Pair<String, String> {
    val rawPath = if (brand.sourceType == SourceType.WEBDAV) {
        cfg.basePath.trim().takeIf { it.isNotBlank() && it != "/" }
            ?: extractWebDavCloudSubpath(cfg.baseUrl, brand)
    } else {
        WebDavXmlParser.normalizePath(cfg.basePath)
    }
    val normPath = WebDavXmlParser.normalizePath(rawPath)
    val leafName = if (normPath == "/") {
        "网盘根目录"
    } else {
        normPath.substringAfterLast('/').ifBlank { normPath }
    }
    val cleanTitle = when {
        source.name.startsWith("${brand.title} · ") -> source.name.removePrefix("${brand.title} · ").ifBlank { leafName }
        source.name == brand.title -> leafName
        else -> source.name
    }
    val subtitle = if (normPath == "/") {
        val fidHint = cfg.rootFolderId.trim().takeIf { it.isNotBlank() && it !in setOf("0", "root", "/") }
        if (fidHint != null) "文件夹 ID：$fidHint" else "路径：/（全部文件）"
    } else {
        "路径：$normPath"
    }
    return cleanTitle to subtitle
}

@Composable
internal fun StorageBrandBadge(
    kind: StorageBadgeKind,
    size: Dp = 30.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(8.dp)
    when (kind) {
        StorageBadgeKind.SMB -> {
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.86f)) {
                    val c = Color(0xFF2196F3)
                    val gap = this.size.width * 0.08f
                    val half = (this.size.width - gap) / 2f
                    val cr = CornerRadius(this.size.width * 0.06f)
                    drawRoundRect(c, Offset(0f, 0f), Size(half, half), cr)
                    drawRoundRect(c, Offset(half + gap, 0f), Size(half, half), cr)
                    drawRoundRect(c, Offset(0f, half + gap), Size(half, half), cr)
                    drawRoundRect(c, Offset(half + gap, half + gap), Size(half, half), cr)
                }
            }
        }

        StorageBadgeKind.WEBDAV -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF4285F4)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.68f)) {
                    val stroke = Stroke(width = this.size.width * 0.09f)
                    val r = this.size.minDimension * 0.42f
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    drawCircle(Color.White, radius = r, center = Offset(cx, cy), style = stroke)
                    drawLine(Color.White, Offset(cx - r, cy), Offset(cx + r, cy), strokeWidth = stroke.width)
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(cx - r * 0.48f, cy - r),
                        size = Size(r * 0.96f, r * 2f),
                        style = stroke
                    )
                }
            }
        }

        StorageBadgeKind.SYNOLOGY -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF14161A)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "NAS",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                )
            }
        }

        StorageBadgeKind.EMBY -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF52B54B)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.68f)
                )
            }
        }

        StorageBadgeKind.JELLYFIN -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFAA5CC3), Color(0xFF00A4DC))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "JF",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        StorageBadgeKind.QUARK -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF3E68FF), Color(0xFF5E4BFF))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.66f)) {
                    val sw = this.size.width * 0.14f
                    val r = this.size.minDimension * 0.34f
                    val cx = this.size.width * 0.46f
                    val cy = this.size.height * 0.46f
                    drawCircle(Color.White, radius = r, center = Offset(cx, cy), style = Stroke(sw))
                    drawLine(
                        color = Color.White,
                        start = Offset(cx + r * 0.62f, cy + r * 0.62f),
                        end = Offset(this.size.width * 0.90f, this.size.height * 0.90f),
                        strokeWidth = sw,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        StorageBadgeKind.BAIDU -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFFEAF3FF)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.78f)) {
                    val w = this.size.width
                    val h = this.size.height
                    val sw = w * 0.14f
                    // Top red-pink ring + bottom-left & bottom-right blue rings (classic Baidu Netdisk tri-ring)
                    drawCircle(
                        color = Color(0xFF06A7FF),
                        radius = w * 0.20f,
                        center = Offset(w * 0.30f, h * 0.64f),
                        style = Stroke(sw)
                    )
                    drawCircle(
                        color = Color(0xFF06A7FF),
                        radius = w * 0.20f,
                        center = Offset(w * 0.70f, h * 0.64f),
                        style = Stroke(sw)
                    )
                    drawCircle(
                        color = Color(0xFFFF4D6A),
                        radius = w * 0.21f,
                        center = Offset(w * 0.50f, h * 0.36f),
                        style = Stroke(sw)
                    )
                }
            }
        }

        StorageBadgeKind.ALIYUN -> {
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.84f)) {
                    val sw = this.size.width * 0.20f
                    drawArc(
                        color = Color(0xFF637DFF),
                        startAngle = -35f,
                        sweepAngle = 315f,
                        useCenter = false,
                        topLeft = Offset(sw / 2f, sw / 2f),
                        size = Size(this.size.width - sw, this.size.height - sw),
                        style = Stroke(width = sw, cap = StrokeCap.Round)
                    )
                }
            }
        }

        StorageBadgeKind.PAN115 -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF233A76)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "115",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                )
            }
        }

        StorageBadgeKind.PAN123 -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF4F78FF)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "123",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                )
            }
        }

        StorageBadgeKind.PIKPAK -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF6B5CE7)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "P",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        StorageBadgeKind.JIANGUOYUN -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF009B8C)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "坚",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        StorageBadgeKind.LOCAL_FOLDER -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFFFFA726)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.62f)
                )
            }
        }

        StorageBadgeKind.LOCAL_FILE -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF5C6BC0)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.VideoLibrary,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.58f)
                )
            }
        }

        StorageBadgeKind.DEMO -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFFEF5350)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.64f)
                )
            }
        }
    }
}
