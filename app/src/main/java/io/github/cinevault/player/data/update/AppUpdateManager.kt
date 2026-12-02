package io.github.cinevault.player.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.cinevault.player.BuildConfig
import io.github.cinevault.player.data.local.SettingsStore
import io.github.cinevault.player.data.model.UpdateDownloadRoute
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface ApkInstallAction {
    data class RequestUnknownSourcesPermission(val settingsIntent: Intent) : ApkInstallAction
    data class LaunchSystemInstaller(val installIntent: Intent) : ApkInstallAction
}

class AppUpdateManager(
    private val appContext: Context,
    baseHttpClient: OkHttpClient,
    private val settingsStore: SettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val metadataHttpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val downloadHttpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var downloadJob: Job? = null

    val releaseRepoSlug: String
        get() = BuildConfig.GITHUB_RELEASE_REPO.trim()

    val releasesPageUrl: String?
        get() = releaseRepoSlug.takeIf { it.contains('/') }?.let { "https://github.com/$it/releases" }

    val primaryAbi: String
        get() = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "universal" }

    private val updatesDir: File
        get() = File(appContext.cacheDir, "updates").apply { mkdirs() }

    fun cleanupStaleApks() {
        scope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val maxAgeMs = 7L * 24L * 60L * 60L * 1000L
                updatesDir.listFiles()?.forEach { file ->
                    if (file.name.endsWith(".part") || (now - file.lastModified() > maxAgeMs)) {
                        file.delete()
                    } else if (file.name.endsWith(".apk", ignoreCase = true)) {
                        val info = readArchivePackageInfo(file)
                        val archiveVer = info?.longVersionCode ?: 0L
                        if (archiveVer <= BuildConfig.VERSION_CODE.toLong()) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    fun checkForUpdates(manual: Boolean) {
        val currentState = _state.value
        if (currentState is AppUpdateUiState.Checking ||
            currentState is AppUpdateUiState.Downloading ||
            currentState is AppUpdateUiState.Verifying
        ) {
            return
        }

        val settings = settingsStore.settings.value
        val now = System.currentTimeMillis()
        if (!manual) {
            if (!settings.autoCheckUpdates) return
            if (now - settings.lastUpdateCheckMs < AUTO_CHECK_INTERVAL_MS) return
        }

        val repoSlug = releaseRepoSlug
        if (!repoSlug.contains('/')) {
            if (manual) {
                _state.value = AppUpdateUiState.Error(
                    message = "当前构建未绑定 GitHub 公开仓库（version.properties 中的 GITHUB_RELEASE_REPO 为空）。请完成仓库初始化后构建正式版。"
                )
            }
            return
        }

        scope.launch {
            if (manual) {
                _state.value = AppUpdateUiState.Checking
            }
            val result = fetchLatestRelease(repoSlug, settings.customUpdateMirrorPrefix)
            settingsStore.update { it.copy(lastUpdateCheckMs = System.currentTimeMillis()) }

            result.fold(
                onSuccess = { release ->
                    val hasNew = UpdateReleaseParser.isUpdateAvailable(
                        remote = release,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME
                    )
                    if (hasNew || release.isCurrentVersionRecalled) {
                        val ignored = !manual &&
                            !release.isCurrentVersionRecalled &&
                            release.versionCode > 0 &&
                            release.versionCode == settings.ignoredUpdateVersionCode
                        if (!ignored) {
                            _state.value = AppUpdateUiState.Available(release = release, userTriggered = manual)
                        }
                    } else if (manual) {
                        _state.value = AppUpdateUiState.UpToDate(
                            currentVersionName = BuildConfig.VERSION_NAME,
                            currentVersionCode = BuildConfig.VERSION_CODE,
                            checkedSource = release.metadataSource
                        )
                    }
                },
                onFailure = { err ->
                    if (manual) {
                        _state.value = AppUpdateUiState.Error(
                            message = "检查更新失败：${err.message ?: "网络连接超时"}。可在设置中配置加速代理，或直接打开 GitHub Releases 下载。",
                            releasePageUrl = releasesPageUrl
                        )
                    }
                }
            )
        }
    }

    fun startDownload(release: ResolvedUpdateRelease) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val settings = settingsStore.settings.value
            val routePref = UpdateDownloadRoute.fromString(settings.updateDownloadRoute)
            val routes = UpdateReleaseParser.buildCandidateDownloadRoutes(
                directUrl = release.selectedAsset.downloadUrl,
                routePreference = routePref,
                customMirrorPrefix = settings.customUpdateMirrorPrefix,
                manifestMirrorPrefixes = release.mirrorPrefixes
            )
            if (routes.isEmpty()) {
                _state.value = AppUpdateUiState.Error(
                    message = "未找到可用的安装包下载地址。",
                    releasePageUrl = release.releaseUrl.ifBlank { releasesPageUrl }
                )
                return@launch
            }

            val safeName = release.selectedAsset.fileName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            val targetFile = File(updatesDir, safeName)

            // Fast path: if already downloaded & verified on disk, jump straight to ReadyToInstall
            if (targetFile.exists() && targetFile.length() > 1024L * 1024L) {
                _state.value = AppUpdateUiState.Verifying(release)
                val cachedVerify = verifyDownloadedApk(targetFile, release)
                if (cachedVerify != null && cachedVerify.second != ApkSignatureStatus.UNTRUSTED_MISMATCH) {
                    _state.value = AppUpdateUiState.ReadyToInstall(
                        release = release,
                        apkFile = targetFile,
                        sha256Verified = cachedVerify.first,
                        signatureStatus = cachedVerify.second
                    )
                    return@launch
                } else {
                    targetFile.delete()
                }
            }

            val errors = mutableListOf<String>()
            for (route in routes) {
                if (!isActive) return@launch
                val partFile = File(updatesDir, "$safeName.part")
                partFile.delete()

                val downloadedOk = runCatching {
                    downloadFromRoute(route, release, partFile)
                }.fold(
                    onSuccess = { true },
                    onFailure = { err ->
                        if (err is CancellationException) throw err
                        partFile.delete()
                        errors += "${route.label}: ${err.message ?: "下载中断"}"
                        false
                    }
                )
                if (!downloadedOk) continue

                _state.value = AppUpdateUiState.Verifying(release)
                val verifyResult = verifyDownloadedApk(partFile, release)
                if (verifyResult == null) {
                    partFile.delete()
                    errors += "${route.label}: SHA-256 校验未通过或安装包损坏"
                    continue
                }
                val (shaVerified, sigStatus) = verifyResult
                if (sigStatus == ApkSignatureStatus.UNTRUSTED_MISMATCH) {
                    partFile.delete()
                    errors += "${route.label}: 签名证书不匹配（已自动拦截并删除）"
                    continue
                }

                targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                _state.value = AppUpdateUiState.ReadyToInstall(
                    release = release,
                    apkFile = targetFile,
                    sha256Verified = shaVerified,
                    signatureStatus = sigStatus
                )
                return@launch
            }

            _state.value = AppUpdateUiState.Error(
                message = "所有下载线路均未通过校验：\n" + errors.takeLast(3).joinToString("\n"),
                releasePageUrl = release.releaseUrl.ifBlank { releasesPageUrl }
            )
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = AppUpdateUiState.Idle
    }

    fun ignoreVersion(versionCode: Int) {
        if (versionCode > 0) {
            settingsStore.update { it.copy(ignoredUpdateVersionCode = versionCode) }
        }
        _state.value = AppUpdateUiState.Idle
    }

    fun dismiss() {
        val cur = _state.value
        if (cur !is AppUpdateUiState.Downloading && cur !is AppUpdateUiState.Verifying) {
            _state.value = AppUpdateUiState.Idle
        }
    }

    fun prepareInstallAction(apkFile: File): ApkInstallAction {
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return ApkInstallAction.RequestUnknownSourcesPermission(permIntent)
        }
        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return ApkInstallAction.LaunchSystemInstaller(installIntent)
    }

    fun getInstalledSigningCertSha256(): String {
        return runCatching {
            val pkgInfo = getInstalledPackageInfo()
            extractSigningCertSha256s(pkgInfo).firstOrNull().orEmpty()
        }.getOrDefault("")
    }

    private suspend fun fetchLatestRelease(
        repoSlug: String,
        customMirrorPrefix: String
    ): Result<ResolvedUpdateRelease> = withContext(Dispatchers.IO) {
        val supportedAbis = Build.SUPPORTED_ABIS.toList()
        val candidates = UpdateReleaseParser.buildCandidateMetadataUrls(repoSlug, customMirrorPrefix)
        val errors = mutableListOf<String>()

        for ((sourceLabel, url) in candidates) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Lumo-Android/${BuildConfig.VERSION_NAME}")
                if (url.contains("api.github.com")) {
                    reqBuilder.header("Accept", "application/vnd.github+json")
                    reqBuilder.header("X-GitHub-Api-Version", "2022-11-28")
                } else {
                    reqBuilder.header("Cache-Control", "no-cache")
                }

                metadataHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        errors += "$sourceLabel (HTTP ${resp.code})"
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank() || body.trimStart().startsWith("<")) {
                        errors += "$sourceLabel (非 JSON 响应)"
                        return@use
                    }
                    val parsed = if (url.contains("api.github.com")) {
                        UpdateReleaseParser.parseGitHubReleaseJson(body, supportedAbis, sourceLabel)
                    } else {
                        UpdateReleaseParser.parseManifestJson(
                            rawJson = body,
                            supportedAbis = supportedAbis,
                            currentVersionCode = BuildConfig.VERSION_CODE,
                            metadataSource = sourceLabel
                        )
                    }
                    if (parsed != null) {
                        return@withContext Result.success(parsed)
                    }
                    errors += "$sourceLabel (清单解析为空)"
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                errors += "$sourceLabel (${e.javaClass.simpleName})"
            }
        }

        Result.failure(IllegalStateException(errors.joinToString("；").ifBlank { "无法连接更新服务" }))
    }

    private suspend fun downloadFromRoute(
        route: CandidateDownloadRoute,
        release: ResolvedUpdateRelease,
        destFile: File
    ) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(route.url)
            .header("User-Agent", "Lumo-Android/${BuildConfig.VERSION_NAME}")
            .build()

        downloadHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code}")
            }
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                error("加速节点返回异常页面 ($contentType)")
            }
            val body = resp.body ?: error("响应体为空")
            val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.selectedAsset.sizeBytes
            var downloaded = 0L
            var lastEmitMs = 0L
            var lastEmitBytes = 0L

            _state.value = AppUpdateUiState.Downloading(
                release = release,
                downloadedBytes = 0L,
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                activeRouteLabel = route.label
            )

            body.byteStream().use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        if (!isActive) throw CancellationException("User cancelled download")
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 220L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            val dt = (now - lastEmitMs).coerceAtLeast(1L)
                            val speed = if (lastEmitMs == 0L) 0L else ((downloaded - lastEmitBytes) * 1000L) / dt
                            lastEmitMs = now
                            lastEmitBytes = downloaded
                            _state.value = AppUpdateUiState.Downloading(
                                release = release,
                                downloadedBytes = downloaded,
                                totalBytes = totalBytes,
                                speedBytesPerSec = speed.coerceAtLeast(0L),
                                activeRouteLabel = route.label
                            )
                        }
                    }
                    output.flush()
                }
            }

            // Basic ZIP magic header check ("PK") before hashing
            if (destFile.length() < 1024L * 1024L || !hasZipMagicHeader(destFile)) {
                error("下载文件并非有效 APK")
            }
        }
    }

    /**
     * Two-layer verification:
     * 1. Streaming SHA-256 digest verification against manifest/release checksum.
     * 2. Android PackageInfo + Signing Certificate SHA-256 verification against installed app & official Release cert.
     */
    private fun verifyDownloadedApk(
        apkFile: File,
        release: ResolvedUpdateRelease
    ): Pair<Boolean, ApkSignatureStatus>? {
        val expectedSha = release.selectedAsset.sha256.trim().lowercase()
        val shaVerified = if (expectedSha.length == 64) {
            val actualSha = computeFileSha256(apkFile)
            if (actualSha != expectedSha) {
                return null
            }
            true
        } else {
            false
        }

        val archiveInfo = readArchivePackageInfo(apkFile) ?: return null
        val expectedReleasePkg = appContext.packageName.removeSuffix(".debug")
        if (archiveInfo.packageName != expectedReleasePkg && archiveInfo.packageName != appContext.packageName) {
            return null
        }

        val archiveCerts = extractSigningCertSha256s(archiveInfo)
        if (archiveCerts.isEmpty()) {
            return shaVerified to ApkSignatureStatus.UNTRUSTED_MISMATCH
        }

        val installedCerts = runCatching { extractSigningCertSha256s(getInstalledPackageInfo()) }
            .getOrDefault(emptySet())
        val officialPinnedCert = BuildConfig.RELEASE_CERT_SHA256.trim().lowercase()
        val manifestCert = release.signingCertSha256.trim().lowercase()

        val sigStatus = when {
            installedCerts.isNotEmpty() && archiveCerts.any { it in installedCerts } ->
                ApkSignatureStatus.MATCHES_INSTALLED

            officialPinnedCert.length == 64 && officialPinnedCert in archiveCerts ->
                ApkSignatureStatus.MATCHES_OFFICIAL_RELEASE_BUT_DIFFERS_FROM_INSTALLED

            officialPinnedCert.isEmpty() && manifestCert.length == 64 && manifestCert in archiveCerts ->
                ApkSignatureStatus.MATCHES_OFFICIAL_RELEASE_BUT_DIFFERS_FROM_INSTALLED

            else -> ApkSignatureStatus.UNTRUSTED_MISMATCH
        }

        return shaVerified to sigStatus
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(): PackageInfo {
        val pm = appContext.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                appContext.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }

    @Suppress("DEPRECATION")
    private fun readArchivePackageInfo(apkFile: File): PackageInfo? {
        val pm = appContext.packageManager
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull()
    }

    private fun extractSigningCertSha256s(pkgInfo: PackageInfo): Set<String> {
        val signingInfo = pkgInfo.signingInfo ?: return emptySet()
        val signatures = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()

        return signatures.mapNotNull { sig ->
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                digest.joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n == -1) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hasZipMagicHeader(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(2)
                fis.read(header) == 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L // 12 hours
    }
}
