package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.local.SettingsStore
import io.github.cinevault.player.data.model.ExternalSubRule
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.vfs.EmbyJellyfinClient
import io.github.cinevault.player.data.vfs.MediaExtensions
import io.github.cinevault.player.data.vfs.StrmParser
import io.github.cinevault.player.data.vfs.VfsFile
import io.github.cinevault.player.data.vfs.VfsProvider
import io.github.cinevault.player.data.vfs.VfsRegistry
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ScanStatus(
    val isScanning: Boolean = false,
    val sourceName: String = "",
    val scannedFiles: Int = 0,
    val totalDiscovered: Int = 0,
    val currentFile: String = "",
    val lastError: String? = null
)

class MediaScannerAndScraper(
    private val db: CineVaultDatabase,
    private val vfsRegistry: VfsRegistry,
    private val tmdbClient: TmdbApiClient,
    private val publicMetadataClient: PublicMetadataClient,
    private val embyClient: EmbyJellyfinClient,
    private val settingsStore: SettingsStore
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = Mutex()

    @Volatile
    private var activeScanJob: Job? = null

    private val _scanStatus = MutableStateFlow(ScanStatus())
    val scanStatus: StateFlow<ScanStatus> = _scanStatus.asStateFlow()

    fun launchScanSource(source: MediaSourceEntity): Job {
        activeScanJob?.cancel()
        val job = scanScope.launch {
            deduplicateSources()
            scanSource(source)
        }
        activeScanJob = job
        return job
    }

    fun launchScanAllEnabledSources(): Job {
        activeScanJob?.cancel()
        val job = scanScope.launch {
            deduplicateSources()
            scanAllEnabledSources()
        }
        activeScanJob = job
        return job
    }

    /**
     * Deep clean & rebuild: removes duplicate/stale sources and re-classifies all local/network items cleanly.
     */
    fun launchDeepRebuildAllSources(): Job {
        activeScanJob?.cancel()
        val job = scanScope.launch {
            purgeGhostFilesAndSources()
            scanAllEnabledSources()
            consolidateDuplicateMovieItems()
        }
        activeScanJob = job
        return job
    }

    /**
     * One-tap home logo action: executes deep clean, scans all enabled sources,
     * consolidates multi-version movies, and fills missing online posters & metadata in one flow.
     */
    fun launchOneTapSyncAndScrape(): Job {
        activeScanJob?.cancel()
        val job = scanScope.launch {
            purgeGhostFilesAndSources()
            scanAllEnabledSources()
            consolidateDuplicateMovieItems()
            scanMutex.withLock {
                refreshPostersLocked(forceAll = false)
            }
            consolidateDuplicateMovieItems()
        }
        activeScanJob = job
        return job
    }

    private suspend fun purgeGhostFilesAndSources() {
        deduplicateSources()
        val allFiles = db.mediaFileDao().getAllFilesSnapshot()
        for (f in allFiles) {
            val isStrm = f.fileKind == "STRM" || MediaExtensions.isStrm(f.fileName)
            if (MediaFilenameParser.shouldSkipMediaFile(f.fileName, f.fileSize, isStrm)) {
                db.mediaFileDao().deleteById(f.id)
            }
        }
        val allItems = db.mediaItemDao().getAll()
        for (item in allItems) {
            val files = db.mediaFileDao().getByMediaItemId(item.id)
            if (files.isEmpty()) {
                db.mediaItemDao().deleteById(item.id)
            } else if (item.externalServerItemId != USER_OVERRIDE_TAG && item.posterUrl?.contains("lain.bgm.tv/r/800") == true) {
                db.mediaItemDao().upsert(item.copy(posterUrl = null, isMatched = false))
            }
        }
    }

    /**
     * Batch searches and fills posters for items missing posters (or all items if forceAll = true).
     */
    fun launchRefreshPosters(forceAll: Boolean = false): Job {
        activeScanJob?.cancel()
        val job = scanScope.launch {
            scanMutex.withLock {
                refreshPostersLocked(forceAll)
            }
            consolidateDuplicateMovieItems()
        }
        activeScanJob = job
        return job
    }

    private suspend fun refreshPostersLocked(forceAll: Boolean) {
        try {
            val settings = settingsStore.settings.value
            val hasTmdb = settings.tmdbApiKey.isNotBlank()
            val targets = db.mediaItemDao().getAll().filter { item ->
                forceAll ||
                    item.posterUrl.isNullOrBlank() ||
                    item.posterUrl.contains("lain.bgm.tv/r/800") ||
                    (item.releaseDate.isNullOrBlank() && item.region.isNullOrBlank() && (item.castJson.isBlank() || item.castJson == "[]"))
            }
            if (targets.isEmpty()) {
                _scanStatus.value = ScanStatus(isScanning = false, sourceName = "海报补全", currentFile = "")
                return
            }
            _scanStatus.value = ScanStatus(
                isScanning = true,
                sourceName = "海报搜索",
                scannedFiles = 0,
                totalDiscovered = targets.size,
                currentFile = "准备匹配 ${targets.size} 部影视海报…"
            )
            var idx = 0
            for (item in targets) {
                coroutineContext.ensureActive()
                idx++
                _scanStatus.update {
                    it.copy(
                        scannedFiles = idx,
                        totalDiscovered = targets.size,
                        currentFile = "正在搜索海报 ($idx/${targets.size})：${item.title}"
                    )
                }
                val itemFiles = db.mediaFileDao().getByMediaItemId(item.id)
                val isSeries = MediaCategoryClassifier.isEpisodic(item, itemFiles)
                val meta = if (hasTmdb) {
                    tmdbClient.searchAndFetch(item.title, item.year, isSeries, settings)
                        ?: publicMetadataClient.searchAndMatch(item.title, item.year, isSeries)
                } else {
                    publicMetadataClient.searchAndMatch(item.title, item.year, isSeries)
                }
                if (meta != null && (!meta.posterUrl.isNullOrBlank() || !item.posterUrl.isNullOrBlank())) {
                    val nextMediaType = if (item.externalServerItemId == USER_OVERRIDE_TAG) {
                        item.mediaType
                    } else if (meta.mediaType == MediaType.ANIME) {
                        MediaType.ANIME.name
                    } else {
                        MediaCategoryClassifier.resolveCategory(
                            item.copy(
                                tmdbId = meta.tmdbId.takeIf { it != 0 } ?: item.tmdbId,
                                genres = meta.genres.joinToString(" / ").ifBlank { item.genres },
                                isMatched = true
                            ),
                            itemFiles
                        ).name
                    }
                    db.mediaItemDao().upsert(
                        item.copy(
                            mediaType = nextMediaType,
                            tmdbId = meta.tmdbId.takeIf { it != 0 } ?: item.tmdbId,
                            title = if (item.externalServerItemId == USER_OVERRIDE_TAG) item.title else meta.title,
                            originalTitle = meta.originalTitle ?: item.originalTitle,
                            year = meta.year ?: item.year,
                            releaseDate = meta.releaseDate ?: item.releaseDate,
                            region = meta.region ?: item.region,
                            totalEpisodes = meta.totalEpisodes ?: item.totalEpisodes,
                            rating = meta.rating ?: item.rating,
                            overview = meta.overview ?: item.overview,
                            posterUrl = meta.posterUrl ?: item.posterUrl,
                            backdropUrl = meta.backdropUrl ?: item.backdropUrl,
                            genres = meta.genres.joinToString(" / ").ifBlank { item.genres },
                            castJson = if (meta.cast.isNotEmpty()) json.encodeToString(meta.cast) else item.castJson,
                            runtimeMinutes = meta.runtimeMinutes ?: item.runtimeMinutes,
                            isMatched = true,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            _scanStatus.value = ScanStatus(
                isScanning = false,
                sourceName = "海报搜索",
                scannedFiles = targets.size,
                totalDiscovered = targets.size
            )
        } catch (ce: CancellationException) {
            _scanStatus.update { it.copy(isScanning = false, currentFile = "") }
            throw ce
        } catch (ex: Exception) {
            _scanStatus.value = ScanStatus(
                isScanning = false,
                sourceName = "海报搜索",
                lastError = ex.message ?: "海报搜索异常"
            )
        }
    }

    /**
     * Merges different quality editions of the same Movie (e.g., 4K HDR MKV + 4K MP4 + 1080P)
     * into one canonical Movie card while preserving favorites, skip markers, and playback progress.
     */
    suspend fun consolidateDuplicateMovieItems() = withContext(Dispatchers.IO) {
        val filesByItem = db.mediaFileDao().getAllFilesSnapshot().groupBy { it.mediaItemId ?: "" }
        val allMovies = db.mediaItemDao().getAll().filter { item ->
            (item.mediaType == MediaType.MOVIE.name || item.mediaType == MediaType.ANIME.name) &&
                !MediaCategoryClassifier.isEpisodic(item, filesByItem[item.id].orEmpty())
        }
        if (allMovies.size < 2) return@withContext

        val groups = LinkedHashMap<String, MutableList<MediaItemEntity>>()
        for (movie in allMovies) {
            val normTitle = PublicMetadataClient.normalizeForCompare(movie.title)
                .ifBlank { movie.title.lowercase().trim() }
            val key = when {
                movie.tmdbId != null && movie.tmdbId != 0 -> "id:${movie.tmdbId}"
                normTitle.isNotBlank() && movie.year != null -> "ty:$normTitle|${movie.year}"
                normTitle.isNotBlank() -> "t:$normTitle"
                else -> "self:${movie.id}"
            }
            groups.getOrPut(key) { mutableListOf() }.add(movie)
        }

        // Also fold unmatched yearless movies into a matching titled+yeared movie if unique
        val byNormTitle = groups.values
            .filter { it.isNotEmpty() }
            .groupBy { PublicMetadataClient.normalizeForCompare(it.first().title) }
        val finalBuckets = mutableListOf<List<MediaItemEntity>>()
        val consumedIds = HashSet<String>()
        for ((norm, buckets) in byNormTitle) {
            if (norm.isNotBlank() && buckets.size > 1) {
                val flattened = buckets.flatten()
                val distinctYears = flattened.mapNotNull { it.year }.distinct()
                if (distinctYears.size <= 1) {
                    if (flattened.any { it.id !in consumedIds }) {
                        finalBuckets += flattened.filter { consumedIds.add(it.id) }
                    }
                    continue
                }
            }
            for (b in buckets) {
                val filtered = b.filter { consumedIds.add(it.id) }
                if (filtered.isNotEmpty()) finalBuckets += filtered
            }
        }

        for (bucket in finalBuckets) {
            if (bucket.size < 2) continue
            val winner = bucket.maxWith(
                compareBy<MediaItemEntity>(
                    { it.externalServerItemId == USER_OVERRIDE_TAG },
                    { !it.posterUrl.isNullOrBlank() && !it.posterUrl.contains("lain.bgm.tv/r/800") },
                    { it.isMatched },
                    { !it.overview.isNullOrBlank() },
                    { it.rating ?: 0f },
                    { it.isFavorite },
                    { -it.addedAt }
                )
            )
            var merged = winner
            for (loser in bucket) {
                if (loser.id == winner.id) continue
                db.mediaFileDao().reassignMediaItem(loser.id, winner.id)
                runCatching { db.progressDao().reassignMediaItem(loser.id, winner.id) }
                merged = merged.copy(
                    mediaType = if (merged.externalServerItemId != USER_OVERRIDE_TAG &&
                        (merged.mediaType == MediaType.ANIME.name || loser.mediaType == MediaType.ANIME.name)
                    ) {
                        MediaType.ANIME.name
                    } else {
                        merged.mediaType
                    },
                    tmdbId = merged.tmdbId ?: loser.tmdbId,
                    originalTitle = merged.originalTitle ?: loser.originalTitle,
                    year = merged.year ?: loser.year,
                    releaseDate = merged.releaseDate ?: loser.releaseDate,
                    region = merged.region ?: loser.region,
                    rating = merged.rating ?: loser.rating,
                    overview = merged.overview ?: loser.overview,
                    posterUrl = merged.posterUrl ?: loser.posterUrl,
                    backdropUrl = merged.backdropUrl ?: loser.backdropUrl,
                    genres = merged.genres.ifBlank { loser.genres },
                    castJson = if (merged.castJson.isBlank() || merged.castJson == "[]") loser.castJson else merged.castJson,
                    runtimeMinutes = merged.runtimeMinutes ?: loser.runtimeMinutes,
                    resolutionBadge = pickBestResolution(merged.resolutionBadge, loser.resolutionBadge),
                    hdrBadge = pickBestHdr(merged.hdrBadge, loser.hdrBadge),
                    audioBadge = pickBestAudio(merged.audioBadge, loser.audioBadge),
                    codecBadge = merged.codecBadge ?: loser.codecBadge,
                    isMatched = merged.isMatched || loser.isMatched,
                    isFavorite = merged.isFavorite || loser.isFavorite,
                    skipIntroSec = maxOf(merged.skipIntroSec, loser.skipIntroSec),
                    skipOutroSec = maxOf(merged.skipOutroSec, loser.skipOutroSec),
                    addedAt = minOf(merged.addedAt, loser.addedAt),
                    updatedAt = System.currentTimeMillis()
                )
                db.mediaItemDao().deleteById(loser.id)
            }
            db.mediaItemDao().upsert(merged)
        }
    }

    fun cancelScan() {
        activeScanJob?.cancel()
        activeScanJob = null
        _scanStatus.update {
            it.copy(
                isScanning = false,
                currentFile = "",
                lastError = null
            )
        }
    }

    fun dismissError() {
        _scanStatus.update { it.copy(lastError = null) }
    }

    private suspend fun deduplicateSources() {
        val all = db.sourceDao().getAll()
        val seenSafUris = HashMap<String, MediaSourceEntity>()
        val seenCloudKeys = HashMap<String, MediaSourceEntity>()
        for (src in all) {
            val type = SourceType.fromString(src.type)
            if (type == SourceType.LOCAL_SAF) {
                val treeUri = runCatching { json.decodeFromString<SourceConfig>(src.configJson).treeUri }
                    .getOrNull()?.trim().orEmpty()
                if (treeUri.isNotEmpty()) {
                    val existing = seenSafUris[treeUri]
                    if (existing == null) {
                        seenSafUris[treeUri] = src
                    } else {
                        // Delete duplicate SAF source pointing to the exact same folder/USB volume!
                        db.mediaFileDao().deleteBySourceId(src.id)
                        db.mediaItemDao().deleteBySourceId(src.id)
                        db.sourceDao().deleteById(src.id)
                    }
                }
            } else if (type.isCloudDrive) {
                val cfg = runCatching { json.decodeFromString<SourceConfig>(src.configJson) }.getOrNull()
                if (cfg != null) {
                    val credential = cfg.refreshToken.trim()
                        .ifBlank { cfg.authCookie.trim() }
                        .ifBlank { cfg.accessToken.trim() }
                    if (credential.isNotEmpty()) {
                        val folderId = cfg.rootFolderId.trim().ifBlank {
                            if (type == SourceType.ALIYUN) "root" else "0"
                        }
                        val driveTag = cfg.driveId.trim().ifBlank { cfg.presetTag.trim() }
                        val basePath = cfg.basePath.trim().ifBlank { "/" }
                        val cloudKey = "${type.name}|${credential.hashCode()}|$driveTag|$folderId|$basePath"
                        val existing = seenCloudKeys[cloudKey]
                        if (existing == null) {
                            seenCloudKeys[cloudKey] = src
                        } else {
                            db.mediaFileDao().deleteBySourceId(src.id)
                            db.mediaItemDao().deleteBySourceId(src.id)
                            db.sourceDao().deleteById(src.id)
                        }
                    }
                }
            }
        }
    }

    suspend fun scanSource(source: MediaSourceEntity): Result<Int> = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            // Verify source wasn't removed by deduplication
            val liveSource = db.sourceDao().getById(source.id) ?: return@withLock Result.success(0)
            val type = SourceType.fromString(liveSource.type)
            _scanStatus.value = ScanStatus(
                isScanning = true,
                sourceName = liveSource.name,
                currentFile = "正在连接媒体源…"
            )
            try {
                val count = when (type) {
                    SourceType.EMBY, SourceType.JELLYFIN -> scanEmbyJellyfin(liveSource)
                    SourceType.DEMO -> DemoCatalogSeeder.seedIntoDatabase(db, liveSource)
                    else -> scanVfsSource(liveSource)
                }
                db.sourceDao().updateScanMeta(liveSource.id, System.currentTimeMillis(), count)
                _scanStatus.value = ScanStatus(
                    isScanning = false,
                    sourceName = liveSource.name,
                    scannedFiles = count,
                    totalDiscovered = count
                )
                Result.success(count)
            } catch (ce: CancellationException) {
                _scanStatus.update {
                    if (it.sourceName == liveSource.name) {
                        it.copy(isScanning = false, currentFile = "")
                    } else {
                        it
                    }
                }
                throw ce
            } catch (ex: Exception) {
                _scanStatus.value = ScanStatus(
                    isScanning = false,
                    sourceName = liveSource.name,
                    lastError = ex.message ?: "读取媒体源失败，请检查存储或网络连接"
                )
                Result.failure(ex)
            }
        }
    }

    suspend fun scanAllEnabledSources() {
        val sources = db.sourceDao().getAll().filter { it.enabled }
        for (source in sources) {
            coroutineContext.ensureActive()
            scanSource(source)
        }
    }

    private suspend fun scanEmbyJellyfin(source: MediaSourceEntity): Int {
        val cfg = vfsRegistry.parseConfig(source)
        val syncResult = embyClient.syncLibrary(source.id, cfg).getOrThrow()
        if (syncResult.updatedConfig != cfg) {
            db.sourceDao().upsert(source.copy(configJson = json.encodeToString(syncResult.updatedConfig)))
        }
        db.mediaItemDao().deleteBySourceId(source.id)
        db.mediaFileDao().deleteBySourceId(source.id)
        db.mediaItemDao().upsertAll(syncResult.items)
        db.mediaFileDao().upsertAll(syncResult.files)
        return syncResult.files.size
    }

    private data class RawParsedEntry(
        val discovered: DiscoveredMediaFile,
        val dirPath: String,
        val parentFolder: String,
        val grandParentFolder: String,
        val parsed: ParsedMediaName
    )

    private data class PreparedEntry(
        val discovered: DiscoveredMediaFile,
        val parentFolder: String,
        val grandParentFolder: String,
        val parsed: ParsedMediaName,
        val fileId: String,
        val initialItemId: String,
        val initialType: MediaType
    )

    private suspend fun scanVfsSource(source: MediaSourceEntity): Int {
        val provider = vfsRegistry.createProvider(source) ?: return 0
        val sourceType = SourceType.fromString(source.type)
        val isLocalUriSource = sourceType == SourceType.LOCAL_SAF ||
            sourceType == SourceType.LOCAL_MEDIASTORE ||
            sourceType == SourceType.LOCAL_FILES
        val isCloudDrive = sourceType.isCloudDrive
        val settings = settingsStore.settings.value
        val externalSubRule = ExternalSubRule.fromString(settings.autoLoadExternalSubRule)

        val discovered = mutableListOf<DiscoveredMediaFile>()
        val walkBudget = WalkBudget(
            maxDirectories = if (isCloudDrive) MAX_CLOUD_VISITED_DIRECTORIES else MAX_VISITED_DIRECTORIES
        )

        collectFilesRecursive(
            provider = provider,
            dirPath = "/",
            depth = 0,
            maxDepth = if (isCloudDrive) MAX_CLOUD_DIRECTORY_DEPTH else MAX_DIRECTORY_DEPTH,
            isCloudDrive = isCloudDrive,
            externalSubRule = externalSubRule,
            budget = walkBudget,
            out = discovered
        )

        coroutineContext.ensureActive()
        _scanStatus.update {
            it.copy(
                totalDiscovered = discovered.size,
                currentFile = if (discovered.isEmpty()) "未在此目录发现可播放视频" else "正在整理与入库 ${discovered.size} 个视频…"
            )
        }

        val rawEntries = discovered.map { entry ->
            val dirPath = entry.file.path.substringBeforeLast('/', "").ifEmpty { "/" }
            val pathSegments = entry.file.path.trim('/').split('/')
            val parentFolder = if (pathSegments.size >= 2) pathSegments[pathSegments.size - 2] else ""
            val grandParentFolder = if (pathSegments.size >= 3) pathSegments[pathSegments.size - 3] else ""
            val parsed = MediaFilenameParser.parse(
                fileName = entry.file.name,
                parentFolder = parentFolder,
                grandParentFolder = grandParentFolder
            )
            RawParsedEntry(
                discovered = entry,
                dirPath = dirPath,
                parentFolder = parentFolder,
                grandParentFolder = grandParentFolder,
                parsed = parsed
            )
        }

        val refinedEntries = refineEntriesWithFolderContext(rawEntries)

        val existingSourceFiles = db.mediaFileDao().getBySourceId(source.id)
        val existingFilesById = existingSourceFiles.associateBy { it.id }
        val existingItemsById = db.mediaItemDao().getAll().associateBy { it.id }.toMutableMap()

        // Cross-source file deduplication key set (so overlapping folders don't duplicate episodes)
        val otherSourceFileSignatures = db.mediaFileDao().getAllFilesSnapshot()
            .filter { it.sourceId != source.id }
            .mapTo(HashSet()) { "${it.fileName.lowercase()}|${it.fileSize}" }

        val now = System.currentTimeMillis()
        val pass1Items = LinkedHashMap<String, MediaItemEntity>()
        val pass1Files = ArrayList<MediaFileEntity>(refinedEntries.size)
        val preparedEntries = ArrayList<PreparedEntry>(refinedEntries.size)
        val activeFileIds = HashSet<String>(refinedEntries.size * 2)
        val seenInThisSourceSignatures = HashSet<String>(refinedEntries.size * 2)

        for (raw in refinedEntries) {
            coroutineContext.ensureActive()
            val entry = raw.discovered
            val sig = "${entry.file.name.lowercase()}|${entry.file.size}"
            if (entry.file.size > 0L && (!seenInThisSourceSignatures.add(sig) || sig in otherSourceFileSignatures)) {
                continue
            }

            val parsed = raw.parsed
            val fileId = "file:${source.id}:${sha1Short(entry.file.path)}"
            activeFileIds += fileId
            val existingFile = existingFilesById[fileId]
            val isSeriesStructure = parsed.isSeries
            val targetType = MediaCategoryClassifier.inferPass1MediaType(
                parsed = parsed,
                fileName = entry.file.name,
                parentFolder = raw.parentFolder,
                grandParentFolder = raw.grandParentFolder
            )

            val normSeriesKey = PublicMetadataClient.normalizeForCompare(parsed.cleanTitle)
                .ifBlank { parsed.cleanTitle.lowercase() }
            val defaultLocalItemId = if (isSeriesStructure) {
                "series:${source.id}:${sha1Short(normSeriesKey)}"
            } else {
                // Multi-quality editions (e.g., 4K HDR MKV + 4K MP4 + 1080P) and multi-disc parts of the same movie share one Movie card!
                val movieKey = if (parsed.year != null) "$normSeriesKey|${parsed.year}" else normSeriesKey
                "movie:${sha1Short(movieKey)}"
            }

            // Only preserve previous itemId when explicitly overridden by user!
            // Recomputing local/public item IDs guarantees misclassified movies & slow r/800 posters heal automatically.
            val prevItem = existingFile?.mediaItemId?.let { existingItemsById[it] }
            val compatiblePrevType = prevItem != null && (
                prevItem.mediaType == targetType.name ||
                    (targetType == MediaType.ANIME && prevItem.mediaType in setOf(MediaType.MOVIE.name, MediaType.SERIES.name, MediaType.ANIME.name))
                )
            val keepPreviousItem = prevItem != null && (
                prevItem.externalServerItemId == USER_OVERRIDE_TAG ||
                    (prevItem.isMatched &&
                        compatiblePrevType &&
                        !prevItem.posterUrl.isNullOrBlank() &&
                        !prevItem.posterUrl.contains("lain.bgm.tv/r/800"))
                )
            val itemId = if (keepPreviousItem) prevItem!!.id else defaultLocalItemId

            if (existingFile?.mediaItemId != null && existingFile.mediaItemId != itemId) {
                runCatching { db.progressDao().updateMediaItemId(fileId, itemId) }
            }

            val existingItem = pass1Items[itemId] ?: existingItemsById[itemId]
            val effectiveType = if (existingItem?.externalServerItemId == USER_OVERRIDE_TAG) {
                MediaType.fromString(existingItem.mediaType)
            } else {
                targetType
            }
            val title = existingItem?.takeIf { it.isMatched }?.title ?: parsed.cleanTitle

            val fastItem = MediaItemEntity(
                id = itemId,
                mediaType = effectiveType.name,
                tmdbId = existingItem?.tmdbId ?: parsed.explicitTmdbId,
                title = title,
                originalTitle = existingItem?.originalTitle,
                sortTitle = title.lowercase(),
                year = existingItem?.year ?: parsed.year,
                releaseDate = existingItem?.releaseDate,
                region = existingItem?.region,
                totalEpisodes = existingItem?.totalEpisodes,
                rating = existingItem?.rating,
                overview = existingItem?.overview,
                posterUrl = entry.localPosterUri ?: existingItem?.posterUrl,
                backdropUrl = entry.localBackdropUri ?: existingItem?.backdropUrl,
                genres = existingItem?.genres.orEmpty(),
                castJson = existingItem?.castJson ?: "[]",
                runtimeMinutes = existingItem?.runtimeMinutes,
                resolutionBadge = pickBestResolution(parsed.techSpecs.resolution, existingItem?.resolutionBadge),
                hdrBadge = pickBestHdr(parsed.techSpecs.hdr, existingItem?.hdrBadge),
                audioBadge = pickBestAudio(parsed.techSpecs.audio, existingItem?.audioBadge),
                codecBadge = parsed.techSpecs.codec ?: existingItem?.codecBadge,
                sourceId = existingItem?.sourceId ?: source.id,
                externalServerItemId = existingItem?.externalServerItemId,
                isMatched = existingItem?.isMatched ?: false,
                isFavorite = existingItem?.isFavorite ?: false,
                skipIntroSec = existingItem?.skipIntroSec ?: settings.defaultSkipIntroSec,
                skipOutroSec = existingItem?.skipOutroSec ?: 0,
                addedAt = existingItem?.addedAt ?: now,
                updatedAt = now
            )
            pass1Items[itemId] = fastItem
            existingItemsById[itemId] = fastItem

            val isStrm = MediaExtensions.isStrm(entry.file.name)
            val localDirectUri = entry.file.extraUri?.takeIf { isLocalUriSource && !isStrm }
            val epLabel = parsed.episodeLabel
            val fastFile = MediaFileEntity(
                id = fileId,
                sourceId = source.id,
                mediaItemId = itemId,
                remotePath = entry.file.extraUri?.takeIf { isLocalUriSource || isCloudDrive } ?: entry.file.path,
                fileName = entry.file.name,
                parentFolder = raw.parentFolder,
                fileSize = entry.file.size,
                modifiedAt = entry.file.modifiedAt,
                durationMs = existingFile?.durationMs ?: 0L,
                fileKind = if (isStrm) "STRM" else "VIDEO",
                seasonNumber = parsed.season,
                episodeNumber = parsed.episode,
                episodeTitle = epLabel ?: existingFile?.episodeTitle,
                episodeOverview = existingFile?.episodeOverview,
                stillUrl = existingFile?.stillUrl,
                directStreamUrl = if (isCloudDrive && !isStrm) null else (localDirectUri ?: existingFile?.directStreamUrl),
                headersJson = existingFile?.headersJson,
                subtitlePathsJson = json.encodeToString(entry.matchingSubtitles),
                techSpecsJson = json.encodeToString(parsed.techSpecs)
            )
            pass1Files += fastFile
            preparedEntries += PreparedEntry(
                discovered = entry,
                parentFolder = raw.parentFolder,
                grandParentFolder = raw.grandParentFolder,
                parsed = parsed,
                fileId = fileId,
                initialItemId = itemId,
                initialType = effectiveType
            )
        }

        if (pass1Items.isNotEmpty()) {
            db.mediaItemDao().upsertAll(pass1Items.values.toList())
        }
        if (pass1Files.isNotEmpty()) {
            db.mediaFileDao().upsertAll(pass1Files)
        }

        for (oldFile in existingSourceFiles) {
            if (oldFile.id !in activeFileIds) {
                db.mediaFileDao().deleteById(oldFile.id)
            }
        }
        val allDbItems = db.mediaItemDao().getAll()
        for (oldItem in allDbItems) {
            if (db.mediaFileDao().getByMediaItemId(oldItem.id).isEmpty()) {
                db.mediaItemDao().deleteById(oldItem.id)
                existingItemsById.remove(oldItem.id)
            }
        }

        // =========================================================================
        // PASS 2: NFO / STRM / Domestic Fast Online Poster Enrichment
        // =========================================================================
        val hasTmdbKey = settings.tmdbApiKey.isNotBlank()
        val canFetchOnline = hasTmdbKey || settings.autoFetchOnlinePosters
        // Skip extra .nfo cloud download API calls unless online poster scraping is disabled
        val shouldReadLocalNfo = settings.preferLocalNfo && (!isCloudDrive || !canFetchOnline)

        val enrichCandidates = preparedEntries.filter { prep ->
            val hasNfo = shouldReadLocalNfo && prep.discovered.nfoPath != null
            val isStrm = MediaExtensions.isStrm(prep.discovered.file.name)
            val currentItem = existingItemsById[prep.initialItemId]
            val needsPoster = canFetchOnline && (
                currentItem?.posterUrl.isNullOrBlank() ||
                    currentItem?.posterUrl?.contains("lain.bgm.tv/r/800") == true ||
                    (currentItem.releaseDate.isNullOrBlank() && currentItem.region.isNullOrBlank() && (currentItem.castJson.isBlank() || currentItem.castJson == "[]"))
                )
            hasNfo || isStrm || needsPoster
        }

        if (enrichCandidates.isEmpty()) {
            consolidateDuplicateMovieItems()
            return pass1Files.size
        }

        val seasonEpisodeCache = mutableMapOf<Pair<Int, Int>, Map<Int, TmdbEpisodeInfo>>()
        val metadataLookupCache = mutableMapOf<String, TmdbMetadata?>()

        var processed = 0
        for (prep in enrichCandidates) {
            coroutineContext.ensureActive()
            processed++
            val entry = prep.discovered
            val parsed = prep.parsed
            _scanStatus.update {
                it.copy(
                    scannedFiles = processed,
                    totalDiscovered = enrichCandidates.size,
                    currentFile = "正在匹配海报 (${processed}/${enrichCandidates.size})：${parsed.cleanTitle}"
                )
            }

            var localNfo: ParsedNfo? = null
            if (shouldReadLocalNfo && entry.nfoPath != null) {
                provider.readText(entry.nfoPath)?.let { xml ->
                    localNfo = NfoParser.parse(xml)
                }
            }

            val effectiveTmdbId = parsed.explicitTmdbId ?: localNfo?.tmdbId
            val currentItemBefore = existingItemsById[prep.initialItemId]
            val isSeriesStructure = when {
                currentItemBefore?.externalServerItemId == USER_OVERRIDE_TAG &&
                    currentItemBefore.mediaType == MediaType.SERIES.name -> true
                currentItemBefore?.externalServerItemId == USER_OVERRIDE_TAG &&
                    currentItemBefore.mediaType == MediaType.MOVIE.name -> false
                localNfo?.rootType == "tvshow" || localNfo?.rootType == "episodedetails" -> true
                parsed.isSeries || prep.initialType == MediaType.SERIES -> true
                else -> false
            }
            val lookupType = if (isSeriesStructure) MediaType.SERIES else MediaType.MOVIE

            val searchTitle = localNfo?.title ?: parsed.cleanTitle
            val searchYear = localNfo?.year ?: parsed.year
            val cacheKey = "${lookupType.name}:${effectiveTmdbId ?: "${searchTitle.lowercase()}|$searchYear"}"

            val onlineMeta = if (canFetchOnline) {
                metadataLookupCache.getOrPut(cacheKey) {
                    when {
                        hasTmdbKey && effectiveTmdbId != null && effectiveTmdbId > 0 ->
                            tmdbClient.fetchDetails(effectiveTmdbId, lookupType, settings)
                        hasTmdbKey ->
                            tmdbClient.searchAndFetch(
                                query = searchTitle,
                                year = searchYear,
                                isSeries = isSeriesStructure,
                                settings = settings
                            ) ?: if (settings.autoFetchOnlinePosters) {
                                publicMetadataClient.searchAndMatch(searchTitle, searchYear, isSeriesStructure)
                            } else {
                                null
                            }
                        settings.autoFetchOnlinePosters ->
                            publicMetadataClient.searchAndMatch(searchTitle, searchYear, isSeriesStructure)
                        else -> null
                    }
                }
            } else {
                null
            }

            val mergedGenresList = localNfo?.genres?.takeIf { it.isNotEmpty() } ?: onlineMeta?.genres.orEmpty()
            val mergedCastList = localNfo?.cast?.takeIf { it.isNotEmpty() } ?: onlineMeta?.cast.orEmpty()
            val targetType = when {
                currentItemBefore?.externalServerItemId == USER_OVERRIDE_TAG ->
                    MediaType.fromString(currentItemBefore.mediaType)
                onlineMeta?.mediaType == MediaType.ANIME -> MediaType.ANIME
                else -> MediaCategoryClassifier.inferEnrichedMediaType(
                    baseIsSeries = isSeriesStructure,
                    title = localNfo?.title ?: onlineMeta?.title ?: parsed.cleanTitle,
                    originalTitle = localNfo?.originalTitle ?: onlineMeta?.originalTitle,
                    genres = mergedGenresList,
                    tmdbId = onlineMeta?.tmdbId ?: effectiveTmdbId,
                    castRoles = mergedCastList.map { it.character },
                    fileName = entry.file.name,
                    parentFolder = prep.parentFolder,
                    grandParentFolder = prep.grandParentFolder,
                    isMatched = onlineMeta != null || localNfo != null,
                    year = localNfo?.year ?: onlineMeta?.year ?: parsed.year
                )
            }

            val idKind = if (isSeriesStructure) "series" else "movie"
            val finalItemId = when {
                onlineMeta != null && onlineMeta.tmdbId > 0 ->
                    "tmdb:$idKind:${onlineMeta.tmdbId}"
                onlineMeta != null && onlineMeta.tmdbId < 0 ->
                    "pub:$idKind:${kotlin.math.abs(onlineMeta.tmdbId)}"
                isSeriesStructure -> {
                    val key = PublicMetadataClient.normalizeForCompare(localNfo?.title ?: parsed.cleanTitle)
                        .ifBlank { (localNfo?.title ?: parsed.cleanTitle).lowercase() }
                    "series:${source.id}:${sha1Short(key)}"
                }
                else -> prep.initialItemId
            }

            val existingItem = existingItemsById[finalItemId] ?: existingItemsById[prep.initialItemId]
            val title = localNfo?.title ?: onlineMeta?.title ?: existingItem?.title ?: parsed.cleanTitle
            val resolvedItem = MediaItemEntity(
                id = finalItemId,
                mediaType = targetType.name,
                tmdbId = onlineMeta?.tmdbId ?: effectiveTmdbId ?: existingItem?.tmdbId,
                title = title,
                originalTitle = localNfo?.originalTitle ?: onlineMeta?.originalTitle ?: existingItem?.originalTitle,
                sortTitle = title.lowercase(),
                year = localNfo?.year ?: onlineMeta?.year ?: parsed.year ?: existingItem?.year,
                releaseDate = onlineMeta?.releaseDate ?: existingItem?.releaseDate,
                region = onlineMeta?.region ?: existingItem?.region,
                totalEpisodes = onlineMeta?.totalEpisodes ?: existingItem?.totalEpisodes,
                rating = localNfo?.rating ?: onlineMeta?.rating ?: existingItem?.rating,
                overview = localNfo?.overview ?: onlineMeta?.overview ?: existingItem?.overview,
                posterUrl = entry.localPosterUri ?: localNfo?.posterUrl ?: onlineMeta?.posterUrl ?: existingItem?.posterUrl,
                backdropUrl = entry.localBackdropUri ?: localNfo?.backdropUrl ?: onlineMeta?.backdropUrl ?: existingItem?.backdropUrl,
                genres = (localNfo?.genres?.takeIf { it.isNotEmpty() } ?: onlineMeta?.genres.orEmpty())
                    .joinToString(" / ").ifBlank { existingItem?.genres.orEmpty() },
                castJson = (localNfo?.cast?.takeIf { it.isNotEmpty() } ?: onlineMeta?.cast.orEmpty())
                    .takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }
                    ?: existingItem?.castJson ?: "[]",
                runtimeMinutes = localNfo?.runtimeMinutes ?: onlineMeta?.runtimeMinutes ?: existingItem?.runtimeMinutes,
                resolutionBadge = pickBestResolution(parsed.techSpecs.resolution, existingItem?.resolutionBadge),
                hdrBadge = pickBestHdr(parsed.techSpecs.hdr, existingItem?.hdrBadge),
                audioBadge = pickBestAudio(parsed.techSpecs.audio, existingItem?.audioBadge),
                codecBadge = parsed.techSpecs.codec ?: existingItem?.codecBadge,
                sourceId = existingItem?.sourceId ?: source.id,
                externalServerItemId = existingItem?.externalServerItemId,
                isMatched = onlineMeta != null || localNfo != null || (existingItem?.isMatched == true),
                isFavorite = existingItem?.isFavorite ?: false,
                skipIntroSec = existingItem?.skipIntroSec ?: settings.defaultSkipIntroSec,
                skipOutroSec = existingItem?.skipOutroSec ?: 0,
                addedAt = existingItem?.addedAt ?: now,
                updatedAt = System.currentTimeMillis()
            )
            db.mediaItemDao().upsert(resolvedItem)
            existingItemsById[finalItemId] = resolvedItem

            var epTitle: String? = null
            var epOverview: String? = null
            var epStill: String? = null
            if (hasTmdbKey && isSeriesStructure && onlineMeta != null && onlineMeta.tmdbId > 0 && parsed.season != null && parsed.season > 0 && parsed.episode != null) {
                val epMap = seasonEpisodeCache.getOrPut(onlineMeta.tmdbId to parsed.season) {
                    tmdbClient.fetchSeasonEpisodes(onlineMeta.tmdbId, parsed.season, settings)
                }
                epMap[parsed.episode]?.let { info ->
                    epTitle = if (parsed.episodeEnd != null && parsed.episodeEnd > parsed.episode) {
                        "${parsed.episodeLabel} · ${info.title.orEmpty()}".trimEnd(' ', '·')
                    } else {
                        info.title
                    }
                    epOverview = info.overview
                    epStill = info.stillUrl
                }
            }

            val isStrm = MediaExtensions.isStrm(entry.file.name)
            var directUrl: String? = entry.file.extraUri?.takeIf { isLocalUriSource && !isStrm }
            var headersJson: String? = null
            if (isStrm) {
                val strmPath = entry.file.extraUri?.takeIf { isLocalUriSource || isCloudDrive } ?: entry.file.path
                val strmContent = provider.readText(strmPath).orEmpty()
                StrmParser.parse(strmContent)?.let { parsedStrm ->
                    directUrl = parsedStrm.url
                    if (parsedStrm.headers.isNotEmpty()) {
                        headersJson = json.encodeToString(parsedStrm.headers)
                    }
                }
            }

            val currentFile = db.mediaFileDao().getById(prep.fileId)
            if (currentFile != null) {
                db.mediaFileDao().upsert(
                    currentFile.copy(
                        mediaItemId = finalItemId,
                        episodeTitle = epTitle ?: currentFile.episodeTitle,
                        episodeOverview = epOverview ?: currentFile.episodeOverview,
                        stillUrl = epStill ?: currentFile.stillUrl,
                        directStreamUrl = if (isCloudDrive && !isStrm) null else (directUrl ?: currentFile.directStreamUrl),
                        headersJson = headersJson ?: currentFile.headersJson
                    )
                )
            }

            if (finalItemId != prep.initialItemId) {
                runCatching { db.progressDao().updateMediaItemId(prep.fileId, finalItemId) }
                if (db.mediaFileDao().getByMediaItemId(prep.initialItemId).isEmpty()) {
                    db.mediaItemDao().deleteById(prep.initialItemId)
                    existingItemsById.remove(prep.initialItemId)
                }
            }
        }
        consolidateDuplicateMovieItems()
        return pass1Files.size
    }

    /**
     * Unifies multi-file TV series, specials, and BDRip extras across folders so extras/OP/ED clips
     * NEVER leak out as dozens of fake "Movies":
     * 1. Links titleless episodes (e.g. bare "S02E12.mkv") to the folder's titled series.
     * 2. Attaches any non-series clip sharing the normalized title (or parent show directory) of a known Series
     *    into Season 0 ("特典") of that Series.
     * 3. Groups any >= 2 non-multi-disc videos with the exact same normalized title in one dedicated folder
     *    (or >= 3 across the scan) into a single Series instead of creating duplicate Movie cards.
     */
    private fun refineEntriesWithFolderContext(entries: List<RawParsedEntry>): List<RawParsedEntry> {
        if (entries.isEmpty()) return entries

        // Step A: Collect known series titles (normalized -> canonical display title) and series root directories
        val normToSeriesTitle = LinkedHashMap<String, String>()
        val seriesRootDirs = LinkedHashMap<String, String>() // dirPath -> series cleanTitle

        for (e in entries) {
            if (e.parsed.isSeries && e.parsed.hasExplicitTitle) {
                val norm = PublicMetadataClient.normalizeForCompare(e.parsed.cleanTitle)
                if (norm.isNotEmpty()) {
                    // Prefer CJK title if both CJK and Romaji exist for the same normalized key
                    val existing = normToSeriesTitle[norm]
                    if (existing == null || (e.parsed.cleanTitle.any { c -> c in '\u4e00'..'\u9fff' } && !existing.any { c -> c in '\u4e00'..'\u9fff' })) {
                        normToSeriesTitle[norm] = e.parsed.cleanTitle
                    }
                }
                if (e.dirPath != "/" && !MediaFilenameParser.isGenericFolderName(e.parentFolder)) {
                    seriesRootDirs.putIfAbsent(e.dirPath, e.parsed.cleanTitle)
                }
            }
        }

        // Also check global title counts for non-multi-disc files: >= 3 files with identical cleanTitle is a series ONLY
        // when they do NOT look like multi-quality editions of the same Movie (e.g. 4K HDR + 4K MP4 + 1080P of a movie).
        val nonDiscByNorm = entries
            .filter { !MediaFilenameParser.isMovieMultiPart(it.discovered.file.name) }
            .groupBy { PublicMetadataClient.normalizeForCompare(it.parsed.cleanTitle) }
        val nonDiscTitleCounts = nonDiscByNorm.mapValues { it.value.size }
        for ((norm, groupEntries) in nonDiscByNorm) {
            if (norm.length >= 2 && groupEntries.size >= 3) {
                val looksLikeMultiQualityMovie = groupEntries.all { !it.parsed.isSeries } && (
                    groupEntries.any { MediaFilenameParser.hasMovieEditionMarker(it.discovered.file.name) } ||
                        groupEntries.any { it.parsed.year != null } &&
                        groupEntries.map { it.parsed.techSpecs to it.discovered.file.name.substringAfterLast('.', "").lowercase() }.distinct().size >= 2
                    )
                if (!looksLikeMultiQualityMovie) {
                    normToSeriesTitle.putIfAbsent(norm, groupEntries.first().parsed.cleanTitle)
                }
            }
        }

        // Propagate movie year across multi-quality versions sharing the same normalized title
        val movieNormToYear = LinkedHashMap<String, Int>()
        for (e in entries) {
            if (!e.parsed.isSeries && e.parsed.year != null) {
                val norm = PublicMetadataClient.normalizeForCompare(e.parsed.cleanTitle)
                if (norm.isNotEmpty() && norm !in normToSeriesTitle) {
                    movieNormToYear.putIfAbsent(norm, e.parsed.year)
                }
            }
        }

        val byDir = entries.groupBy { it.dirPath }
        val allTitledSeriesList = normToSeriesTitle.values.distinct()
        val result = ArrayList<RawParsedEntry>(entries.size)

        for ((dirPath, group) in byDir) {
            val titledSeriesInDir = group.filter { it.parsed.isSeries && it.parsed.hasExplicitTitle }
                .groupingBy { it.parsed.cleanTitle }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?: seriesRootDirs.entries.firstOrNull { (sDir, _) -> dirPath.startsWith("$sDir/") }?.value

            val parentFolder = group.first().parentFolder
            val isDedicatedFolder = parentFolder.isNotBlank() && !MediaFilenameParser.isGenericFolderName(parentFolder)
            val folderCleanTitle = if (isDedicatedFolder) {
                MediaFilenameParser.cleanTitlePart(MediaFilenameParser.stripSeasonTokens(parentFolder))
            } else {
                ""
            }

            var autoSpecialCounter = 0
            group.forEachIndexed { idx, item ->
                var updated = item.parsed
                val normTitle = PublicMetadataClient.normalizeForCompare(updated.cleanTitle)
                val knownSeriesTitle = normToSeriesTitle[normTitle]

                if (updated.isSeries && !updated.hasExplicitTitle) {
                    val inheritedTitle = titledSeriesInDir
                        ?: folderCleanTitle.takeIf { it.isNotBlank() }
                        ?: allTitledSeriesList.singleOrNull()
                    if (!inheritedTitle.isNullOrBlank()) {
                        updated = updated.copy(cleanTitle = inheritedTitle, hasExplicitTitle = true)
                    }
                } else if (!updated.isSeries && !MediaFilenameParser.isMovieMultiPart(item.discovered.file.name)) {
                    if (knownSeriesTitle != null) {
                        // Clip has the exact same title as a known Series (e.g. Keiken Zumi BDRip extras/OP/ED)!
                        autoSpecialCounter++
                        val stemShort = item.discovered.file.name.substringBeforeLast('.').takeLast(20).trim()
                        updated = updated.copy(
                            cleanTitle = titledSeriesInDir ?: knownSeriesTitle,
                            isSeries = true,
                            season = if ((nonDiscTitleCounts[normTitle] ?: 0) >= 3 && titledSeriesInDir == null) 1 else 0,
                            episode = if ((nonDiscTitleCounts[normTitle] ?: 0) >= 3 && titledSeriesInDir == null) (idx + 1) else autoSpecialCounter,
                            isSpecialExtra = titledSeriesInDir != null,
                            specialLabel = if (titledSeriesInDir != null) stemShort else null,
                            hasExplicitTitle = true
                        )
                    } else if (titledSeriesInDir != null) {
                        // Extra clip sitting inside an active series directory tree -> Season 0 ("特典")
                        autoSpecialCounter++
                        val stemShort = item.discovered.file.name.substringBeforeLast('.').takeLast(20).trim()
                        updated = updated.copy(
                            cleanTitle = titledSeriesInDir,
                            isSeries = true,
                            season = 0,
                            episode = autoSpecialCounter,
                            isSpecialExtra = true,
                            specialLabel = stemShort,
                            hasExplicitTitle = true
                        )
                    } else if (updated.year == null) {
                        movieNormToYear[normTitle]?.let { inheritedYear ->
                            updated = updated.copy(year = inheritedYear)
                        }
                    }
                }
                result += item.copy(parsed = updated)
            }
        }
        return result
    }

    suspend fun searchMetadataCandidates(query: String): List<TmdbCandidate> = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        val tmdbResults = if (settings.tmdbApiKey.isNotBlank()) {
            tmdbClient.searchMulti(query, settings)
        } else {
            emptyList()
        }
        if (tmdbResults.isNotEmpty()) {
            tmdbResults
        } else {
            publicMetadataClient.searchCandidates(query)
        }
    }

    suspend fun manualRematchItem(
        currentItemId: String,
        tmdbId: Int,
        mediaType: MediaType,
        queryHint: String = ""
    ): Result<MediaItemEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val settings = settingsStore.settings.value
            val current = db.mediaItemDao().getById(currentItemId)
                ?: error("找不到待匹配的影片条目")

            val meta = if (tmdbId > 0 && settings.tmdbApiKey.isNotBlank()) {
                tmdbClient.fetchDetails(tmdbId, mediaType, settings)
            } else {
                publicMetadataClient.fetchCandidateBySyntheticId(
                    syntheticId = tmdbId,
                    queryHint = queryHint.ifBlank { current.title },
                    mediaType = mediaType
                )
            } ?: error("未能获取在线海报元数据，请检查网络连接")

            val updated = current.copy(
                mediaType = mediaType.name,
                tmdbId = meta.tmdbId,
                title = meta.title,
                originalTitle = meta.originalTitle,
                sortTitle = meta.title.lowercase(),
                year = meta.year ?: current.year,
                releaseDate = meta.releaseDate ?: current.releaseDate,
                region = meta.region ?: current.region,
                totalEpisodes = meta.totalEpisodes ?: current.totalEpisodes,
                rating = meta.rating ?: current.rating,
                overview = meta.overview ?: current.overview,
                posterUrl = meta.posterUrl ?: current.posterUrl,
                backdropUrl = meta.backdropUrl ?: current.backdropUrl,
                genres = meta.genres.joinToString(" / ").ifBlank { current.genres },
                castJson = if (meta.cast.isNotEmpty()) json.encodeToString(meta.cast) else current.castJson,
                runtimeMinutes = meta.runtimeMinutes ?: current.runtimeMinutes,
                externalServerItemId = USER_OVERRIDE_TAG,
                isMatched = true,
                updatedAt = System.currentTimeMillis()
            )
            db.mediaItemDao().upsert(updated)
            updated
        }
    }

    suspend fun setItemMediaType(itemId: String, targetType: MediaType): MediaItemEntity? = withContext(Dispatchers.IO) {
        val current = db.mediaItemDao().getById(itemId) ?: return@withContext null
        val updated = current.copy(
            mediaType = targetType.name,
            externalServerItemId = USER_OVERRIDE_TAG,
            updatedAt = System.currentTimeMillis()
        )
        db.mediaItemDao().upsert(updated)
        updated
    }

    suspend fun toggleItemMediaType(itemId: String): MediaItemEntity? = withContext(Dispatchers.IO) {
        val current = db.mediaItemDao().getById(itemId) ?: return@withContext null
        val files = db.mediaFileDao().getByMediaItemId(itemId)
        val curResolved = MediaCategoryClassifier.resolveCategory(current, files)
        val order = listOf(MediaType.MOVIE, MediaType.SERIES, MediaType.ANIME, MediaType.OTHER)
        val nextType = order[(order.indexOf(curResolved) + 1) % order.size]
        setItemMediaType(itemId, nextType)
    }

    suspend fun setItemWatched(itemId: String, watched: Boolean) = withContext(Dispatchers.IO) {
        val files = db.mediaFileDao().getByMediaItemId(itemId)
        val now = System.currentTimeMillis()
        for (file in files) {
            val existing = db.progressDao().getByFileId(file.id)
            if (watched) {
                db.progressDao().upsert(
                    io.github.cinevault.player.data.local.PlaybackProgressEntity(
                        fileId = file.id,
                        mediaItemId = itemId,
                        positionMs = existing?.positionMs ?: 0L,
                        durationMs = existing?.durationMs ?: file.durationMs,
                        isWatched = true,
                        selectedAudioTrack = existing?.selectedAudioTrack,
                        selectedSubtitleTrack = existing?.selectedSubtitleTrack,
                        preferredEngine = existing?.preferredEngine,
                        updatedAt = now
                    )
                )
            } else if (existing != null) {
                db.progressDao().upsert(
                    existing.copy(
                        positionMs = 0L,
                        isWatched = false,
                        updatedAt = now
                    )
                )
            }
        }
    }

    private data class DiscoveredMediaFile(
        val file: VfsFile,
        val nfoPath: String?,
        val matchingSubtitles: List<String>,
        val localPosterUri: String?,
        val localBackdropUri: String?
    )

    private class WalkBudget(val maxDirectories: Int) {
        var visitedDirectories: Int = 0
        var lastStatusEmitMs: Long = 0L
    }

    private suspend fun collectFilesRecursive(
        provider: VfsProvider,
        dirPath: String,
        depth: Int,
        maxDepth: Int,
        isCloudDrive: Boolean = false,
        externalSubRule: ExternalSubRule,
        budget: WalkBudget,
        out: MutableList<DiscoveredMediaFile>
    ) {
        coroutineContext.ensureActive()
        if (depth > maxDepth || budget.visitedDirectories >= budget.maxDirectories) return
        budget.visitedDirectories++

        val now = System.currentTimeMillis()
        if (depth == 0 || now - budget.lastStatusEmitMs >= 120L) {
            budget.lastStatusEmitMs = now
            val displayDir = dirPath.trim('/').takeIf { it.isNotEmpty() } ?: "根目录"
            val suffix = if (out.isNotEmpty()) "（已发现 ${out.size} 个视频）" else ""
            _scanStatus.update {
                it.copy(
                    totalDiscovered = out.size,
                    currentFile = "正在扫描目录：$displayDir$suffix"
                )
            }
        }

        val children = if (depth == 0) {
            provider.listDirectory(dirPath)
        } else {
            try {
                provider.listDirectory(dirPath)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
        }

        // Skip hidden dot-files (`._*` 4KB macOS AppleDouble files!), tiny <128KB stubs, and menu/CM/sample junk
        val nonDotFiles = children.filter { !it.isDirectory && !it.name.startsWith(".") }
        val videos = nonDotFiles.filter { f ->
            MediaExtensions.isPlayableMedia(f.name) &&
                !MediaFilenameParser.shouldSkipMediaFile(f.name, f.size, MediaExtensions.isStrm(f.name))
        }
        val subtitles = nonDotFiles.filter { MediaExtensions.isSubtitle(it.name) }
        val nfos = nonDotFiles.filter { MediaExtensions.isNfo(it.name) }
        val images = if (isCloudDrive) emptyList() else nonDotFiles.filter { MediaExtensions.isImage(it.name) }

        val folderNfo = nfos.firstOrNull {
            it.name.equals("tvshow.nfo", true) || it.name.equals("movie.nfo", true)
        }
        val folderPoster = images.firstOrNull {
            val l = it.name.lowercase()
            l.startsWith("poster.") || l.startsWith("folder.") || l.startsWith("cover.")
        }?.let { it.extraUri ?: it.path }
        val folderBackdrop = images.firstOrNull {
            val l = it.name.lowercase()
            l.startsWith("fanart.") || l.startsWith("backdrop.")
        }?.let { it.extraUri ?: it.path }

        fun formatSubRef(sub: VfsFile): String {
            val extra = sub.extraUri
            return if (isCloudDrive && !extra.isNullOrBlank()) {
                "$extra/${sub.name}"
            } else {
                extra ?: sub.path
            }
        }

        for (video in videos) {
            val stem = video.name.substringBeforeLast('.')
            val exactNfo = nfos.firstOrNull { it.name.substringBeforeLast('.').equals(stem, ignoreCase = true) }

            val videoPoster = images.firstOrNull { img ->
                val imgStem = img.name.substringBeforeLast('.')
                imgStem.equals(stem, ignoreCase = true) ||
                    imgStem.equals("$stem-poster", ignoreCase = true) ||
                    imgStem.equals("$stem-cover", ignoreCase = true) ||
                    imgStem.equals("$stem-thumb", ignoreCase = true)
            }?.let { it.extraUri ?: it.path }

            val videoBackdrop = images.firstOrNull { img ->
                val imgStem = img.name.substringBeforeLast('.')
                imgStem.equals("$stem-fanart", ignoreCase = true) ||
                    imgStem.equals("$stem-backdrop", ignoreCase = true)
            }?.let { it.extraUri ?: it.path }

            val matchedSubs = when (externalSubRule) {
                ExternalSubRule.OFF -> emptyList()
                ExternalSubRule.ALL_IN_DIR -> subtitles.map(::formatSubRef)
                ExternalSubRule.SAME_NAME -> subtitles.filter { sub ->
                    val subStem = sub.name.substringBeforeLast('.')
                    subStem.equals(stem, ignoreCase = true) || subStem.startsWith("$stem.", ignoreCase = true)
                }.map(::formatSubRef)
            }

            out += DiscoveredMediaFile(
                file = video,
                nfoPath = (exactNfo ?: folderNfo)?.let { it.extraUri ?: it.path },
                matchingSubtitles = matchedSubs,
                localPosterUri = videoPoster ?: folderPoster,
                localBackdropUri = videoBackdrop ?: folderBackdrop
            )
        }

        if (videos.isNotEmpty()) {
            _scanStatus.update {
                it.copy(
                    totalDiscovered = out.size,
                    currentFile = "已发现 ${out.size} 个视频 · ${videos.last().name}"
                )
            }
        }

        for (dir in children.filter { it.isDirectory }) {
            if (shouldSkipDirectory(dirPath, dir.name)) {
                continue
            }
            collectFilesRecursive(
                provider = provider,
                dirPath = dir.path,
                depth = depth + 1,
                maxDepth = maxDepth,
                isCloudDrive = isCloudDrive,
                externalSubRule = externalSubRule,
                budget = budget,
                out = out
            )
        }
    }

    private fun sha1Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun pickBestResolution(a: String?, b: String?): String? {
        fun rank(v: String?): Int = when (v?.uppercase()) {
            "8K" -> 5
            "4K", "2160P" -> 4
            "2K", "1440P" -> 3
            "1080P" -> 2
            "720P" -> 1
            else -> 0
        }
        return if (rank(a) >= rank(b)) a ?: b else b ?: a
    }

    private fun pickBestHdr(a: String?, b: String?): String? {
        fun rank(v: String?): Int = when (v?.uppercase()) {
            "DV" -> 4
            "HDR10+" -> 3
            "HDR10" -> 2
            "HDR" -> 1
            else -> 0
        }
        return if (rank(a) >= rank(b)) a ?: b else b ?: a
    }

    private fun pickBestAudio(a: String?, b: String?): String? {
        fun rank(v: String?): Int = when (v?.uppercase()) {
            "ATMOS" -> 7
            "TRUEHD" -> 6
            "DTS-HD" -> 5
            "FLAC" -> 4
            "DTS" -> 3
            "EAC3" -> 2
            "AC3", "AAC" -> 1
            else -> 0
        }
        return if (rank(a) >= rank(b)) a ?: b else b ?: a
    }

    companion object {
        private const val MAX_DIRECTORY_DEPTH = 6
        private const val MAX_VISITED_DIRECTORIES = 2500
        private const val MAX_CLOUD_DIRECTORY_DEPTH = 5
        private const val MAX_CLOUD_VISITED_DIRECTORIES = 400
        private const val USER_OVERRIDE_TAG = "user_override"

        private val SKIPPED_DIR_NAMES = setOf(
            "@eadir",
            "#recycle",
            "lost.dir",
            "system volume information",
            "recycler",
            "recycled",
            "msocache",
            "thumbnails",
            "node_modules",
            "__pycache__",
            "menus",
            "menu",
            "sample",
            "samples",
            "scans",
            "bk",
            "cds",
            "ost",
            "fonts",
            "sub",
            "subs",
            "subtitles",
            "backup",
            "clipinf",
            "playlist",
            "auxdata",
            "jar",
            "meta"
        )

        private val FAT_RECOVERY_DIR_REGEX = Regex("^found\\.\\d{3,}$", RegexOption.IGNORE_CASE)
        private val USB_VOLUME_ID_REGEX = Regex("^[0-9a-f]{4}-[0-9a-f]{4}$", RegexOption.IGNORE_CASE)

        internal fun shouldSkipDirectory(parentPath: String, dirName: String): Boolean {
            val trimmed = dirName.trim()
            if (trimmed.isEmpty()) return true
            if (trimmed.startsWith(".") || trimmed.startsWith("$")) return true
            val lower = trimmed.lowercase()
            if (lower in SKIPPED_DIR_NAMES) return true
            if (FAT_RECOVERY_DIR_REGEX.matches(lower)) return true

            val normParent = parentPath.trim('/').lowercase()
            if (normParent == "android" && (lower == "data" || lower == "obb")) {
                return true
            }
            return false
        }

        internal fun formatSafTreeDisplayName(treeDocId: String?, providerDisplayName: String?): String {
            val cleanDocId = treeDocId?.trim().orEmpty()
            val cleanProviderName = providerDisplayName?.trim().orEmpty()

            if (cleanDocId.isNotEmpty() && ':' in cleanDocId) {
                val volume = cleanDocId.substringBefore(':').trim()
                val relPath = cleanDocId.substringAfter(':').trim('/')
                val leaf = relPath.substringAfterLast('/').trim()
                return when {
                    volume.equals("primary", ignoreCase = true) && leaf.isEmpty() -> "内部存储"
                    volume.equals("primary", ignoreCase = true) -> leaf
                    USB_VOLUME_ID_REGEX.matches(volume) && leaf.isEmpty() -> "外接U盘 ($volume)"
                    USB_VOLUME_ID_REGEX.matches(volume) -> "$leaf ($volume)"
                    leaf.isNotEmpty() -> leaf
                    cleanProviderName.isNotEmpty() -> cleanProviderName
                    else -> volume
                }
            }

            if (cleanProviderName.isNotEmpty()) {
                return if (USB_VOLUME_ID_REGEX.matches(cleanProviderName)) {
                    "外接U盘 ($cleanProviderName)"
                } else {
                    cleanProviderName
                }
            }
            return "本地目录"
        }
    }
}
