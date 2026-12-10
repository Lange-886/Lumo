package io.github.cinevault.player.data.model

import kotlinx.serialization.Serializable

enum class SourceType(val label: String, val shortLabel: String) {
    LOCAL_SAF("本地目录", "本地目录"),
    LOCAL_FILES("本地视频文件", "本地文件"),
    LOCAL_MEDIASTORE("本机视频库", "本机视频"),
    QUARK("夸克网盘", "夸克"),
    BAIDU("百度网盘", "百度"),
    PAN115("115网盘", "115"),
    ALIYUN("阿里云盘", "阿里云盘"),
    SMB("SMB", "SMB"),
    WEBDAV("WebDAV", "WebDAV"),
    EMBY("Emby", "Emby"),
    JELLYFIN("Jellyfin", "Jellyfin"),
    DEMO("开源演示影院 (CC)", "演示影院");

    val isMediaServer: Boolean
        get() = this == EMBY || this == JELLYFIN

    val isCloudDrive: Boolean
        get() = this == QUARK || this == BAIDU || this == PAN115 || this == ALIYUN

    companion object {
        fun fromString(value: String): SourceType =
            entries.firstOrNull { it.name == value } ?: LOCAL_SAF
    }
}

enum class MediaType(val label: String) {
    MOVIE("电影"),
    SERIES("电视剧"),
    ANIME("动漫"),
    OTHER("其他");

