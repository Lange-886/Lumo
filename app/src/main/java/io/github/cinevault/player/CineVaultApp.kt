package io.github.cinevault.player

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import io.github.cinevault.player.di.AppContainer
import java.util.concurrent.TimeUnit

class CineVaultApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader {
        val imageHttpClient = container.httpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host.lowercase()
                val builder = req.newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"
                    )
                if (host.endsWith("doubanio.com") || host.endsWith("douban.com")) {
                    builder.header("Referer", "https://movie.douban.com/")
                }
                chain.proceed(builder.build())
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .crossfade(true)
            .build()
    }

    override fun onTerminate() {
        super.onTerminate()
        container.proxyServer.stop()
    }
}
