package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.model.MediaType

/**
 * Single source of truth classifying library items into Lumo's 4 top-level categories:
 * - 电影 ([MediaType.MOVIE])
 * - 电视剧 ([MediaType.SERIES])
 * - 动漫 ([MediaType.ANIME])
 * - 其他 ([MediaType.OTHER])
 *
 * Also distinguishes episodic anime/courses from single-film anime movies so detail pages
 * and poster cards always choose the right episode selector vs. multi-version file list.
 */
object MediaCategoryClassifier {

    const val USER_OVERRIDE_TAG = "user_override"

    private val ANIME_GENRE_KEYWORDS = setOf(
        "动画", "动漫", "番剧", "日本动画", "国产动画", "欧美动画",
        "animation", "anime", "漫画改", "轻小说改", "漫改", "gal改", "游戏改"
    )

    private val ANIME_FOLDER_KEYWORDS = setOf(
        "anime", "animation", "bangumi", "动漫", "动画", "番剧", "新番", "日漫", "国漫", "剧场版动画"
    )

    private val OTHER_FOLDER_KEYWORDS = setOf(
        "other", "others", "misc", "dcim", "camera", "screenshots", "screenrecorder",
        "其他", "其它", "杂项", "录屏", "录像", "相机", "教程", "课程", "网课", "公开课", "讲座", "会议"
    )

    private val ANIME_TITLE_OR_FILE_REGEX = Regex(
        """(?i)(剧场版|劇場版|(?<![a-z0-9])(?:ncop|nced|ova|oad|oav)(?![a-z0-9])|\[(vcb-studio|lolihouse|nekomoe[^]]*|ani|sakurato|lilith-raws|subsplease|erai-raws|reinforce|moozzi2|漫猫[^]]*|动漫国[^]]*|喵萌[^]]*|桜都[^]]*|千夏[^]]*|北宇治[^]]*|幻樱[^]]*|极影[^]]*|澄空[^]]*|诸神[^]]*)\])"""
    )

    private val OTHER_TITLE_OR_FILE_REGEX = Regex(
        """(?i)(^(?:vid|img|mov|dji|gopr|mvi|pxl|svid|screenrecorder|screen_recording|wx_camera|mmexport)[_\-\s]?\d*|录屏|屏幕录制|监控录像|行车记录|教程|公开课|网课|实操课|讲座|培训课|会议记录|发布会|测试视频|测试片|样片|未命名剧集|\bvlog\b)"""
    )

    fun resolveCategory(
        item: MediaItemEntity,
        files: List<MediaFileEntity> = emptyList()
    ): MediaType {
        // 1. User manual category override always wins
        if (item.externalServerItemId == USER_OVERRIDE_TAG) {
            return MediaType.fromString(item.mediaType)
        }

        // 2. Explicit ANIME / OTHER already stored on entity
        if (item.mediaType == MediaType.ANIME.name) return MediaType.ANIME
        if (item.mediaType == MediaType.OTHER.name) return MediaType.OTHER

        // 3. Automatic Anime detection (works seamlessly on existing v2.5.x DB items too!)
        if (isAnimeItem(item, files)) return MediaType.ANIME

        // 4. Automatic Other detection for unmatched raw clips / tutorials / misc folders
        if (isOtherItem(item, files)) return MediaType.OTHER

        // 5. Standard Movie vs TV Series
        return if (item.mediaType == MediaType.SERIES.name) MediaType.SERIES else MediaType.MOVIE
    }

    /**
     * Determines whether an item should render episodic UI (Season picker + 16:9 episode cards + episode count badge)
     * rather than single-work / multi-quality movie edition list.
     */
    fun isEpisodic(
        item: MediaItemEntity,
        files: List<MediaFileEntity> = emptyList()
    ): Boolean {
        if (item.mediaType == MediaType.SERIES.name) return true
        if (item.mediaType == MediaType.MOVIE.name && resolveCategory(item, files) == MediaType.MOVIE) {
            return false
        }
        if ((item.totalEpisodes ?: 0) > 1) return true
        if (item.id.startsWith("series:") || item.id.contains(":series:")) return true
        if (item.id.startsWith("movie:") || item.id.contains(":movie:")) {
            // Even if an anime movie was matched, single-movie IDs are non-episodic unless multiple numbered episodes exist
            val distinctEps = files.mapNotNull { f -> f.episodeNumber?.let { "${f.seasonNumber ?: 1}:$it" } }.distinct()
            return distinctEps.size >= 2
        }
        if (files.any { it.seasonNumber == 0 }) return true
        val epFiles = files.filter { it.episodeNumber != null }
        if (epFiles.size >= 2) return true
        if (epFiles.size == 1 && (epFiles.first().episodeNumber ?: 0) >= 1) return true
        return false
    }

