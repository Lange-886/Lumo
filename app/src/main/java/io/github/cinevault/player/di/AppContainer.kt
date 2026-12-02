package io.github.cinevault.player.di

import android.content.Context
import io.github.cinevault.player.data.local.CineVaultDatabase
import io.github.cinevault.player.data.local.SettingsStore
import io.github.cinevault.player.data.proxy.LocalStreamProxyServer
import io.github.cinevault.player.data.scraper.MediaScannerAndScraper
import io.github.cinevault.player.data.scraper.PublicMetadataClient
import io.github.cinevault.player.data.scraper.TmdbApiClient
import io.github.cinevault.player.data.scraper.VideoFrameThumbnailer
import io.github.cinevault.player.data.sync.AppBackupAndCacheManager
import io.github.cinevault.player.data.sync.WebDavSyncManager
import io.github.cinevault.player.data.update.AppUpdateManager
import io.github.cinevault.player.data.vfs.EmbyJellyfinClient
import io.github.cinevault.player.data.vfs.VfsRegistry
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val database: CineVaultDatabase = CineVaultDatabase.getInstance(appContext)
    val settingsStore: SettingsStore = SettingsStore(appContext)
    val proxyServer: LocalStreamProxyServer = LocalStreamProxyServer()
    val vfsRegistry: VfsRegistry = VfsRegistry(appContext, httpClient, proxyServer)
    val embyClient: EmbyJellyfinClient = EmbyJellyfinClient(httpClient)
    val tmdbClient: TmdbApiClient = TmdbApiClient(httpClient)
    val publicMetadataClient: PublicMetadataClient = PublicMetadataClient(httpClient)
    val videoThumbnailer: VideoFrameThumbnailer = VideoFrameThumbnailer(appContext, database)
    val scannerAndScraper: MediaScannerAndScraper = MediaScannerAndScraper(
        db = database,
        vfsRegistry = vfsRegistry,
        tmdbClient = tmdbClient,
        publicMetadataClient = publicMetadataClient,
        embyClient = embyClient,
        settingsStore = settingsStore
    )
    val webDavSyncManager: WebDavSyncManager = WebDavSyncManager(
        db = database,
        settingsStore = settingsStore,
        httpClient = httpClient
    )
    val backupAndCacheManager: AppBackupAndCacheManager = AppBackupAndCacheManager(
        appContext = appContext,
        db = database,
        settingsStore = settingsStore,
        videoThumbnailer = videoThumbnailer
    )
    val appUpdateManager: AppUpdateManager = AppUpdateManager(
        appContext = appContext,
        baseHttpClient = httpClient,
        settingsStore = settingsStore
    )
}
