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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ScanStatus(
    val isScanning: Boolean = false,
    val sourceName: String = "",
    val scannedFiles: Int = 0,
    val totalDiscovered: Int = 0,
    val currentFile: String = "",
    val lastError: String? = null,
    val lastSummary: String? = null
)

private data class SourceScanOutcome(
    val totalFiles: Int = 0,
    val addedFiles: Int = 0,
    val removedFiles: Int = 0,
    val newlyMatchedPosters: Int = 0,
    val reusedVaultPosters: Int = 0
)

class MediaScannerAndScraper(
    private val db: CineVaultDatabase,
    private val vfsRegistry: VfsRegistry,
    private val tmdbClient: TmdbApiClient,
    private val publicMetadataClient: PublicMetadataClient,
    private val embyClient: EmbyJellyfinClient,
    private val settingsStore: SettingsStore,
    private val posterVault: PosterVaultManager
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = Mutex()
    private val perSourceMutexes = ConcurrentHashMap<String, Mutex>()
    private val attemptedSeasonEnrichKeys = java.util.Collections.newSetFromMap(
        ConcurrentHashMap<String, Boolean>()
    )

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
     * One-tap home `// Lumo` logo action:
     * 1. Scans enabled sources to diff newly added & removed videos (never re-matching existing posters).
     * 2. Matches posters ONLY for newly added items (reusing permanent title-keyed poster vault first).
     * 3. Removes disappeared videos from the library while keeping all saved posters intact in PosterVault.
     * 4. Silently archives any legacy remote poster URLs on existing items into PosterVault without re-matching.
     */
    fun launchOneTapSyncAndScrape(): Job {
        activeScanJob?.cancel()
        val job = scanScope.launch {
            purgeGhostFilesAndSources()
            val summary = scanAllEnabledSourcesInternal()
            consolidateDuplicateMovieItems()
            runCatching { posterVault.archiveExistingLibraryItems(db) }
            val msg = buildIncrementalSummaryMessage(summary)
            _scanStatus.value = ScanStatus(
                isScanning = false,
                sourceName = "增量同步",
                scannedFiles = summary.totalFiles,
                totalDiscovered = summary.totalFiles,
                lastSummary = msg
            )
        }
        activeScanJob = job
        return job
    }

    private fun buildIncrementalSummaryMessage(outcome: SourceScanOutcome): String {
        val parts = mutableListOf<String>()
        if (outcome.addedFiles > 0) parts += "新增 ${outcome.addedFiles} 个视频"
        if (outcome.removedFiles > 0) parts += "移除 ${outcome.removedFiles} 个（海报已永久保留）"
        if (outcome.reusedVaultPosters > 0) parts += "复用本地海报 ${outcome.reusedVaultPosters} 部"
        if (outcome.newlyMatchedPosters > 0) parts += "新匹配海报 ${outcome.newlyMatchedPosters} 部"
        return if (parts.isEmpty()) {
            "同步完成：片库无新增变化，未重复匹配海报"
        } else {
            "同步完成：${parts.joinToString("，")}"
        }
    }

    private suspend fun purgeGhostFilesAndSources() {
        deduplicateSources()
        val allFiles = db.mediaFileDao().getAllFilesSnapshot()
        val survivingItemIds = HashSet<String>(allFiles.size)
        for (f in allFiles) {
            val isStrm = f.fileKind == "STRM" || MediaExtensions.isStrm(f.fileName)
            if (MediaFilenameParser.shouldSkipMediaFile(f.fileName, f.fileSize, isStrm)) {
                db.mediaFileDao().deleteById(f.id)
            } else {
                f.mediaItemId?.let { survivingItemIds += it }
            }
        }
        val orphanItems = db.mediaItemDao().getAll().filter { it.id !in survivingItemIds }
        if (orphanItems.isNotEmpty()) {
            val archiveSem = Semaphore(6)
            coroutineScope {
                orphanItems.filter { !it.posterUrl.isNullOrBlank() && !posterVault.isVaultUri(it.posterUrl) }
                    .map { item ->
                        async {
                            archiveSem.withPermit {
                                runCatching { posterVault.archiveItem(item, forceReplace = false) }
                            }
                        }
                    }.awaitAll()
            }
            for (item in orphanItems) {
                db.mediaItemDao().deleteById(item.id)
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
            val hasTmdb = settings.hasTmdbAccess
            val targets = db.mediaItemDao().getAll().filter { item ->
                forceAll ||
                    item.posterUrl.isNullOrBlank() ||
                    item.posterUrl.contains("lain.bgm.tv/r/800") ||
                    (hasTmdb && settings.autoFetchTmdbEpisodeStills && (item.tmdbId == null || item.tmdbId <= 0)) ||
                    (item.releaseDate.isNullOrBlank() && item.region.isNullOrBlank() && (item.castJson.isBlank() || item.castJson == "[]"))
            }
            if (targets.isEmpty()) {
                _scanStatus.value = ScanStatus(isScanning = false, sourceName = "海报补全", currentFile = "")
                return
            }
            val filesByItemId = db.mediaFileDao().getAllFilesSnapshot().groupBy { it.mediaItemId ?: "" }
            _scanStatus.value = ScanStatus(
                isScanning = true,
                sourceName = "海报搜索",
                scannedFiles = 0,
                totalDiscovered = targets.size,
                currentFile = "正在并发匹配 ${targets.size} 部影视海报…"
            )
            val completedCount = AtomicInteger(0)
            val lastEmitMs = AtomicLong(0L)
            val sem = Semaphore(POSTER_SCRAPE_CONCURRENCY)
            val pendingDbMutex = Mutex()
            val pendingDbBatch = ArrayList<MediaItemEntity>(16)

            coroutineScope {
                targets.map { item ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            coroutineContext.ensureActive()
                            val itemFiles = filesByItemId[item.id].orEmpty()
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
                                val updatedItem = item.copy(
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
                                val archived = runCatching {
                                    posterVault.archiveItem(
                                        item = updatedItem,
                                        posterSourceOverride = meta.posterUrl,
                                        backdropSourceOverride = meta.backdropUrl,
                                        forceReplace = forceAll
                                    )
                                }.getOrNull()
                                val finalItem = updatedItem.copy(
                                    posterUrl = archived?.localPosterUri ?: updatedItem.posterUrl,
                                    backdropUrl = archived?.localBackdropUri ?: updatedItem.backdropUrl
                                )
                                val flushBatch: List<MediaItemEntity>? = pendingDbMutex.withLock {
                                    pendingDbBatch += finalItem
                                    if (pendingDbBatch.size >= 8) {
                                        pendingDbBatch.toList().also { pendingDbBatch.clear() }
                                    } else {
                                        null
                                    }
                                }
                                if (flushBatch != null) {
                                    db.mediaItemDao().upsertAll(flushBatch)
                                }
                                if (hasTmdb && settings.autoFetchTmdbEpisodeStills && isSeries && meta.tmdbId > 0) {
                                    val seasons = itemFiles.mapNotNull { it.seasonNumber?.takeIf { s -> s > 0 } }.distinct()
                                    for (seasonNum in seasons) {
                                        enrichSeasonEpisodesIfNeeded(item.id, seasonNum)
                                    }
                                }
                            }
                            val done = completedCount.incrementAndGet()
                            val now = System.currentTimeMillis()
                            if (done == targets.size || now - lastEmitMs.get() >= 90L) {
                                lastEmitMs.set(now)
                                _scanStatus.update {
                                    it.copy(
                                        scannedFiles = done,
                                        totalDiscovered = targets.size,
                                        currentFile = "并发匹配海报 ($done/${targets.size})：${item.title}"
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            val remainingBatch = pendingDbMutex.withLock {
                pendingDbBatch.toList().also { pendingDbBatch.clear() }
            }
            if (remainingBatch.isNotEmpty()) {
                db.mediaItemDao().upsertAll(remainingBatch)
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

    fun dismissSummary() {
        _scanStatus.update { it.copy(lastSummary = null) }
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
                            when (type) {
                                SourceType.ALIYUN -> "root"
                                SourceType.BAIDU -> "/"
                                else -> "0"
                            }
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

    suspend fun scanSource(source: MediaSourceEntity): Result<Int> =
        scanSourceWithOutcome(source).map { it.totalFiles }

    private suspend fun scanSourceWithOutcome(
        source: MediaSourceEntity,
        emitCompletionSummary: Boolean = true
    ): Result<SourceScanOutcome> = withContext(Dispatchers.IO) {
        val lock = perSourceMutexes.computeIfAbsent(source.id) { Mutex() }
        lock.withLock {
            // Verify source wasn't removed by deduplication
            val liveSource = db.sourceDao().getById(source.id) ?: return@withLock Result.success(SourceScanOutcome())
            val type = SourceType.fromString(liveSource.type)
            _scanStatus.value = ScanStatus(
                isScanning = true,
                sourceName = liveSource.name,
                currentFile = "正在连接媒体源…"
            )
            try {
                val outcome = when (type) {
                    SourceType.EMBY, SourceType.JELLYFIN -> scanEmbyJellyfin(liveSource)
                    SourceType.DEMO -> {
                        val seeded = DemoCatalogSeeder.seedIntoDatabase(db, liveSource)
                        SourceScanOutcome(totalFiles = seeded, addedFiles = seeded)
                    }
                    else -> scanVfsSource(liveSource)
                }
                db.sourceDao().updateScanMeta(liveSource.id, System.currentTimeMillis(), outcome.totalFiles)
                if (emitCompletionSummary) {
                    _scanStatus.value = ScanStatus(
                        isScanning = false,
                        sourceName = liveSource.name,
                        scannedFiles = outcome.totalFiles,
                        totalDiscovered = outcome.totalFiles,
                        lastSummary = buildIncrementalSummaryMessage(outcome)
                    )
                }
                Result.success(outcome)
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
        scanAllEnabledSourcesInternal()
    }

    private suspend fun scanAllEnabledSourcesInternal(): SourceScanOutcome {
        val sources = db.sourceDao().getAll().filter { it.enabled }
        if (sources.isEmpty()) return SourceScanOutcome()
        if (sources.size == 1) {
            return scanSourceWithOutcome(sources.first(), emitCompletionSummary = false)
                .getOrDefault(SourceScanOutcome())
        }
        // Scan up to 3 independent sources concurrently (e.g. Local SAF + Quark Cloud simultaneously)
        val sourceSem = Semaphore(3)
        val outcomes = coroutineScope {
            sources.map { source ->
                async(Dispatchers.IO) {
                    sourceSem.withPermit {
                        coroutineContext.ensureActive()
                        scanSourceWithOutcome(source, emitCompletionSummary = false)
                            .getOrDefault(SourceScanOutcome())
                    }
                }
            }.awaitAll()
        }
        return SourceScanOutcome(
            totalFiles = outcomes.sumOf { it.totalFiles },
            addedFiles = outcomes.sumOf { it.addedFiles },
            removedFiles = outcomes.sumOf { it.removedFiles },
            newlyMatchedPosters = outcomes.sumOf { it.newlyMatchedPosters },
            reusedVaultPosters = outcomes.sumOf { it.reusedVaultPosters }
        )
    }

    private suspend fun scanEmbyJellyfin(source: MediaSourceEntity): SourceScanOutcome {
        val cfg = vfsRegistry.parseConfig(source)
        val oldFiles = db.mediaFileDao().getBySourceId(source.id)
        val oldFileIds = oldFiles.mapTo(HashSet()) { it.id }
        val syncResult = embyClient.syncLibrary(source.id, cfg).getOrThrow()
        if (syncResult.updatedConfig != cfg) {
            db.sourceDao().upsert(source.copy(configJson = json.encodeToString(syncResult.updatedConfig)))
        }
        val newFileIds = syncResult.files.mapTo(HashSet()) { it.id }
        val addedCount = newFileIds.count { it !in oldFileIds }
        val removedCount = oldFileIds.count { it !in newFileIds }

        val archiveSem = Semaphore(8)
        val archivedItems = coroutineScope {
            syncResult.items.map { item ->
                async(Dispatchers.IO) {
                    archiveSem.withPermit {
                        val archived = runCatching { posterVault.archiveItem(item, forceReplace = false) }.getOrNull()
                        item.copy(
                            posterUrl = archived?.localPosterUri ?: item.posterUrl,
                            backdropUrl = archived?.localBackdropUri ?: item.backdropUrl
                        )
                    }
                }
            }.awaitAll()
        }
        db.mediaItemDao().deleteBySourceId(source.id)
        db.mediaFileDao().deleteBySourceId(source.id)
        db.mediaItemDao().upsertAll(archivedItems)
        db.mediaFileDao().upsertAll(syncResult.files)
        return SourceScanOutcome(
            totalFiles = syncResult.files.size,
            addedFiles = addedCount,
            removedFiles = removedCount
        )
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
        val initialType: MediaType,
        val isNewFile: Boolean
    )

    private suspend fun scanVfsSource(source: MediaSourceEntity): SourceScanOutcome {
        val provider = vfsRegistry.createProvider(source) ?: return SourceScanOutcome()
        val sourceType = SourceType.fromString(source.type)
        val isLocalUriSource = sourceType == SourceType.LOCAL_SAF ||
            sourceType == SourceType.LOCAL_MEDIASTORE ||
            sourceType == SourceType.LOCAL_FILES
        val isCloudDrive = sourceType.isCloudDrive
        val settings = settingsStore.settings.value
        val externalSubRule = ExternalSubRule.fromString(settings.autoLoadExternalSubRule)

        val discovered = collectFilesParallel(
            provider = provider,
            rootPath = "/",
            maxDepth = if (isCloudDrive) MAX_CLOUD_DIRECTORY_DEPTH else MAX_DIRECTORY_DEPTH,
            maxDirectories = if (isCloudDrive) MAX_CLOUD_VISITED_DIRECTORIES else MAX_VISITED_DIRECTORIES,
            concurrency = if (isCloudDrive) CLOUD_DIR_WALK_CONCURRENCY else LOCAL_DIR_WALK_CONCURRENCY,
            isCloudDrive = isCloudDrive,
            externalSubRule = externalSubRule
        )

        coroutineContext.ensureActive()
        _scanStatus.update {
            it.copy(
                totalDiscovered = discovered.size,
                currentFile = if (discovered.isEmpty()) "未在此目录发现可播放视频" else "正在比对视频源变更（共 ${discovered.size} 个）…"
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
        val reusedVaultItemIds = HashSet<String>()
        var addedFilesCount = 0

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
            val isNewFile = existingFile == null
            if (isNewFile) addedFilesCount++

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

            // Strictly preserve existing item association for unchanged files so we NEVER re-match existing posters!
            val prevItem = existingFile?.mediaItemId?.let { existingItemsById[it] }
            val itemId = prevItem?.id ?: defaultLocalItemId

            if (existingFile?.mediaItemId != null && existingFile.mediaItemId != itemId) {
                runCatching { db.progressDao().updateMediaItemId(fileId, itemId) }
            }

            val existingItem = pass1Items[itemId] ?: existingItemsById[itemId]

            // For newly added items that don't yet have a poster, check the permanent title-keyed PosterVault first!
            val vaultHit = if (isNewFile && existingItem?.posterUrl.isNullOrBlank()) {
                posterVault.findByTitle(parsed.cleanTitle)
            } else {
                null
            }
            if (vaultHit != null) {
                reusedVaultItemIds += itemId
            }

            val effectiveType = when {
                existingItem?.externalServerItemId == USER_OVERRIDE_TAG -> MediaType.fromString(existingItem.mediaType)
                existingItem != null -> MediaType.fromString(existingItem.mediaType)
                vaultHit != null -> MediaType.fromString(vaultHit.metadata.mediaType)
                else -> targetType
            }
            val title = existingItem?.takeIf { it.isMatched || !it.posterUrl.isNullOrBlank() }?.title
                ?: vaultHit?.metadata?.title
                ?: existingItem?.title
                ?: parsed.cleanTitle

            var fastItem = MediaItemEntity(
                id = itemId,
                mediaType = effectiveType.name,
                tmdbId = existingItem?.tmdbId ?: vaultHit?.metadata?.tmdbId ?: parsed.explicitTmdbId,
                title = title,
                originalTitle = existingItem?.originalTitle ?: vaultHit?.metadata?.originalTitle,
                sortTitle = title.lowercase(),
                year = existingItem?.year ?: vaultHit?.metadata?.year ?: parsed.year,
                releaseDate = existingItem?.releaseDate ?: vaultHit?.metadata?.releaseDate,
                region = existingItem?.region ?: vaultHit?.metadata?.region,
                totalEpisodes = existingItem?.totalEpisodes ?: vaultHit?.metadata?.totalEpisodes,
                rating = existingItem?.rating ?: vaultHit?.metadata?.rating,
                overview = existingItem?.overview ?: vaultHit?.metadata?.overview,
                posterUrl = existingItem?.posterUrl ?: entry.localPosterUri ?: vaultHit?.posterUri,
                backdropUrl = existingItem?.backdropUrl ?: entry.localBackdropUri ?: vaultHit?.backdropUri,
                genres = existingItem?.genres.orEmpty().ifBlank { vaultHit?.metadata?.genres.orEmpty() },
                castJson = existingItem?.castJson?.takeIf { it.isNotBlank() && it != "[]" }
                    ?: vaultHit?.metadata?.castJson
                    ?: "[]",
                runtimeMinutes = existingItem?.runtimeMinutes ?: vaultHit?.metadata?.runtimeMinutes,
                resolutionBadge = pickBestResolution(parsed.techSpecs.resolution, existingItem?.resolutionBadge),
                hdrBadge = pickBestHdr(parsed.techSpecs.hdr, existingItem?.hdrBadge),
                audioBadge = pickBestAudio(parsed.techSpecs.audio, existingItem?.audioBadge),
                codecBadge = parsed.techSpecs.codec ?: existingItem?.codecBadge,
                sourceId = existingItem?.sourceId ?: source.id,
                externalServerItemId = existingItem?.externalServerItemId,
                isMatched = existingItem?.isMatched ?: (vaultHit != null),
                isFavorite = existingItem?.isFavorite ?: false,
                skipIntroSec = existingItem?.skipIntroSec ?: settings.defaultSkipIntroSec,
                skipOutroSec = existingItem?.skipOutroSec ?: 0,
                addedAt = existingItem?.addedAt ?: now,
                updatedAt = if (isNewFile) now else (existingItem?.updatedAt ?: now)
            )

            // If a brand-new local folder poster/backdrop was discovered alongside this file, permanently archive it by title
            if (isNewFile && (entry.localPosterUri != null || entry.localBackdropUri != null)) {
                val archived = runCatching {
                    posterVault.archiveItem(
                        item = fastItem,
                        posterSourceOverride = entry.localPosterUri,
                        backdropSourceOverride = entry.localBackdropUri,
                        forceReplace = false
                    )
                }.getOrNull()
                if (archived != null) {
                    fastItem = fastItem.copy(
                        posterUrl = archived.localPosterUri ?: fastItem.posterUrl,
                        backdropUrl = archived.localBackdropUri ?: fastItem.backdropUrl
                    )
                }
            }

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
                stillUrl = sanitizeStillUrl(existingFile?.stillUrl) ?: entry.file.thumbnailUrl,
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
                initialType = effectiveType,
                isNewFile = isNewFile
            )
        }

        if (pass1Items.isNotEmpty()) {
            db.mediaItemDao().upsertAll(pass1Items.values.toList())
        }
        if (pass1Files.isNotEmpty()) {
            db.mediaFileDao().upsertAll(pass1Files)
        }

        // Remove disappeared files from media_files, while preserving all saved posters in PosterVault!
        var removedFilesCount = 0
        for (oldFile in existingSourceFiles) {
            if (oldFile.id !in activeFileIds) {
                db.mediaFileDao().deleteById(oldFile.id)
                removedFilesCount++
            }
        }
        // Single-snapshot O(1) orphan check instead of N+1 SQLite queries!
        val survivingItemIds = db.mediaFileDao().getAllFilesSnapshot()
            .mapNotNullTo(HashSet()) { it.mediaItemId }
        val orphanedItems = db.mediaItemDao().getAll().filter { it.id !in survivingItemIds }
        if (orphanedItems.isNotEmpty()) {
            val archiveSem = Semaphore(6)
            coroutineScope {
                orphanedItems.filter { !it.posterUrl.isNullOrBlank() && !posterVault.isVaultUri(it.posterUrl) }
                    .map { oldItem ->
                        async(Dispatchers.IO) {
                            archiveSem.withPermit {
                                runCatching { posterVault.archiveItem(oldItem, forceReplace = false) }
                            }
                        }
                    }.awaitAll()
            }
            for (oldItem in orphanedItems) {
                db.mediaItemDao().deleteById(oldItem.id)
                existingItemsById.remove(oldItem.id)
            }
        }

        // =========================================================================
        // PASS 2: High-Speed Parallel Incremental Enrichment — ONLY for newly added videos without posters
        // (Deduplicated lookups + 10x parallel metadata & poster archival + batched DB writes!)
        // =========================================================================
        val hasTmdbKey = settings.hasTmdbAccess
        val canFetchOnline = hasTmdbKey || settings.autoFetchOnlinePosters
        val shouldReadLocalNfo = settings.preferLocalNfo && (!isCloudDrive || !canFetchOnline)

        val enrichCandidates = preparedEntries.filter { prep ->
            if (!prep.isNewFile) return@filter false
            val currentItem = existingItemsById[prep.initialItemId]
            val hasPosterAlready = !currentItem?.posterUrl.isNullOrBlank()
            val hasNfo = shouldReadLocalNfo && prep.discovered.nfoPath != null && !hasPosterAlready
            val isStrm = MediaExtensions.isStrm(prep.discovered.file.name)
            val needsPoster = canFetchOnline && !hasPosterAlready
            hasNfo || isStrm || needsPoster
        }

        if (enrichCandidates.isEmpty()) {
            consolidateDuplicateMovieItems()
            return SourceScanOutcome(
                totalFiles = pass1Files.size,
                addedFiles = addedFilesCount,
                removedFiles = removedFilesCount,
                newlyMatchedPosters = 0,
                reusedVaultPosters = reusedVaultItemIds.size
            )
        }

        // Deduplicate Pass 2 work by initialItemId so a 24-episode series does ONE lookup + ONE poster archive!
        val candidatesByItemId = enrichCandidates.groupBy { it.initialItemId }
        val totalGroups = candidatesByItemId.size
        val existingFilesMapSnapshot = db.mediaFileDao().getBySourceId(source.id).associateBy { it.id }
        val metadataLookupCache = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<TmdbMetadata?>>()
        val seasonEpisodeCache = ConcurrentHashMap<Pair<Int, Int>, kotlinx.coroutines.Deferred<Map<Int, TmdbEpisodeInfo>>>()
        val newlyMatchedItemIds = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
        val processedGroups = AtomicInteger(0)
        val lastProgressEmitMs = AtomicLong(0L)
        val scrapeSem = Semaphore(POSTER_SCRAPE_CONCURRENCY)
        val dbWriteMutex = Mutex()
        val pendingItemsBatch = LinkedHashMap<String, MediaItemEntity>()
        val pendingFilesBatch = ArrayList<MediaFileEntity>()
        val supersededInitialItemIds = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

        _scanStatus.update {
            it.copy(
                scannedFiles = 0,
                totalDiscovered = totalGroups,
                currentFile = "正在并发匹配 $totalGroups 部新增影片海报…"
            )
        }

        coroutineScope {
            candidatesByItemId.entries.map { (initialItemId, groupPreps) ->
                async(Dispatchers.IO) {
                    scrapeSem.withPermit {
                        coroutineContext.ensureActive()
                        val rep = groupPreps.first()
                        val entry = rep.discovered
                        val parsed = rep.parsed

                        var localNfo: ParsedNfo? = null
                        if (shouldReadLocalNfo && entry.nfoPath != null) {
                            provider.readText(entry.nfoPath)?.let { xml ->
                                localNfo = NfoParser.parse(xml)
                            }
                        }

                        val effectiveTmdbId = parsed.explicitTmdbId ?: localNfo?.tmdbId
                        val currentItemBefore = existingItemsById[initialItemId]
                        val isSeriesStructure = when {
                            currentItemBefore?.externalServerItemId == USER_OVERRIDE_TAG &&
                                currentItemBefore.mediaType == MediaType.SERIES.name -> true
                            currentItemBefore?.externalServerItemId == USER_OVERRIDE_TAG &&
                                currentItemBefore.mediaType == MediaType.MOVIE.name -> false
                            localNfo?.rootType == "tvshow" || localNfo?.rootType == "episodedetails" -> true
                            parsed.isSeries || rep.initialType == MediaType.SERIES -> true
                            else -> false
                        }
                        val lookupType = if (isSeriesStructure) MediaType.SERIES else MediaType.MOVIE
                        val searchTitle = localNfo?.title ?: parsed.cleanTitle
                        val searchYear = localNfo?.year ?: parsed.year
                        val cacheKey = "${lookupType.name}:${effectiveTmdbId ?: "${searchTitle.lowercase()}|$searchYear"}"

                        val onlineMeta = if (canFetchOnline) {
                            metadataLookupCache.computeIfAbsent(cacheKey) {
                                async(Dispatchers.IO) {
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
                            }.await()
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
                                parentFolder = rep.parentFolder,
                                grandParentFolder = rep.grandParentFolder,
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
                            else -> initialItemId
                        }

                        val existingItem = existingItemsById[finalItemId] ?: existingItemsById[initialItemId]
                        val title = localNfo?.title ?: onlineMeta?.title ?: existingItem?.title ?: parsed.cleanTitle
                        val rawPosterUrl = entry.localPosterUri ?: localNfo?.posterUrl ?: onlineMeta?.posterUrl ?: existingItem?.posterUrl
                        val rawBackdropUrl = entry.localBackdropUri ?: localNfo?.backdropUrl ?: onlineMeta?.backdropUrl ?: existingItem?.backdropUrl

                        var bestRes = existingItem?.resolutionBadge
                        var bestHdr = existingItem?.hdrBadge
                        var bestAudio = existingItem?.audioBadge
                        var bestCodec = existingItem?.codecBadge
                        for (p in groupPreps) {
                            bestRes = pickBestResolution(p.parsed.techSpecs.resolution, bestRes)
                            bestHdr = pickBestHdr(p.parsed.techSpecs.hdr, bestHdr)
                            bestAudio = pickBestAudio(p.parsed.techSpecs.audio, bestAudio)
                            bestCodec = p.parsed.techSpecs.codec ?: bestCodec
                        }

                        val candidateItem = MediaItemEntity(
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
                            posterUrl = rawPosterUrl,
                            backdropUrl = rawBackdropUrl,
                            genres = (localNfo?.genres?.takeIf { it.isNotEmpty() } ?: onlineMeta?.genres.orEmpty())
                                .joinToString(" / ").ifBlank { existingItem?.genres.orEmpty() },
                            castJson = (localNfo?.cast?.takeIf { it.isNotEmpty() } ?: onlineMeta?.cast.orEmpty())
                                .takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }
                                ?: existingItem?.castJson ?: "[]",
                            runtimeMinutes = localNfo?.runtimeMinutes ?: onlineMeta?.runtimeMinutes ?: existingItem?.runtimeMinutes,
                            resolutionBadge = bestRes,
                            hdrBadge = bestHdr,
                            audioBadge = bestAudio,
                            codecBadge = bestCodec,
                            sourceId = existingItem?.sourceId ?: source.id,
                            externalServerItemId = existingItem?.externalServerItemId,
                            isMatched = onlineMeta != null || localNfo != null || (existingItem?.isMatched == true),
                            isFavorite = existingItem?.isFavorite ?: false,
                            skipIntroSec = existingItem?.skipIntroSec ?: settings.defaultSkipIntroSec,
                            skipOutroSec = existingItem?.skipOutroSec ?: 0,
                            addedAt = existingItem?.addedAt ?: now,
                            updatedAt = System.currentTimeMillis()
                        )

                        // Permanently save matched poster & backdrop under the movie/series title folder!
                        val archived = if (!rawPosterUrl.isNullOrBlank() || !rawBackdropUrl.isNullOrBlank()) {
                            runCatching {
                                posterVault.archiveItem(
                                    item = candidateItem,
                                    posterSourceOverride = rawPosterUrl,
                                    backdropSourceOverride = rawBackdropUrl,
                                    forceReplace = false
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                        val resolvedItem = candidateItem.copy(
                            posterUrl = archived?.localPosterUri ?: candidateItem.posterUrl,
                            backdropUrl = archived?.localBackdropUri ?: candidateItem.backdropUrl
                        )
                        if (!resolvedItem.posterUrl.isNullOrBlank()) {
                            newlyMatchedItemIds += finalItemId
                        }

                        // Pre-fetch TMDB season episodes for any seasons in this series group
                        val updatedFilesForGroup = ArrayList<MediaFileEntity>(groupPreps.size)
                        for (prep in groupPreps) {
                            var epTitle: String? = null
                            var epOverview: String? = null
                            var epStill: String? = null
                            val pParsed = prep.parsed
                            if (hasTmdbKey && settings.autoFetchTmdbEpisodeStills && isSeriesStructure &&
                                onlineMeta != null && onlineMeta.tmdbId > 0 &&
                                pParsed.season != null && pParsed.season > 0 && pParsed.episode != null
                            ) {
                                val epMap = seasonEpisodeCache.computeIfAbsent(onlineMeta.tmdbId to pParsed.season) {
                                    async(Dispatchers.IO) {
                                        tmdbClient.fetchSeasonEpisodes(onlineMeta.tmdbId, pParsed.season, settings)
                                    }
                                }.await()
                                epMap[pParsed.episode]?.let { info ->
                                    epTitle = if (pParsed.episodeEnd != null && pParsed.episodeEnd > pParsed.episode) {
                                        "${pParsed.episodeLabel} · ${info.title.orEmpty()}".trimEnd(' ', '·')
                                    } else {
                                        info.title
                                    }
                                    epOverview = info.overview
                                    epStill = info.stillUrl
                                }
                            }

                            val pEntry = prep.discovered
                            val isStrm = MediaExtensions.isStrm(pEntry.file.name)
                            var directUrl: String? = pEntry.file.extraUri?.takeIf { isLocalUriSource && !isStrm }
                            var headersJson: String? = null
                            if (isStrm) {
                                val strmPath = pEntry.file.extraUri?.takeIf { isLocalUriSource || isCloudDrive } ?: pEntry.file.path
                                val strmContent = provider.readText(strmPath).orEmpty()
                                StrmParser.parse(strmContent)?.let { parsedStrm ->
                                    directUrl = parsedStrm.url
                                    if (parsedStrm.headers.isNotEmpty()) {
                                        headersJson = json.encodeToString(parsedStrm.headers)
                                    }
                                }
                            }

                            val currentFile = existingFilesMapSnapshot[prep.fileId]
                            if (currentFile != null) {
                                updatedFilesForGroup += currentFile.copy(
                                    mediaItemId = finalItemId,
                                    episodeTitle = epTitle ?: currentFile.episodeTitle,
                                    episodeOverview = epOverview ?: currentFile.episodeOverview,
                                    stillUrl = epStill ?: currentFile.stillUrl,
                                    directStreamUrl = if (isCloudDrive && !isStrm) null else (directUrl ?: currentFile.directStreamUrl),
                                    headersJson = headersJson ?: currentFile.headersJson
                                )
                            }
                            if (finalItemId != initialItemId) {
                                runCatching { db.progressDao().updateMediaItemId(prep.fileId, finalItemId) }
                            }
                        }

                        if (finalItemId != initialItemId) {
                            supersededInitialItemIds += initialItemId
                        }

                        // Flush in waves of 8 so newly matched posters pop onto Home progressively while keeping SQLite fast!
                        val flushPair = dbWriteMutex.withLock {
                            pendingItemsBatch[resolvedItem.id] = resolvedItem
                            pendingFilesBatch.addAll(updatedFilesForGroup)
                            if (pendingItemsBatch.size >= 8) {
                                val itemsToFlush = pendingItemsBatch.values.toList()
                                val filesToFlush = pendingFilesBatch.toList()
                                pendingItemsBatch.clear()
                                pendingFilesBatch.clear()
                                itemsToFlush to filesToFlush
                            } else {
                                null
                            }
                        }
                        if (flushPair != null) {
                            if (flushPair.first.isNotEmpty()) db.mediaItemDao().upsertAll(flushPair.first)
                            if (flushPair.second.isNotEmpty()) db.mediaFileDao().upsertAll(flushPair.second)
                        }

                        val done = processedGroups.incrementAndGet()
                        val ts = System.currentTimeMillis()
                        if (done == totalGroups || ts - lastProgressEmitMs.get() >= 90L) {
                            lastProgressEmitMs.set(ts)
                            _scanStatus.update {
                                it.copy(
                                    scannedFiles = done,
                                    totalDiscovered = totalGroups,
                                    currentFile = "并发匹配海报 ($done/$totalGroups)：${resolvedItem.title}"
                                )
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        // Final batch flush
        val tailPair = dbWriteMutex.withLock {
            val itemsToFlush = pendingItemsBatch.values.toList()
            val filesToFlush = pendingFilesBatch.toList()
            pendingItemsBatch.clear()
            pendingFilesBatch.clear()
            itemsToFlush to filesToFlush
        }
        if (tailPair.first.isNotEmpty()) db.mediaItemDao().upsertAll(tailPair.first)
        if (tailPair.second.isNotEmpty()) db.mediaFileDao().upsertAll(tailPair.second)

        // Clean up superseded initial placeholder item IDs in one O(1) snapshot pass
        if (supersededInitialItemIds.isNotEmpty()) {
            val activeIdsNow = db.mediaFileDao().getAllFilesSnapshot().mapNotNullTo(HashSet()) { it.mediaItemId }
            for (oldInitId in supersededInitialItemIds) {
                if (oldInitId !in activeIdsNow) {
                    db.mediaItemDao().deleteById(oldInitId)
                }
            }
        }

        consolidateDuplicateMovieItems()
        return SourceScanOutcome(
            totalFiles = pass1Files.size,
            addedFiles = addedFilesCount,
            removedFiles = removedFilesCount,
            newlyMatchedPosters = newlyMatchedItemIds.size,
            reusedVaultPosters = reusedVaultItemIds.size
        )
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
        val tmdbResults = if (settings.hasTmdbAccess) {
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

    /**
     * On-demand TMDB per-episode enrichment when opening a TV/Anime detail page
     * (or refreshing metadata after the user configures their TMDB Key / mirror in Settings).
     */
    suspend fun enrichSeasonEpisodesIfNeeded(mediaItemId: String, seasonNumber: Int): Boolean =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.settings.value
            if (!settings.hasTmdbAccess || !settings.autoFetchTmdbEpisodeStills || seasonNumber <= 0) {
                return@withContext false
            }
            val attemptKey = "$mediaItemId|$seasonNumber|${settings.tmdbApiBaseUrl}|${settings.tmdbImageBaseUrl}|${settings.tmdbApiKey.hashCode()}"
            if (attemptKey in attemptedSeasonEnrichKeys) return@withContext false

            val item = db.mediaItemDao().getById(mediaItemId) ?: return@withContext false
            val seasonFiles = db.mediaFileDao().getByMediaItemId(mediaItemId).filter {
                (it.seasonNumber ?: 1) == seasonNumber && (it.episodeNumber ?: 0) > 0
            }
            if (seasonFiles.isEmpty()) return@withContext false

            val imgBase = settings.tmdbImageBaseUrl.trim().trimEnd('/').ifBlank { TmdbApiClient.DEFAULT_IMAGE_BASE_URL }
            val alreadyEnriched = seasonFiles.all { f ->
                val url = f.stillUrl.orEmpty()
                url.startsWith(imgBase) || url.contains("image.tmdb.org")
            }
            if (alreadyEnriched) {
                attemptedSeasonEnrichKeys += attemptKey
                return@withContext false
            }

            attemptedSeasonEnrichKeys += attemptKey
            var realTmdbId = item.tmdbId?.takeIf { it > 0 }
            if (realTmdbId == null) {
                val found = tmdbClient.searchAndFetch(item.title, item.year, isSeries = true, settings = settings)
                    ?: item.originalTitle?.takeIf { it.isNotBlank() && it != item.title }?.let { orig ->
                        tmdbClient.searchAndFetch(orig, item.year, isSeries = true, settings = settings)
                    }
                if (found != null && found.tmdbId > 0) {
                    realTmdbId = found.tmdbId
                    db.mediaItemDao().upsert(
                        item.copy(
                            tmdbId = found.tmdbId,
                            backdropUrl = found.backdropUrl ?: item.backdropUrl,
                            overview = item.overview?.takeIf { it.isNotBlank() } ?: found.overview,
                            castJson = if (item.castJson.isBlank() || item.castJson == "[]") {
                                if (found.cast.isNotEmpty()) json.encodeToString(found.cast) else item.castJson
                            } else {
                                item.castJson
                            },
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            val targetId = realTmdbId ?: return@withContext false
            val epMap = tmdbClient.fetchSeasonEpisodes(targetId, seasonNumber, settings)
            if (epMap.isEmpty()) return@withContext false

            var updatedAny = false
            for (file in seasonFiles) {
                val epNum = file.episodeNumber ?: continue
                val info = epMap[epNum] ?: continue
                val nextTitle = info.title?.takeIf { it.isNotBlank() } ?: file.episodeTitle
                val nextOverview = info.overview?.takeIf { it.isNotBlank() } ?: file.episodeOverview
                val nextStill = info.stillUrl?.takeIf { it.isNotBlank() } ?: file.stillUrl
                if (nextTitle != file.episodeTitle || nextOverview != file.episodeOverview || nextStill != file.stillUrl) {
                    db.mediaFileDao().upsert(
                        file.copy(
                            episodeTitle = nextTitle,
                            episodeOverview = nextOverview,
                            stillUrl = nextStill
                        )
                    )
                    updatedAny = true
                }
            }
            updatedAny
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

            val meta = if (tmdbId > 0 && settings.hasTmdbAccess) {
                tmdbClient.fetchDetails(tmdbId, mediaType, settings)
            } else {
                publicMetadataClient.fetchCandidateBySyntheticId(
                    syntheticId = tmdbId,
                    queryHint = queryHint.ifBlank { current.title },
                    mediaType = mediaType
                )
            } ?: error("未能获取在线海报元数据，请检查网络连接")

            val candidate = current.copy(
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
            val archived = runCatching {
                posterVault.archiveItem(
                    item = candidate,
                    posterSourceOverride = meta.posterUrl,
                    backdropSourceOverride = meta.backdropUrl,
                    forceReplace = true
                )
            }.getOrNull()
            val updated = candidate.copy(
                posterUrl = archived?.localPosterUri ?: candidate.posterUrl,
                backdropUrl = archived?.localBackdropUri ?: candidate.backdropUrl
            )
            db.mediaItemDao().upsert(updated)
            updated
        }
    }

    /**
     * Edits ONLY the display title (and optional year / category) in local Room DB without
     * modifying the original video file on cloud drive or local storage.
     * Optionally triggers immediate poster matching using the new display name.
     */
    suspend fun renameItemDisplayOnly(
        itemId: String,
        newTitle: String,
        newYear: Int? = null,
        newType: MediaType? = null,
        alsoRematchPoster: Boolean = false
    ): Result<MediaItemEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = newTitle.trim()
            if (cleanTitle.isEmpty()) error("显示名称不能为空")
            val current = db.mediaItemDao().getById(itemId)
                ?: error("找不到该影片条目")
            val targetType = newType ?: MediaType.fromString(current.mediaType)
            val targetYear = newYear ?: current.year

            var updated = current.copy(
                title = cleanTitle,
                sortTitle = cleanTitle.lowercase(),
                year = targetYear,
                mediaType = targetType.name,
                externalServerItemId = USER_OVERRIDE_TAG,
                updatedAt = System.currentTimeMillis()
            )

            if (alsoRematchPoster) {
                val settings = settingsStore.settings.value
                val itemFiles = db.mediaFileDao().getByMediaItemId(itemId)
                val isSeries = targetType == MediaType.SERIES ||
                    (targetType == MediaType.ANIME && itemFiles.size > 1) ||
                    MediaCategoryClassifier.isEpisodic(updated, itemFiles)

                // 1. Check permanent PosterVault by new title first (instant zero-network reuse!)
                val vaultHit = posterVault.findByTitle(cleanTitle)
                if (vaultHit != null) {
                    updated = updated.copy(
                        tmdbId = vaultHit.metadata.tmdbId ?: updated.tmdbId,
                        originalTitle = vaultHit.metadata.originalTitle ?: updated.originalTitle,
                        year = targetYear ?: vaultHit.metadata.year,
                        releaseDate = vaultHit.metadata.releaseDate ?: updated.releaseDate,
                        region = vaultHit.metadata.region ?: updated.region,
                        totalEpisodes = vaultHit.metadata.totalEpisodes ?: updated.totalEpisodes,
                        rating = vaultHit.metadata.rating ?: updated.rating,
                        overview = vaultHit.metadata.overview ?: updated.overview,
                        posterUrl = vaultHit.posterUri ?: updated.posterUrl,
                        backdropUrl = vaultHit.backdropUri ?: updated.backdropUrl,
                        genres = vaultHit.metadata.genres.ifBlank { updated.genres },
                        castJson = vaultHit.metadata.castJson.takeIf { it.isNotBlank() && it != "[]" } ?: updated.castJson,
                        runtimeMinutes = vaultHit.metadata.runtimeMinutes ?: updated.runtimeMinutes,
                        isMatched = true,
                        updatedAt = System.currentTimeMillis()
                    )
                } else {
                    // 2. Search online using the user's new display name
                    val meta = if (settings.hasTmdbAccess) {
                        tmdbClient.searchAndFetch(cleanTitle, targetYear, isSeries, settings)
                            ?: publicMetadataClient.searchAndMatch(cleanTitle, targetYear, isSeries)
                    } else {
                        publicMetadataClient.searchAndMatch(cleanTitle, targetYear, isSeries)
                    }
                    if (meta != null) {
                        val candidate = updated.copy(
                            tmdbId = meta.tmdbId.takeIf { it != 0 } ?: updated.tmdbId,
                            originalTitle = meta.originalTitle ?: updated.originalTitle,
                            year = targetYear ?: meta.year,
                            releaseDate = meta.releaseDate ?: updated.releaseDate,
                            region = meta.region ?: updated.region,
                            totalEpisodes = meta.totalEpisodes ?: updated.totalEpisodes,
                            rating = meta.rating ?: updated.rating,
                            overview = meta.overview ?: updated.overview,
                            posterUrl = meta.posterUrl ?: updated.posterUrl,
                            backdropUrl = meta.backdropUrl ?: updated.backdropUrl,
                            genres = meta.genres.joinToString(" / ").ifBlank { updated.genres },
                            castJson = if (meta.cast.isNotEmpty()) json.encodeToString(meta.cast) else updated.castJson,
                            runtimeMinutes = meta.runtimeMinutes ?: updated.runtimeMinutes,
                            isMatched = true,
                            updatedAt = System.currentTimeMillis()
                        )
                        val archived = runCatching {
                            posterVault.archiveItem(
                                item = candidate,
                                posterSourceOverride = meta.posterUrl,
                                backdropSourceOverride = meta.backdropUrl,
                                forceReplace = true
                            )
                        }.getOrNull()
                        updated = candidate.copy(
                            posterUrl = archived?.localPosterUri ?: candidate.posterUrl,
                            backdropUrl = archived?.localBackdropUri ?: candidate.backdropUrl
                        )
                    }
                }
            }

            db.mediaItemDao().upsert(updated)
            updated
        }
    }

    suspend fun fetchCandidateSeasons(tmdbId: Int, mediaType: MediaType): List<TmdbSeasonSummary> =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.settings.value
            if (tmdbId > 0 && settings.hasTmdbAccess && mediaType != MediaType.MOVIE) {
                val remote = tmdbClient.fetchTvSeasons(tmdbId, settings)
                if (remote.isNotEmpty()) return@withContext remote
            }
            (1..5).map { s -> TmdbSeasonSummary(seasonNumber = s, name = "第 $s 季", episodeCount = 0) } +
                TmdbSeasonSummary(seasonNumber = 0, name = "特典 / SP", episodeCount = 0)
        }

    suspend fun fetchCandidateSeasonEpisodes(tmdbId: Int, seasonNumber: Int): List<TmdbEpisodeInfo> =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.settings.value
            if (tmdbId <= 0 || !settings.hasTmdbAccess) return@withContext emptyList()
            tmdbClient.fetchSeasonEpisodes(tmdbId, seasonNumber, settings)
                .values
                .sortedBy { it.episodeNumber }
        }

    /**
     * Rematches a MediaItem to a chosen movie/series AND applies user-selected specific
     * (seasonNumber, episodeNumber) bindings for individual video files (fetching exact TMDB
     * episode titles, overviews & 16:9 stills when available). Never touches original files.
     */
    suspend fun manualRematchItemWithEpisodes(
        currentItemId: String,
        tmdbId: Int,
        mediaType: MediaType,
        queryHint: String = "",
        fileEpisodeBindings: Map<String, Pair<Int, Int>> = emptyMap()
    ): Result<MediaItemEntity> = withContext(Dispatchers.IO) {
        val baseResult = manualRematchItem(currentItemId, tmdbId, mediaType, queryHint)
        val updatedItem = baseResult.getOrElse { return@withContext Result.failure(it) }
        if (fileEpisodeBindings.isEmpty()) return@withContext Result.success(updatedItem)

        runCatching {
            val settings = settingsStore.settings.value
            val files = db.mediaFileDao().getByMediaItemId(currentItemId)
            val realTmdbId = updatedItem.tmdbId?.takeIf { it > 0 }
            val distinctSeasons = fileEpisodeBindings.values.map { it.first }.distinct()
            val episodesBySeason = HashMap<Int, Map<Int, TmdbEpisodeInfo>>()
            if (realTmdbId != null && settings.hasTmdbAccess) {
                for (seasonNum in distinctSeasons) {
                    if (seasonNum >= 0) {
                        episodesBySeason[seasonNum] = tmdbClient.fetchSeasonEpisodes(realTmdbId, seasonNum, settings)
                    }
                }
            }

            val updatedFiles = ArrayList<MediaFileEntity>()
            for (file in files) {
                val binding = fileEpisodeBindings[file.id] ?: continue
                val (seasonNum, epNum) = binding
                val info = episodesBySeason[seasonNum]?.get(epNum)
                updatedFiles += file.copy(
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    episodeTitle = info?.title?.takeIf { it.isNotBlank() } ?: file.episodeTitle,
                    episodeOverview = info?.overview?.takeIf { it.isNotBlank() } ?: file.episodeOverview,
                    stillUrl = info?.stillUrl?.takeIf { it.isNotBlank() } ?: file.stillUrl
                )
            }
            if (updatedFiles.isNotEmpty()) {
                db.mediaFileDao().upsertAll(updatedFiles)
            }
            updatedItem
        }
    }

    /**
     * Updates a single file's display title and/or (seasonNumber, episodeNumber) mapping in Room DB
     * without touching the underlying file on cloud drive or local storage.
     */
    suspend fun updateFileDisplayAndEpisode(
        fileId: String,
        customDisplayTitle: String?,
        seasonNumber: Int?,
        episodeNumber: Int?
    ): Result<MediaFileEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val file = db.mediaFileDao().getById(fileId) ?: error("找不到该视频文件记录")
            val trimmedTitle = customDisplayTitle?.trim()
            var nextTitle = trimmedTitle?.takeIf { it.isNotEmpty() }
            var nextOverview = file.episodeOverview
            var nextStill = file.stillUrl

            // If user changed season/episode and parent item has a TMDB ID, pull exact episode metadata if title wasn't custom-typed
            val parentItem = file.mediaItemId?.let { db.mediaItemDao().getById(it) }
            val settings = settingsStore.settings.value
            val tmdbId = parentItem?.tmdbId?.takeIf { it > 0 }
            if (tmdbId != null && settings.hasTmdbAccess && seasonNumber != null && episodeNumber != null && episodeNumber > 0) {
                val epMap = tmdbClient.fetchSeasonEpisodes(tmdbId, seasonNumber, settings)
                epMap[episodeNumber]?.let { info ->
                    if (nextTitle.isNullOrBlank()) {
                        nextTitle = info.title?.takeIf { it.isNotBlank() }
                    }
                    nextOverview = info.overview?.takeIf { it.isNotBlank() } ?: nextOverview
                    nextStill = info.stillUrl?.takeIf { it.isNotBlank() } ?: nextStill
                }
            }

            val updated = file.copy(
                episodeTitle = nextTitle,
                episodeOverview = nextOverview,
                stillUrl = nextStill,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber
            )
            db.mediaFileDao().upsert(updated)

            // Also ensure parent item is marked user-overridden so scans keep this mapping
            if (parentItem != null && parentItem.externalServerItemId != USER_OVERRIDE_TAG) {
                db.mediaItemDao().upsert(
                    parentItem.copy(
                        externalServerItemId = USER_OVERRIDE_TAG,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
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

    /**
     * Level-by-level parallel BFS directory walker with bounded concurrency:
     * - Local SAF / USB OTG / SMB / WebDAV: up to 6 concurrent directory listings
     * - Cloud drives (Quark / Baidu / Aliyun / 115): up to 4 concurrent listings paced by CloudRateLimiter
     */
    private suspend fun collectFilesParallel(
        provider: VfsProvider,
        rootPath: String,
        maxDepth: Int,
        maxDirectories: Int,
        concurrency: Int,
        isCloudDrive: Boolean,
        externalSubRule: ExternalSubRule
    ): List<DiscoveredMediaFile> {
        val discovered = java.util.Collections.synchronizedList(ArrayList<DiscoveredMediaFile>())
        val visitedDirs = AtomicInteger(0)
        val lastStatusEmitMs = AtomicLong(0L)
        val sem = Semaphore(concurrency.coerceIn(1, 8))

        fun formatSubRef(sub: VfsFile): String {
            val extra = sub.extraUri
            return if (isCloudDrive && !extra.isNullOrBlank()) {
                "$extra/${sub.name}"
            } else {
                extra ?: sub.path
            }
        }

        var currentLevel = listOf(rootPath)
        for (depth in 0..maxDepth) {
            coroutineContext.ensureActive()
            if (currentLevel.isEmpty() || visitedDirs.get() >= maxDirectories) break

            val remainingBudget = (maxDirectories - visitedDirs.get()).coerceAtLeast(0)
            val dirsToScan = currentLevel.take(remainingBudget)
            if (dirsToScan.isEmpty()) break

            val nextLevelLists = coroutineScope {
                dirsToScan.map { dirPath ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            coroutineContext.ensureActive()
                            if (visitedDirs.incrementAndGet() > maxDirectories) return@withPermit emptyList<String>()

                            val now = System.currentTimeMillis()
                            if (depth == 0 || now - lastStatusEmitMs.get() >= 100L) {
                                lastStatusEmitMs.set(now)
                                val displayDir = dirPath.trim('/').takeIf { it.isNotEmpty() } ?: "根目录"
                                val count = discovered.size
                                val suffix = if (count > 0) "（已发现 $count 个视频）" else ""
                                _scanStatus.update {
                                    it.copy(
                                        totalDiscovered = count,
                                        currentFile = "并发扫描目录：$displayDir$suffix"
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

                            // Skip hidden dot-files (`._*` 4KB macOS AppleDouble files!), tiny <128KB stubs, and junk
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

                            val foundInDir = ArrayList<DiscoveredMediaFile>(videos.size)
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

                                foundInDir += DiscoveredMediaFile(
                                    file = video,
                                    nfoPath = (exactNfo ?: folderNfo)?.let { it.extraUri ?: it.path },
                                    matchingSubtitles = matchedSubs,
                                    localPosterUri = videoPoster ?: folderPoster,
                                    localBackdropUri = videoBackdrop ?: folderBackdrop
                                )
                            }
                            if (foundInDir.isNotEmpty()) {
                                discovered.addAll(foundInDir)
                                val ts = System.currentTimeMillis()
                                if (ts - lastStatusEmitMs.get() >= 100L) {
                                    lastStatusEmitMs.set(ts)
                                    val totalNow = discovered.size
                                    _scanStatus.update {
                                        it.copy(
                                            totalDiscovered = totalNow,
                                            currentFile = "已发现 $totalNow 个视频 · ${videos.last().name}"
                                        )
                                    }
                                }
                            }

                            children.asSequence()
                                .filter { it.isDirectory && !shouldSkipDirectory(dirPath, it.name) }
                                .map { it.path }
                                .toList()
                        }
                    }
                }.awaitAll()
            }
            currentLevel = nextLevelLists.flatten()
        }
        return discovered.toList()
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
        private const val LOCAL_DIR_WALK_CONCURRENCY = 6
        private const val CLOUD_DIR_WALK_CONCURRENCY = 4
        private const val POSTER_SCRAPE_CONCURRENCY = 10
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