    companion object {
        fun fromString(value: String): MediaType =
            entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class EnginePreference(val label: String, val shortLabel: String, val subtitle: String) {
    AUTO("智能双内核", "智能", "主流格式优先 Media3（含 libass 字幕与 FFmpeg 音频），冷门封装自动切 MPV"),
    MEDIA3("Media3 (libass + FFmpeg)", "Media3", "原生硬解、低功耗、HDR/杜比视界透传、内置 libass 特效字幕与 FFmpeg 音频"),
    MPV("libmpv (FFmpeg + libass)", "MPV", "全格式兼容、原生 libass 特效字幕、实时 GPU 调色与色调映射");

    companion object {
        fun fromString(value: String): EnginePreference =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

enum class CacheMode(val label: String) {
    OFF("关闭"),
    MEMORY("内存"),
    DISK("磁盘");

    companion object {
        fun fromString(value: String): CacheMode =
            entries.firstOrNull { it.name == value } ?: MEMORY
    }
}

enum class HardwareAccelMode(val label: String) {
    AUTO("自动"),
    ON("开启"),
    OFF("关闭");

    companion object {
        fun fromString(value: String): HardwareAccelMode =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

enum class HdrOutputMode(val label: String) {
    AUTO("自动"),
    TO_SDR("转 SDR");

    companion object {
        fun fromString(value: String): HdrOutputMode =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

enum class ExternalSubRule(val label: String) {
    SAME_NAME("同目录 · 同名"),
    ALL_IN_DIR("同目录 · 全部"),
    OFF("关闭");

    companion object {
        fun fromString(value: String): ExternalSubRule =
            entries.firstOrNull { it.name == value } ?: SAME_NAME
    }
}

enum class AspectMode(val label: String) {
    FIT("自适应"),
    ORIGINAL("原始"),
    FILL("填满"),
    ZOOM("裁剪放大"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3"),
    RATIO_21_9("21:9");

    companion object {
        val PRIMARY_MODES = listOf(FIT, ORIGINAL, FILL)

        fun fromString(value: String): AspectMode =
            entries.firstOrNull { it.name == value } ?: FIT
    }
}

enum class SubtitleEncoding(val label: String, val codepage: String) {
    AUTO("自动检测", "auto"),
    UTF8("UTF-8", "utf-8"),
    GB18030("简体中文 (GB18030)", "gb18030"),
    BIG5("繁体中文 (Big5)", "big5"),
    SHIFT_JIS("日文 (Shift-JIS)", "shift_jis");

    companion object {
        fun fromCodepage(cp: String): SubtitleEncoding =
            entries.firstOrNull { it.codepage.equals(cp, ignoreCase = true) } ?: AUTO
    }
}

enum class UpdateDownloadRoute(val label: String, val shortLabel: String) {
    AUTO("自动优选（国内镜像 + GitHub 兜底）", "自动优选"),
    DIRECT("GitHub 官方直连", "官方直连"),
    CUSTOM("自定义加速代理优先", "自定义代理");

    companion object {
        fun fromString(value: String): UpdateDownloadRoute =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}

@Serializable
data class SourceConfig(
    val host: String = "",
    val port: Int = 0,
    val shareName: String = "",
    val basePath: String = "/",
    val baseUrl: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val apiKey: String = "",
    val userId: String = "",
    val treeUri: String = "",
    val fileUris: List<String> = emptyList(),
    val useHttps: Boolean = false,
    val ignoreSslErrors: Boolean = false,
    val customHeaders: Map<String, String> = emptyMap(),
    val presetTag: String = "", // e.g., "OPENLIST", "CLOUDDRIVE2", "PAN123", "PIKPAK", "JIANGUOYUN"
    val authCookie: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val driveId: String = "",
    val rootFolderId: String = "",
    val userAgent: String = ""
)

@Serializable
data class CastMember(
    val name: String,
    val character: String = "",
    val profileUrl: String? = null
)

@Serializable
data class TechSpecs(
    val resolution: String? = null,
    val hdr: String? = null,
    val codec: String? = null,
    val audio: String? = null,
    val sourceTag: String? = null
)

enum class SubtitleVisualStyle(val label: String, val badge: String) {
    CLASSIC("常规", "标准"),
    BLACK_STROKE("黑边描边", "黑边"),
    WHITE_STROKE("白边黑字", "白边"),
    PURE_BLACK("纯黑字幕", "纯黑"),
    WHITE_BOX("白底黑字", "白底"),
    BORDER_BOX("边框字幕", "边框");

    companion object {
        fun fromString(value: String): SubtitleVisualStyle =
            entries.firstOrNull { it.name == value } ?: CLASSIC
    }
}

@Serializable
data class SubtitleStyleConfig(
    val fontSizeSp: Float = 20f,
    val bottomPaddingDp: Float = 28f,
    val textColorArgb: Long = 0xFFFFFFFF,
    val outlineColorArgb: Long = 0xFF000000,
    val backgroundBoxAlpha: Float = 0.45f,
    val visualStyle: String = SubtitleVisualStyle.CLASSIC.name,
    val boldText: Boolean = false,
    val italicText: Boolean = false,
    val encoding: String = "auto"
)

enum class HomeSectionId(val label: String) {
    CONTINUE_WATCHING("继续观看"),
    MOVIES("电影"),
    SERIES("电视剧"),
    ANIME("动漫"),
    WATCHED("已观看"),
    UNWATCHED("未观看"),
    OTHER("其他");

    companion object {
        val DEFAULT_ORDER: List<String> = entries.map { it.name }

        fun fromString(value: String): HomeSectionId? =
            entries.firstOrNull { it.name == value }

        fun normalizeOrder(raw: List<String>): List<HomeSectionId> {
            val valid = raw.mapNotNull { fromString(it) }.distinct()
            val missing = entries.filter { it !in valid }
            return valid + missing
        }
    }
}

@Serializable
data class AppSettings(
    val enginePreference: String = EnginePreference.AUTO.name,
    val hardwareDecoding: Boolean = true,
    val hardwareAccelMode: String = HardwareAccelMode.AUTO.name, // AUTO, ON, OFF
    val defaultAspectMode: String = AspectMode.FIT.name, // FIT, ORIGINAL, FILL
    val hdrOutputMode: String = HdrOutputMode.AUTO.name, // AUTO, TO_SDR
    val mpvToneMapping: Boolean = true,
    val cacheMode: String = CacheMode.MEMORY.name,
    val networkBufferSec: Int = 0, // 0 = 自动, 5, 15, 30
    val cacheLimitMb: Int = 0, // 0 = 自动, 128, 256
    val bufferCacheMb: Int = 64,
    val diskCacheLimitMb: Int = 1024,
    val fastForwardSec: Int = 10,
    val rewindSec: Int = 10,
    val doubleTapSeekSec: Int = 10,
    val longPressSpeed: Float = 2.0f,
    val resumePolicy: String = "RESUME", // RESUME, ASK, START_OVER
    val autoPlayNextEpisode: Boolean = true,
    val autoSkipIntroOutro: Boolean = false,
    val autoMarkWatched95: Boolean = true,
    val rememberPlaybackSpeed: Boolean = false,
    val defaultPlaybackSpeed: Float = 1.0f,
    val lastPlaybackSpeed: Float = 1.0f,
    val autoEnterPip: Boolean = true,
    val hapticFeedback: Boolean = true,
    val cellularWarning: Boolean = true,
    val defaultSkipIntroSec: Int = 0,
    val autoLoadExternalSubRule: String = ExternalSubRule.SAME_NAME.name,
    val autoLoadEmbeddedSub: Boolean = true,
    val preferredSubLanguage: String = "自动",
    val preferredAudioLanguage: String = "简体中文",
    val hdrSubtitleMode: String = "自动",
    val tmdbApiKey: String = "",
    val tmdbApiBaseUrl: String = "https://api.themoviedb.org/3",
    val tmdbImageBaseUrl: String = "https://image.tmdb.org/t/p",
    val metadataLanguage: String = "zh-CN",
    val preferLocalNfo: Boolean = true,
    val autoFetchOnlinePosters: Boolean = true,
    val autoFetchTmdbEpisodeStills: Boolean = true,
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val webDavSyncUrl: String = "",
    val webDavSyncUser: String = "",
    val webDavSyncPassword: String = "",
    val lastSyncTimeMs: Long = 0L,
    val darkThemeMode: String = "SYSTEM", // SYSTEM, DARK, LIGHT
    val autoCheckUpdates: Boolean = true,
    val updateDownloadRoute: String = UpdateDownloadRoute.AUTO.name,
    val customUpdateMirrorPrefix: String = "",
    val ignoredUpdateVersionCode: Int = 0,
    val lastUpdateCheckMs: Long = 0L,
    val preventHdrMaxBrightness: Boolean = true,
    val autoExternalDisplayOutput: Boolean = true,
    val videoScale: Float = 1.0f,
    val externalAspectMode: String = AspectMode.FIT.name,
    val externalVideoScale: Float = 1.0f,
    val externalSubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(
        fontSizeSp = 26f,
        bottomPaddingDp = 16f
    ),
    val homeSectionOrder: List<String> = HomeSectionId.DEFAULT_ORDER,
    val hiddenHomeSections: List<String> = emptyList(),
    val homeSortMode: String = "RECENT_ADDED"
) {
    val effectiveHardwareDecoding: Boolean
        get() = when (HardwareAccelMode.fromString(hardwareAccelMode)) {
            HardwareAccelMode.OFF -> false
            HardwareAccelMode.ON, HardwareAccelMode.AUTO -> hardwareDecoding
        }

    val effectiveCacheLimitMb: Int
        get() = if (cacheLimitMb > 0) cacheLimitMb else bufferCacheMb.coerceIn(32, 256)

    val effectiveNetworkBufferSec: Int
        get() = if (networkBufferSec > 0) networkBufferSec else 15

    val hasCustomTmdbMirror: Boolean
        get() {
            val base = tmdbApiBaseUrl.trim().lowercase()
            return (base.startsWith("https://") || base.startsWith("http://")) &&
                !base.contains("api.themoviedb.org")
        }

    val hasTmdbAccess: Boolean
        get() = tmdbApiKey.trim().isNotEmpty() || hasCustomTmdbMirror

    fun effectiveAspectMode(isExternalOutput: Boolean): AspectMode =
        AspectMode.fromString(if (isExternalOutput) externalAspectMode else defaultAspectMode)

    fun effectiveVideoScale(isExternalOutput: Boolean): Float =
        (if (isExternalOutput) externalVideoScale else videoScale).coerceIn(0.50f, 1.50f)

    fun effectiveSubtitleStyle(isExternalOutput: Boolean): SubtitleStyleConfig =
        if (isExternalOutput) externalSubtitleStyle else subtitleStyle

    fun withDisplayProfile(
        isExternalOutput: Boolean,
        aspectMode: AspectMode? = null,
        videoScale: Float? = null,
        subtitleStyle: SubtitleStyleConfig? = null
    ): AppSettings = if (isExternalOutput) {
        copy(
            externalAspectMode = aspectMode?.name ?: externalAspectMode,
            externalVideoScale = videoScale?.coerceIn(0.50f, 1.50f) ?: externalVideoScale,
            externalSubtitleStyle = subtitleStyle ?: externalSubtitleStyle
        )
    } else {
        copy(
            defaultAspectMode = aspectMode?.name ?: defaultAspectMode,
            videoScale = videoScale?.coerceIn(0.50f, 1.50f) ?: this.videoScale,
            subtitleStyle = subtitleStyle ?: this.subtitleStyle
        )
    }

    fun resolvedHomeSections(): List<HomeSectionId> =
        HomeSectionId.normalizeOrder(homeSectionOrder)

    fun isHomeSectionVisible(section: HomeSectionId): Boolean =
        section.name !in hiddenHomeSections

    fun withHomeSectionVisibility(section: HomeSectionId, visible: Boolean): AppSettings {
        val allOrdered = resolvedHomeSections()
        val currentVisible = allOrdered.filter { isHomeSectionVisible(it) }
        val currentHidden = allOrdered.filterNot { isHomeSectionVisible(it) }
        return if (visible) {
            val nextVisible = if (section in currentVisible) currentVisible else currentVisible + section
            val nextHidden = currentHidden.filter { it != section }
            copy(
                homeSectionOrder = (nextVisible + nextHidden).map { it.name },
                hiddenHomeSections = nextHidden.map { it.name }
            )
        } else {
            val nextVisible = currentVisible.filter { it != section }
            val nextHidden = if (section in currentHidden) currentHidden else currentHidden + section
            copy(
                homeSectionOrder = (nextVisible + nextHidden).map { it.name },
                hiddenHomeSections = nextHidden.map { it.name }
            )
        }
    }

    fun withVisibleHomeSectionsOrder(visibleOrdered: List<HomeSectionId>): AppSettings {
        val visibleUnique = visibleOrdered.distinct()
        val visibleSet = visibleUnique.toSet()
        val remainingHidden = resolvedHomeSections().filter { it !in visibleSet }
        return copy(
            homeSectionOrder = (visibleUnique + remainingHidden).map { it.name },
            hiddenHomeSections = remainingHidden.map { it.name }
        )
    }

    fun withHomeConfig(
        visibleOrdered: List<HomeSectionId>,
        hiddenOrdered: List<HomeSectionId>,
        sortModeName: String
    ): AppSettings {
        val visibleUnique = visibleOrdered.distinct()
        val visibleSet = visibleUnique.toSet()
        val hiddenUnique = hiddenOrdered.distinct().filter { it !in visibleSet }
        val covered = visibleSet + hiddenUnique.toSet()
        val missing = HomeSectionId.entries.filter { it !in covered }
        val finalHidden = hiddenUnique + missing
        return copy(
            homeSectionOrder = (visibleUnique + finalHidden).map { it.name },
            hiddenHomeSections = finalHidden.map { it.name },
            homeSortMode = sortModeName
        )
    }

    fun withMovedHomeSection(section: HomeSectionId, delta: Int): AppSettings {
        val current = resolvedHomeSections().toMutableList()
        val idx = current.indexOf(section)
        if (idx < 0) return this
        val target = (idx + delta).coerceIn(0, current.lastIndex)
        if (target == idx) return this
        current.removeAt(idx)
        current.add(target, section)
        return copy(homeSectionOrder = current.map { it.name })
    }

    fun withResetHomeSections(): AppSettings = copy(
        homeSectionOrder = HomeSectionId.DEFAULT_ORDER,
        hiddenHomeSections = emptyList()
    )
}

data class ContinueWatchingItem(
    val mediaItemId: String,
    val fileId: String,
    val title: String,
    val subtitle: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val mediaType: MediaType,
    val year: Int? = null,
    val genres: String = "",
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val resolutionBadge: String?,
    val hdrBadge: String?
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingMs: Long
        get() = (durationMs - positionMs).coerceAtLeast(0L)
}
