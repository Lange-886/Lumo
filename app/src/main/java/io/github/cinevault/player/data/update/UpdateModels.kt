package io.github.cinevault.player.data.update

import io.github.cinevault.player.data.model.UpdateDownloadRoute
import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class UpdateManifest(
    val schemaVersion: Int = 1,
    val channel: String = "stable",
    val versionCode: Int = 0,
    val versionName: String = "",
    val tagName: String = "",
    val publishedAt: String = "",
    val minSdk: Int = 28,
    val releaseUrl: String = "",
    val changelog: String = "",
    val signingCertSha256: String = "",
    val recalledVersionCodes: List<Int> = emptyList(),
    val mirrorPrefixes: List<String> = emptyList(),
    val assets: List<UpdateApkAsset> = emptyList()
)

@Serializable
data class UpdateApkAsset(
    val abi: String = "universal",
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val downloadUrl: String = ""
)

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

@Serializable
internal data class GitHubReleaseAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

data class ResolvedUpdateRelease(
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val publishedAt: String,
    val releaseUrl: String,
    val changelog: String,
    val signingCertSha256: String,
    val isCurrentVersionRecalled: Boolean,
    val selectedAsset: UpdateApkAsset,
    val mirrorPrefixes: List<String>,
    val metadataSource: String
)

data class CandidateDownloadRoute(
    val label: String,
    val url: String,
    val isDirect: Boolean
)

enum class ApkSignatureStatus {
    MATCHES_INSTALLED,
    MATCHES_OFFICIAL_RELEASE_BUT_DIFFERS_FROM_INSTALLED,
    UNTRUSTED_MISMATCH
}

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val checkedSource: String
    ) : AppUpdateUiState

    data class Available(
        val release: ResolvedUpdateRelease,
        val userTriggered: Boolean
    ) : AppUpdateUiState

    data class Downloading(
        val release: ResolvedUpdateRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val activeRouteLabel: String
    ) : AppUpdateUiState

    data class Verifying(
        val release: ResolvedUpdateRelease
    ) : AppUpdateUiState

    data class ReadyToInstall(
        val release: ResolvedUpdateRelease,
        val apkFile: File,
        val sha256Verified: Boolean,
        val signatureStatus: ApkSignatureStatus
    ) : AppUpdateUiState

    data class Error(
        val message: String,
        val releasePageUrl: String? = null
    ) : AppUpdateUiState
}

/**
 * Pure Kotlin update manifest parser, ABI selector, SemVer comparator, and CN-friendly mirror resolver.
 * Kept Android-free so every edge case is verified by fast JVM unit tests.
 */
object UpdateReleaseParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Built-in fallback mirror prefixes for Mainland China users when manifest does not specify custom ones.
     * Manifest `mirrorPrefixes` take precedence so mirror lists can be rotated without shipping a new APK.
     */
    val DEFAULT_CN_MIRROR_PREFIXES: List<String> = listOf(
        "https://gh-proxy.org/",
        "https://ghfast.top/",
        "https://hk.gh-proxy.org/"
    )

    private val VERSION_CODE_MARKER_REGEX = Regex("""lumo:versionCode\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val CERT_MARKER_REGEX = Regex("""lumo:signingCertSha256\s*=\s*([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE)
    private val SHA256_LINE_REGEX = Regex("""^\s*([0-9a-fA-F]{64})\s+\*?([^\s]+\.apk)\s*$""")

    fun parseManifestJson(
        rawJson: String,
        supportedAbis: List<String>,
        currentVersionCode: Int,
        metadataSource: String
    ): ResolvedUpdateRelease? {
        val manifest = runCatching { json.decodeFromString<UpdateManifest>(rawJson) }.getOrNull() ?: return null
        if (manifest.versionName.isBlank() || manifest.assets.isEmpty()) return null
        val selected = selectBestAsset(manifest.assets, supportedAbis) ?: return null
        return ResolvedUpdateRelease(
            versionCode = manifest.versionCode,
            versionName = normalizeVersionName(manifest.versionName),
            tagName = manifest.tagName.ifBlank { "v${normalizeVersionName(manifest.versionName)}" },
            publishedAt = manifest.publishedAt,
            releaseUrl = manifest.releaseUrl,
            changelog = manifest.changelog.trim(),
            signingCertSha256 = manifest.signingCertSha256.trim().lowercase(),
            isCurrentVersionRecalled = currentVersionCode in manifest.recalledVersionCodes,
            selectedAsset = selected,
            mirrorPrefixes = manifest.mirrorPrefixes.mapNotNull(::normalizeMirrorPrefix).distinct(),
            metadataSource = metadataSource
        )
    }

    fun parseGitHubReleaseJson(
        rawJson: String,
        supportedAbis: List<String>,
        metadataSource: String = "GitHub API"
    ): ResolvedUpdateRelease? {
        val dto = runCatching { json.decodeFromString<GitHubReleaseDto>(rawJson) }.getOrNull() ?: return null
        if (dto.draft || dto.prerelease || dto.tagName.isBlank()) return null

        val shaMap = extractSha256Map(dto.body)
        val apkAssets = dto.assets
            .filter { it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank() }
            .map { asset ->
                UpdateApkAsset(
                    abi = inferAbiFromFileName(asset.name),
                    fileName = asset.name,
                    sizeBytes = asset.size,
                    sha256 = shaMap[asset.name.lowercase()].orEmpty(),
                    downloadUrl = asset.browserDownloadUrl
                )
            }

        val selected = selectBestAsset(apkAssets, supportedAbis) ?: return null
        val parsedVersionCode = VERSION_CODE_MARKER_REGEX.find(dto.body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val parsedCertSha = CERT_MARKER_REGEX.find(dto.body)?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
        val versionName = normalizeVersionName(dto.tagName)

        return ResolvedUpdateRelease(
            versionCode = parsedVersionCode,
            versionName = versionName,
            tagName = dto.tagName,
            publishedAt = dto.publishedAt,
            releaseUrl = dto.htmlUrl,
            changelog = cleanChangelogBody(dto.body),
            signingCertSha256 = parsedCertSha,
            isCurrentVersionRecalled = false,
            selectedAsset = selected,
            mirrorPrefixes = emptyList(),
            metadataSource = metadataSource
        )
    }

    fun isUpdateAvailable(
        remote: ResolvedUpdateRelease,
        currentVersionCode: Int,
        currentVersionName: String
    ): Boolean {
        if (remote.versionCode > 0 && currentVersionCode > 0) {
            if (remote.versionCode != currentVersionCode) {
                return remote.versionCode > currentVersionCode
            }
        }
        return compareSemVer(remote.versionName, currentVersionName) > 0
    }

    fun selectBestAsset(
        assets: List<UpdateApkAsset>,
        supportedAbis: List<String>
    ): UpdateApkAsset? {
        if (assets.isEmpty()) return null
        val normalizedMap = assets.associateBy { it.abi.lowercase() }
        for (abi in supportedAbis) {
            normalizedMap[abi.lowercase()]?.let { return it }
        }
        normalizedMap["universal"]?.let { return it }
        return assets.firstOrNull { it.fileName.contains("universal", ignoreCase = true) }
            ?: assets.firstOrNull()
    }

    fun inferAbiFromFileName(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.contains("arm64-v8a") || lower.contains("arm64") -> "arm64-v8a"
            lower.contains("armeabi-v7a") || lower.contains("armv7") -> "armeabi-v7a"
            lower.contains("x86_64") -> "x86_64"
            lower.contains("x86") -> "x86"
            else -> "universal"
        }
    }

    fun extractSha256Map(body: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        body.lineSequence().forEach { line ->
            val match = SHA256_LINE_REGEX.find(line) ?: return@forEach
            val hash = match.groupValues[1].lowercase()
            val fileName = match.groupValues[2].substringAfterLast('/').lowercase()
            map[fileName] = hash
        }
        return map
    }

    fun buildCandidateMetadataUrls(repoSlug: String, customMirrorPrefix: String = ""): List<Pair<String, String>> {
        val cleanSlug = repoSlug.trim().trim('/')
        if (!cleanSlug.contains('/')) return emptyList()
        val owner = cleanSlug.substringBefore('/')
        val repo = cleanSlug.substringAfter('/')
        val list = mutableListOf<Pair<String, String>>()

        // 1. Custom user mirror wrapping raw GitHub manifest if user explicitly configured one
        normalizeMirrorPrefix(customMirrorPrefix)?.let { prefix ->
            val rawManifestUrl = "https://raw.githubusercontent.com/$cleanSlug/gh-pages/update.json"
            list += "自定义代理清单" to "$prefix$rawManifestUrl"
        }

        // 2. Zero-rate-limit CDN endpoints (fast in Mainland China)
        list += "jsDelivr Fastly CDN" to "https://fastly.jsdelivr.net/gh/$cleanSlug@gh-pages/update.json"
        list += "jsDelivr Global CDN" to "https://cdn.jsdelivr.net/gh/$cleanSlug@gh-pages/update.json"

        // 3. Official GitHub Pages static manifest
        list += "GitHub Pages" to "https://$owner.github.io/$repo/update.json"

        // 4. Official GitHub REST API (ultimate authoritative fallback)
        list += "GitHub API" to "https://api.github.com/repos/$cleanSlug/releases/latest"

        return list.distinctBy { it.second }
    }

    fun buildCandidateDownloadRoutes(
        directUrl: String,
        routePreference: UpdateDownloadRoute,
        customMirrorPrefix: String,
        manifestMirrorPrefixes: List<String>
    ): List<CandidateDownloadRoute> {
        val cleanDirect = directUrl.trim()
        if (cleanDirect.isBlank()) return emptyList()

        val routes = mutableListOf<CandidateDownloadRoute>()
        val customNormalized = normalizeMirrorPrefix(customMirrorPrefix)

        when (routePreference) {
            UpdateDownloadRoute.DIRECT -> {
                routes += CandidateDownloadRoute("GitHub 官方直连", cleanDirect, isDirect = true)
            }

            UpdateDownloadRoute.CUSTOM -> {
                if (customNormalized != null) {
                    routes += CandidateDownloadRoute(
                        label = "自定义加速代理",
                        url = wrapMirrorUrl(customNormalized, cleanDirect),
                        isDirect = false
                    )
                }
                routes += CandidateDownloadRoute("GitHub 官方直连（兜底）", cleanDirect, isDirect = true)
            }

            UpdateDownloadRoute.AUTO -> {
                if (customNormalized != null) {
                    routes += CandidateDownloadRoute(
                        label = "自定义加速代理",
                        url = wrapMirrorUrl(customNormalized, cleanDirect),
                        isDirect = false
                    )
                }
                val mirrors = (manifestMirrorPrefixes + DEFAULT_CN_MIRROR_PREFIXES)
                    .mapNotNull(::normalizeMirrorPrefix)
                    .distinct()
                mirrors.forEachIndexed { idx, prefix ->
                    val host = prefix.removePrefix("https://").removePrefix("http://").substringBefore('/')
                    routes += CandidateDownloadRoute(
                        label = "国内加速节点 ${idx + 1} ($host)",
                        url = wrapMirrorUrl(prefix, cleanDirect),
                        isDirect = false
                    )
                }
                routes += CandidateDownloadRoute("GitHub 官方直连", cleanDirect, isDirect = true)
            }
        }

        return routes.distinctBy { it.url }
    }

    fun normalizeMirrorPrefix(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    private fun wrapMirrorUrl(normalizedPrefix: String, directUrl: String): String {
        if (directUrl.startsWith(normalizedPrefix, ignoreCase = true)) return directUrl
        return "$normalizedPrefix$directUrl"
    }

    fun normalizeVersionName(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-debug")
            .trim()
    }

    fun compareSemVer(a: String, b: String): Int {
        val cleanA = normalizeVersionName(a)
        val cleanB = normalizeVersionName(b)
        val coreA = cleanA.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val coreB = cleanB.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(coreA.size, coreB.size, 3)
        for (i in 0 until maxLen) {
            val va = coreA.getOrElse(i) { 0 }
            val vb = coreB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        val preA = cleanA.substringAfter('-', "")
        val preB = cleanB.substringAfter('-', "")
        return when {
            preA.isEmpty() && preB.isNotEmpty() -> 1
            preA.isNotEmpty() && preB.isEmpty() -> -1
            else -> preA.compareTo(preB)
        }
    }

    private fun cleanChangelogBody(body: String): String {
        return body.lines()
            .filterNot { it.trim().startsWith("<!--") && it.trim().endsWith("-->") }
            .joinToString("\n")
            .trim()
    }
}
