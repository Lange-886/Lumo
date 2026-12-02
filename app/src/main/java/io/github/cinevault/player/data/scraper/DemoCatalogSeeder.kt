package io.github.cinevault.player.data.scraper

import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.MediaFileEntity
import io.github.cinevault.player.data.local.MediaItemEntity
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.CastMember
import io.github.cinevault.player.data.model.MediaType
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Seeds Creative Commons (CC BY 3.0) open movies produced by Blender Foundation
 * so users can verify the poster wall, tablet split-pane detail view, and dual-engine
 * (Media3 + libmpv) streaming playback immediately with zero copyright risk.
 */
object DemoCatalogSeeder {
    private val json = Json { encodeDefaults = true }
    const val DEMO_SOURCE_ID = "source_cc_open_movies"

    fun createDemoSource(): MediaSourceEntity = MediaSourceEntity(
        id = DEMO_SOURCE_ID,
        name = "Blender 开源影院 (CC 演示)",
        type = SourceType.DEMO.name,
        configJson = json.encodeToString(SourceConfig(baseUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample")),
        enabled = true,
        directMode = true,
        lastScanTime = System.currentTimeMillis(),
        itemCount = 5
    )

    suspend fun seedIntoDatabase(db: CineVaultDatabase, source: MediaSourceEntity): Int {
        val now = System.currentTimeMillis()
        val items = listOf(
            MediaItemEntity(
                id = "cc:movie:big_buck_bunny",
                mediaType = MediaType.MOVIE.name,
                title = "Big Buck Bunny（大雄兔）",
                originalTitle = "Big Buck Bunny",
                sortTitle = "big buck bunny",
                year = 2008,
                releaseDate = "2008/5/30",
                region = "荷兰",
                rating = 8.4f,
                overview = "由 Blender Foundation 出品的经典 CC BY 3.0 开源 3D 动画短片：一只心地善良、体型硕大的兔子在宁静的森林中被三只调皮的啮齿动物百般捉弄后，决定展开一场充满巧思的幽默反击。",
                posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
                backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
                genres = "动画 / 喜剧 / 开源短片",
                castJson = json.encodeToString(
                    listOf(
                        CastMember("Sacha Goedegebure", "导演"),
                        CastMember("Ton Roosendaal", "制片人"),
                        CastMember("Blender Institute", "开源动画工作室")
                    )
                ),
                runtimeMinutes = 10,
                resolutionBadge = "1080P",
                codecBadge = "H264",
                audioBadge = "AAC",
                sourceId = source.id,
                isMatched = true,
                addedAt = now - 1000L,
                updatedAt = now - 1000L
            ),
            MediaItemEntity(
                id = "cc:movie:sintel",
                mediaType = MediaType.MOVIE.name,
                title = "Sintel（辛特尔）",
                originalTitle = "Sintel",
                sortTitle = "sintel",
                year = 2010,
                releaseDate = "2010/9/27",
                region = "荷兰",
                rating = 8.7f,
                overview = "Blender 开源奇幻史诗短片（CC BY 3.0）：独自漂泊的少女辛特尔为了寻找与自己相依为命的小龙 Scales，踏上穿越荒原、雪山与远古遗迹的奇幻冒险旅程。",
                posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
                backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
                genres = "奇幻 / 冒险 / 动画",
                castJson = json.encodeToString(
                    listOf(
                        CastMember("Colin Levy", "导演"),
                        CastMember("Halina Reijn", "Sintel 配音"),
                        CastMember("Thom Hoffman", "Shaman 配音")
                    )
                ),
                runtimeMinutes = 15,
                resolutionBadge = "1080P",
                codecBadge = "H264",
                audioBadge = "AAC",
                sourceId = source.id,
                isMatched = true,
                addedAt = now - 2000L,
                updatedAt = now - 2000L
            ),
            MediaItemEntity(
                id = "cc:movie:tears_of_steel",
                mediaType = MediaType.MOVIE.name,
                title = "Tears of Steel（钢铁之泪）",
                originalTitle = "Tears of Steel",
                sortTitle = "tears of steel",
                year = 2012,
                releaseDate = "2012/9/26",
                region = "荷兰",
                rating = 8.1f,
                overview = "Blender 开源科幻实拍与 CGI 合成短片（CC BY 3.0）：在未来阿姆斯特丹，一群战士与科学家聚集在老教堂，试图重现一次决定人类与机械命运的关键历史瞬间。",
                posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
                backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
                genres = "科幻 / 动作 / 实拍合成",
                castJson = json.encodeToString(
                    listOf(
                        CastMember("Ian Hubert", "导演 / 编剧"),
                        CastMember("Derek de Lint", "Old Thom"),
                        CastMember("Sergio Hasselbaink", "Barley")
                    )
                ),
                runtimeMinutes = 12,
                resolutionBadge = "1080P",
                hdrBadge = "HDR",
                codecBadge = "H264",
                audioBadge = "AAC",
                sourceId = source.id,
                isMatched = true,
                addedAt = now - 3000L,
                updatedAt = now - 3000L
            ),
            MediaItemEntity(
                id = "cc:series:blender_anthology",
                mediaType = MediaType.SERIES.name,
                title = "Blender 开源短片合集",
                originalTitle = "Blender Open Movie Anthology",
                sortTitle = "blender open movie anthology",
                year = 2006,
                releaseDate = "2006/5/18",
                region = "荷兰",
                totalEpisodes = 2,
                rating = 8.6f,
                overview = "演示多季分集与自动连播功能：收录 Blender Foundation 公开发布的 Creative Commons 开源实验短片，支持体验选集抽屉、跳过片头片尾与双内核切换。",
                posterUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
                backdropUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
                genres = "剧集演示 / 动画 / 开源",
                castJson = json.encodeToString(
                    listOf(
                        CastMember("Bassam Kurdali", "导演"),
                        CastMember("Blender Studio", "出品方")
                    )
                ),
                runtimeMinutes = 11,
                resolutionBadge = "1080P",
                codecBadge = "H264",
                audioBadge = "AAC",
                sourceId = source.id,
                isMatched = true,
                skipIntroSec = 15,
                addedAt = now - 4000L,
                updatedAt = now - 4000L
            )
        )

        val files = listOf(
            MediaFileEntity(
                id = "ccfile:big_buck_bunny",
                sourceId = source.id,
                mediaItemId = "cc:movie:big_buck_bunny",
                remotePath = "/BigBuckBunny.2008.1080p.mp4",
                fileName = "Big.Buck.Bunny.2008.1080p.H264.AAC.mp4",
                parentFolder = "OpenMovies",
                fileSize = 158_008_374L,
                durationMs = 596_000L,
                directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
            ),
            MediaFileEntity(
                id = "ccfile:sintel",
                sourceId = source.id,
                mediaItemId = "cc:movie:sintel",
                remotePath = "/Sintel.2010.1080p.mp4",
                fileName = "Sintel.2010.1080p.H264.AAC.mp4",
                parentFolder = "OpenMovies",
                fileSize = 192_412_110L,
                durationMs = 888_000L,
                directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"
            ),
            MediaFileEntity(
                id = "ccfile:tears_of_steel",
                sourceId = source.id,
                mediaItemId = "cc:movie:tears_of_steel",
                remotePath = "/TearsOfSteel.2012.1080p.mp4",
                fileName = "Tears.of.Steel.2012.1080p.H264.AAC.mp4",
                parentFolder = "OpenMovies",
                fileSize = 185_210_940L,
                durationMs = 734_000L,
                directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"
            ),
            MediaFileEntity(
                id = "ccfile:anthology_s01e01",
                sourceId = source.id,
                mediaItemId = "cc:series:blender_anthology",
                remotePath = "/Anthology/S01E01.ElephantsDream.mp4",
                fileName = "Blender.Anthology.S01E01.Elephants.Dream.1080p.mp4",
                parentFolder = "Season 01",
                fileSize = 169_512_880L,
                seasonNumber = 1,
                episodeNumber = 1,
                episodeTitle = "Elephants Dream（大象之梦）",
                episodeOverview = "第一部完全采用开源软件 Blender 制作的超现实机械世界短片，跟随 Proog 与 Emo 穿梭奇幻装置。",
                stillUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
                durationMs = 653_000L,
                directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"
            ),
            MediaFileEntity(
                id = "ccfile:anthology_s01e02",
                sourceId = source.id,
                mediaItemId = "cc:series:blender_anthology",
                remotePath = "/Anthology/S01E02.ForBiggerEscapes.mp4",
                fileName = "Blender.Anthology.S01E02.Showcase.1080p.mp4",
                parentFolder = "Season 01",
                fileSize = 2_299_653L,
                seasonNumber = 1,
                episodeNumber = 2,
                episodeTitle = "高动态场景快速测试片段",
                episodeOverview = "短时长流畅起播片段，适合快速验证自动连播下一集、跳过片头片尾及进度记录回写。",
                stillUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerEscapes.jpg",
                durationMs = 15_000L,
                directStreamUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerEscapes.mp4"
            )
        )

        db.mediaItemDao().upsertAll(items)
        db.mediaFileDao().upsertAll(files)
        return files.size
    }
}
