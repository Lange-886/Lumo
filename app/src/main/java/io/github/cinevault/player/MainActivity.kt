package io.github.cinevault.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.scraper.MediaScannerAndScraper
import io.github.cinevault.player.data.sync.BackupPreview
import io.github.cinevault.player.ui.CineVaultRoot
import io.github.cinevault.player.ui.theme.CineVaultTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as CineVaultApp).container }
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val pendingBackupPreview = MutableStateFlow<BackupPreview?>(null)

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val res = container.backupAndCacheManager.exportBackupToUri(uri)
                res.onSuccess { summary ->
                    Toast.makeText(
                        this@MainActivity,
                        "备份导出成功：设置 + ${summary.progressCount} 条观影记录 + ${summary.sourceCount} 个来源",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "备份导出失败：${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val res = container.backupAndCacheManager.inspectBackupUri(uri)
                res.onSuccess { preview ->
                    pendingBackupPreview.value = preview
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "无法读取备份：${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private val safTreePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            lifecycleScope.launch {
                val folderName = withContext(Dispatchers.IO) { resolveSafTreeDisplayName(uri) }
                val uriStr = uri.toString()
                val existing = withContext(Dispatchers.IO) {
                    container.database.sourceDao().getAll().firstOrNull { src ->
                        src.type == SourceType.LOCAL_SAF.name &&
                            runCatching { json.decodeFromString<SourceConfig>(src.configJson).treeUri }
                                .getOrNull() == uriStr
                    }
                }
                val source = (existing ?: MediaSourceEntity(
                    id = UUID.randomUUID().toString(),
                    name = folderName,
                    type = SourceType.LOCAL_SAF.name,
                    configJson = json.encodeToString(SourceConfig(treeUri = uriStr)),
                    enabled = true
                )).copy(
                    name = folderName,
                    configJson = json.encodeToString(SourceConfig(treeUri = uriStr)),
                    enabled = true
                )
                withContext(Dispatchers.IO) {
                    container.database.sourceDao().upsert(source)
                }
                Toast.makeText(this@MainActivity, "已挂载「$folderName」，正在扫描…", Toast.LENGTH_SHORT).show()
                container.scannerAndScraper.launchScanSource(source)
            }
        }
    }

    private val multiVideoFilePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            lifecycleScope.launch {
                val source = withContext(Dispatchers.IO) {
                    val existing = container.database.sourceDao().getById(LOCAL_FILES_SOURCE_ID)
                    val existingUris = existing?.let {
                        runCatching { json.decodeFromString<SourceConfig>(it.configJson).fileUris }.getOrDefault(emptyList())
                    }.orEmpty()
                    val merged = (existingUris + uris.map { it.toString() }).distinct()
                    MediaSourceEntity(
                        id = LOCAL_FILES_SOURCE_ID,
                        name = "已导入本地视频",
                        type = SourceType.LOCAL_FILES.name,
                        configJson = json.encodeToString(SourceConfig(fileUris = merged)),
                        enabled = true
                    ).also { container.database.sourceDao().upsert(it) }
                }
                Toast.makeText(this@MainActivity, "已导入 ${uris.size} 个本地视频，正在入库…", Toast.LENGTH_SHORT).show()
                container.scannerAndScraper.launchScanSource(source)
            }
        }
    }

    private val videoPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            addAndScanMediaStore()
        } else {
            Toast.makeText(this, "未授予相册视频权限，可使用「本地目录」或「选择本地视频文件」导入", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Auto-migrate / deep-clean on v2.2.0 upgrade (cleans 4KB ._ files, BDRip extras, duplicate sources & upgrades posters)
        if (savedInstanceState == null) {
            lifecycleScope.launch(Dispatchers.IO) {
                if (!container.scannerAndScraper.scanStatus.value.isScanning) {
                    val migPrefs = getSharedPreferences("lumo_migrations", MODE_PRIVATE)
                    val migratedV22 = migPrefs.getBoolean("migrated_clean_poster_v2_2", false)
                    val migratedV23 = migPrefs.getBoolean("migrated_vidhub_ui_v2_3", false)
                    val migratedV25 = migPrefs.getBoolean("migrated_multiversion_movies_v2_5", false)
                    val allSources = container.database.sourceDao().getAll().filter { it.enabled }
                    if (!migratedV22 && allSources.isNotEmpty()) {
                        migPrefs.edit()
                            .putBoolean("migrated_clean_poster_v2_2", true)
                            .putBoolean("migrated_vidhub_ui_v2_3", true)
                            .putBoolean("migrated_multiversion_movies_v2_5", true)
                            .apply()
                        container.scannerAndScraper.launchDeepRebuildAllSources()
                    } else if (!migratedV23 && allSources.isNotEmpty()) {
                        migPrefs.edit()
                            .putBoolean("migrated_clean_poster_v2_2", true)
                            .putBoolean("migrated_vidhub_ui_v2_3", true)
                            .putBoolean("migrated_multiversion_movies_v2_5", true)
                            .apply()
                        container.scannerAndScraper.consolidateDuplicateMovieItems()
                        container.scannerAndScraper.launchRefreshPosters(forceAll = false)
                    } else {
                        if (!migratedV25) {
                            migPrefs.edit().putBoolean("migrated_multiversion_movies_v2_5", true).apply()
                            container.scannerAndScraper.consolidateDuplicateMovieItems()
                        }
                        migPrefs.edit()
                            .putBoolean("migrated_clean_poster_v2_2", true)
                            .putBoolean("migrated_vidhub_ui_v2_3", true)
                            .apply()
                        val pendingLocal = allSources.firstOrNull { src ->
                            src.lastScanTime == 0L &&
                                SourceType.fromString(src.type) in setOf(
                                    SourceType.LOCAL_SAF,
                                    SourceType.LOCAL_FILES,
                                    SourceType.LOCAL_MEDIASTORE
                                )
                        }
                        if (pendingLocal != null) {
                            container.scannerAndScraper.launchScanSource(pendingLocal)
                        }
                    }
                    // Silently archive any existing remote posters into the permanent title-keyed PosterVault
                    runCatching { container.posterVault.archiveExistingLibraryItems(container.database) }
                }
            }
        }

        setContent {
            val settings by container.settingsStore.settings.collectAsState()
            val useDark = when (settings.darkThemeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> isSystemInDarkTheme()
            }

            var detailLightTopOverride by remember { mutableStateOf<Boolean?>(null) }
            val effectiveDarkStatusIcons = when (detailLightTopOverride) {
                true -> true
                false -> false
                null -> !useDark
            }

            LaunchedEffect(useDark, effectiveDarkStatusIcons) {
                val statusStyle = if (effectiveDarkStatusIcons) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                }
                val navStyle = if (useDark || detailLightTopOverride == false) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = statusStyle,
                    navigationBarStyle = navStyle
                )
            }

            val backupPreview by pendingBackupPreview.collectAsState()

            CineVaultTheme(themeMode = settings.darkThemeMode, darkTheme = useDark) {
                CineVaultRoot(
                    container = container,
                    onRequestSafDirectory = { safTreePicker.launch(null) },
                    onRequestLocalVideoFiles = { multiVideoFilePicker.launch(arrayOf("video/*")) },
                    onRequestLocalVideoPermission = { requestVideoPermissionOrScan() },
                    onRequestExportBackup = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        exportBackupLauncher.launch("Lumo-Backup-$stamp.json")
                    },
                    onRequestImportBackup = {
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    pendingBackupPreview = backupPreview,
                    onConfirmRestoreBackup = { preview ->
                        pendingBackupPreview.value = null
                        lifecycleScope.launch {
                            val res = container.backupAndCacheManager.restoreFromBackupJson(preview.rawJson)
                            res.onSuccess { summary ->
                                Toast.makeText(
                                    this@MainActivity,
                                    "恢复成功：设置已还原，已合并 ${summary.progressCount} 条观影记录与 ${summary.preferenceCount} 条偏好",
                                    Toast.LENGTH_LONG
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(this@MainActivity, "恢复失败：${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onDismissRestoreBackup = { pendingBackupPreview.value = null },
                    onDetailLightStatusBarChanged = { detailLightTopOverride = it }
                )
            }
        }
    }

    private fun resolveSafTreeDisplayName(treeUri: Uri): String {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val providerDisplayName = runCatching {
            val docUri = if (treeDocId != null) {
                DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            } else {
                treeUri
            }
            contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }
        }.getOrNull()
        return MediaScannerAndScraper.formatSafTreeDisplayName(treeDocId, providerDisplayName)
    }

    private fun requestVideoPermissionOrScan() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            addAndScanMediaStore()
        } else {
            videoPermissionLauncher.launch(perm)
        }
    }

    private fun addAndScanMediaStore() {
        lifecycleScope.launch {
            val source = withContext(Dispatchers.IO) {
                val existing = container.database.sourceDao().getAll()
                    .firstOrNull { it.type == SourceType.LOCAL_MEDIASTORE.name }
                (existing ?: MediaSourceEntity(
                    id = "source_local_mediastore",
                    name = "本机相册 / 视频库",
                    type = SourceType.LOCAL_MEDIASTORE.name,
                    configJson = json.encodeToString(SourceConfig()),
                    enabled = true
                )).also { container.database.sourceDao().upsert(it) }
            }
            Toast.makeText(this@MainActivity, "正在扫描本机视频库…", Toast.LENGTH_SHORT).show()
            container.scannerAndScraper.launchScanSource(source)
        }
    }

    companion object {
        private const val LOCAL_FILES_SOURCE_ID = "source_local_picked_files"
    }
}