    fun inferPass1MediaType(
        parsed: ParsedMediaName,
        fileName: String,
        parentFolder: String,
        grandParentFolder: String
    ): MediaType {
        if (hasAnimePathOrNameSignal(parsed.cleanTitle, fileName, parentFolder, grandParentFolder)) {
            return MediaType.ANIME
        }
        if (!parsed.isSeries && parsed.year == null &&
            hasOtherPathOrNameSignal(parsed.cleanTitle, fileName, parentFolder, grandParentFolder)
        ) {
            return MediaType.OTHER
        }
        return if (parsed.isSeries) MediaType.SERIES else MediaType.MOVIE
    }

    fun inferEnrichedMediaType(
        baseIsSeries: Boolean,
        title: String,
        originalTitle: String?,
        genres: List<String>,
        tmdbId: Int?,
        castRoles: List<String>,
        fileName: String,
        parentFolder: String,
        grandParentFolder: String,
        isMatched: Boolean,
        year: Int?
    ): MediaType {
        val hasAnimeGenre = genres.any { g ->
            val norm = g.trim().lowercase()
            norm in ANIME_GENRE_KEYWORDS || norm.contains("动画") || norm.contains("动漫") || norm == "animation" || norm == "anime"
        }
        val isBangumiAnime = tmdbId != null && tmdbId in -9_999_999..-1 && castRoles.none { it == "演员" }
        val hasNameAnime = hasAnimePathOrNameSignal(title, fileName, parentFolder, grandParentFolder) ||
            (originalTitle != null && ANIME_TITLE_OR_FILE_REGEX.containsMatchIn(originalTitle))

        if (hasAnimeGenre || isBangumiAnime || hasNameAnime) {
            return MediaType.ANIME
        }
        if (!isMatched && !baseIsSeries && year == null &&
            hasOtherPathOrNameSignal(title, fileName, parentFolder, grandParentFolder)
        ) {
            return MediaType.OTHER
        }
        return if (baseIsSeries) MediaType.SERIES else MediaType.MOVIE
    }

    internal fun isAnimeItem(
        item: MediaItemEntity,
        files: List<MediaFileEntity>
    ): Boolean {
        val genreTokens = item.genres
            .split("/", ",", "，", "·", "|")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (genreTokens.any { it in ANIME_GENRE_KEYWORDS || it.contains("动画") || it.contains("动漫") }) {
            return true
        }
        // Bangumi synthetic IDs (-1 .. -9_999_999) without live-action "演员" credits are Anime subjects
        if (item.tmdbId != null && item.tmdbId in -9_999_999..-1 && !item.castJson.contains("\"演员\"")) {
            return true
        }
        if (ANIME_TITLE_OR_FILE_REGEX.containsMatchIn(item.title)) return true
        if (item.originalTitle != null && ANIME_TITLE_OR_FILE_REGEX.containsMatchIn(item.originalTitle)) return true

        for (f in files) {
            if (hasAnimePathOrNameSignal("", f.fileName, f.parentFolder, "")) return true
        }
        return false
    }

    internal fun isOtherItem(
        item: MediaItemEntity,
        files: List<MediaFileEntity>
    ): Boolean {
        if (item.isMatched) return false
        if (OTHER_TITLE_OR_FILE_REGEX.containsMatchIn(item.title)) return true
        if (item.year == null && files.none { it.episodeNumber != null }) {
            for (f in files) {
                if (hasOtherPathOrNameSignal("", f.fileName, f.parentFolder, "")) return true
            }
        }
        return false
    }

    internal fun hasAnimePathOrNameSignal(
        cleanTitle: String,
        fileName: String,
        parentFolder: String,
        grandParentFolder: String
    ): Boolean {
        if (parentFolder.trim().lowercase() in ANIME_FOLDER_KEYWORDS) return true
        if (grandParentFolder.trim().lowercase() in ANIME_FOLDER_KEYWORDS) return true
        if (cleanTitle.isNotBlank() && ANIME_TITLE_OR_FILE_REGEX.containsMatchIn(cleanTitle)) return true
        if (fileName.isNotBlank() && ANIME_TITLE_OR_FILE_REGEX.containsMatchIn(fileName)) return true
        if (parentFolder.isNotBlank() && ANIME_TITLE_OR_FILE_REGEX.containsMatchIn(parentFolder)) return true
        return false
    }

    internal fun hasOtherPathOrNameSignal(
        cleanTitle: String,
        fileName: String,
        parentFolder: String,
        grandParentFolder: String
    ): Boolean {
        val pLower = parentFolder.trim().lowercase()
        val gLower = grandParentFolder.trim().lowercase()
        if (pLower in OTHER_FOLDER_KEYWORDS || gLower in OTHER_FOLDER_KEYWORDS) return true
        val stem = fileName.substringBeforeLast('.')
        if (stem.isNotBlank() && OTHER_TITLE_OR_FILE_REGEX.containsMatchIn(stem)) return true
        if (cleanTitle.isNotBlank() && OTHER_TITLE_OR_FILE_REGEX.containsMatchIn(cleanTitle)) return true
        return false
    }
}
