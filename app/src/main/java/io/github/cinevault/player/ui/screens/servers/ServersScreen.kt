package io.github.cinevault.player.ui.screens.servers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cinevault.player.data.local.MediaSourceEntity
import io.github.cinevault.player.data.model.SourceConfig
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.ui.components.FloatingTopBar
import io.github.cinevault.player.ui.components.GlassCircleButton
import io.github.cinevault.player.ui.components.GlassPillButton
import io.github.cinevault.player.ui.components.GroupedCard
import io.github.cinevault.player.ui.components.GroupedFormInputRow
import io.github.cinevault.player.ui.components.GroupedHairline
import io.github.cinevault.player.ui.components.GroupedSectionHeader
import io.github.cinevault.player.ui.components.SegmentedPillBar
import io.github.cinevault.player.ui.components.StorageVisualBadge
import io.github.cinevault.player.ui.components.StorageVisualKind
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import kotlinx.coroutines.launch

private enum class ServerPreset(
    val displayName: String,
    val subtitle: String,
    val sourceType: SourceType,
    val visual: StorageVisualKind,
    val defaultUrlHint: String
) {
    JELLYFIN("Jellyfin", "开源私人媒体服务器", SourceType.JELLYFIN, StorageVisualKind.JELLYFIN, "http://192.168.1.10:8096"),
    EMBY("Emby", "经典私人影视媒体服务器", SourceType.EMBY, StorageVisualKind.EMBY, "http://192.168.1.10:8096"),
    FNOS("飞牛私有云 (fnOS)", "通过 Emby 兼容接口直连飞牛影视", SourceType.EMBY, StorageVisualKind.FNOS, "http://192.168.1.10:8096"),
    OPENLIST_MEDIA("NAS / OpenList 影视库", "通过标准 WebDAV 协议直连刮削", SourceType.WEBDAV, StorageVisualKind.OPENLIST, "http://192.168.1.10:5244/dav")
}

private sealed interface ServerSubPage {
    data object Root : ServerSubPage
    data class AddForm(val preset: ServerPreset) : ServerSubPage
}

@Composable
fun ServersScreen(
    isTablet: Boolean,
    sources: List<MediaSourceEntity>,
    bottomContentPadding: Dp,
    onAddServer: (name: String, type: SourceType, config: SourceConfig) -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onSyncServer: (MediaSourceEntity) -> Unit,
    onSyncAllServers: () -> Unit,
    onDeleteServer: (MediaSourceEntity) -> Unit,
    onJumpToLibrary: () -> Unit,
    onSubPageStateChanged: (Boolean) -> Unit
) {
    val servers = remember(sources) {
        sources.filter { SourceType.fromString(it.type).isMediaServer }
    }
    var subPage by remember { mutableStateOf<ServerSubPage>(ServerSubPage.Root) }
    var showAddCardOverlay by remember { mutableStateOf(false) }

    LaunchedEffect(subPage) {
        onSubPageStateChanged(subPage != ServerSubPage.Root)
    }

    BackHandler(enabled = subPage != ServerSubPage.Root) {
        subPage = ServerSubPage.Root
    }

    when (val page = subPage) {
        is ServerSubPage.AddForm -> {
            AddServerFormScreen(
                preset = page.preset,
                onBack = { subPage = ServerSubPage.Root },
                onTestConnection = onTestConnection,
                onSave = { name, type, cfg ->
                    onAddServer(name, type, cfg)
                    subPage = ServerSubPage.Root
                    showAddCardOverlay = false
                }
            )
        }

        ServerSubPage.Root -> {
            val ext = LocalCineVaultColors.current
            var menuExpanded by remember { mutableStateOf(false) }

            Column(modifier = Modifier.fillMaxSize()) {
                FloatingTopBar(
                    title = "影视服务器",
                    leading = {
                        GlassCircleButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = "添加影视服务器",
                            onClick = { showAddCardOverlay = !showAddCardOverlay }
                        )
                    },
                    trailing = {
                        Box {
                            GlassCircleButton(
                                icon = Icons.Rounded.MoreHoriz,
                                contentDescription = "更多",
                                onClick = { menuExpanded = true }
                            )
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("全部重新同步") },
                                    onClick = { menuExpanded = false; onSyncAllServers() }
                                )
                                DropdownMenuItem(
                                    text = { Text("添加 Jellyfin / Emby") },
                                    onClick = { menuExpanded = false; showAddCardOverlay = true }
                                )
                            }
                        }
                    }
                )

                if (servers.isEmpty() || showAddCardOverlay) {
                    // Centered floating glass card with soft aurora glow (directly inspired by IMG_2378)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                            .padding(bottom = bottomContentPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            // Soft mint-blue atmospheric halo behind the floating card
                            Canvas(modifier = Modifier.matchParentSize()) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(ext.glowMint, ext.glowBlue, Color.Transparent),
                                        radius = size.minDimension * 0.72f
                                    )
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .shadow(
                                        elevation = if (ext.isDark) 8.dp else 18.dp,
                                        shape = RoundedCornerShape(28.dp),
                                        ambientColor = Color.Black.copy(alpha = 0.08f),
                                        spotColor = Color.Black.copy(alpha = 0.08f)
                                    ),
                                shape = RoundedCornerShape(28.dp),
                                color = ext.pillGlass,
                                border = androidx.compose.foundation.BorderStroke(0.8.dp, ext.pillBorder)
                            ) {
                                Column(modifier = Modifier.padding(vertical = 18.dp, horizontal = 10.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "添加影视服务器",
                                            color = ext.textSecondary,
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (servers.isNotEmpty()) {
                                            Text(
                                                text = "返回列表",
                                                color = ext.accent,
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.clickable { showAddCardOverlay = false }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    ServerPreset.entries.forEach { preset ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { subPage = ServerSubPage.AddForm(preset) }
                                                .padding(horizontal = 14.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            StorageVisualBadge(kind = preset.visual, size = 34.dp)
                                            Spacer(Modifier.width(14.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = preset.displayName,
                                                    color = ext.textPrimary,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = preset.subtitle,
                                                    color = ext.textSecondary,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = if (isTablet) 760.dp else 680.dp)
                            .align(Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomContentPadding + 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item { GroupedSectionHeader("已连接服务器 (${servers.size})") }
                        item {
                            GroupedCard {
                                servers.forEachIndexed { idx, srv ->
                                    val st = SourceType.fromString(srv.type)
                                    val kind = if (st == SourceType.JELLYFIN) StorageVisualKind.JELLYFIN else StorageVisualKind.EMBY
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(onClick = onJumpToLibrary)
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StorageVisualBadge(kind = kind, size = 36.dp)
                                        Spacer(Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(srv.name, color = ext.textPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${st.label} · 已同步 ${srv.itemCount} 个媒体条目", color = ext.textSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                        IconButton(onClick = { onSyncServer(srv) }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "同步", tint = ext.accent)
                                        }
                                        IconButton(onClick = { onDeleteServer(srv) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f))
                                        }
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = ext.textSecondary.copy(alpha = 0.45f))
                                    }
                                    if (idx < servers.lastIndex) GroupedHairline(startIndent = 66.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddServerFormScreen(
    preset: ServerPreset,
    onBack: () -> Unit,
    onTestConnection: suspend (SourceType, SourceConfig) -> Result<String>,
    onSave: (String, SourceType, SourceConfig) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    var authModeIndex by remember { mutableStateOf(0) } // 0 = 账号密码, 1 = API Key
    var name by remember { mutableStateOf(preset.displayName) }
    var baseUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }

    var testing by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun buildConfig(): SourceConfig = SourceConfig(
        baseUrl = baseUrl.trim(),
        username = if (authModeIndex == 0) username.trim() else "",
        password = if (authModeIndex == 0) password else "",
        apiKey = if (authModeIndex == 1) apiKey.trim() else "",
        userId = if (authModeIndex == 1) userId.trim() else "",
        presetTag = preset.name
    )

    val canSave = baseUrl.isNotBlank() && (
        preset.sourceType == SourceType.WEBDAV ||
            (authModeIndex == 0 && username.isNotBlank()) ||
            (authModeIndex == 1 && apiKey.isNotBlank() && userId.isNotBlank())
        )

    Column(modifier = Modifier.fillMaxSize()) {
        FloatingTopBar(
            title = "连接 ${preset.displayName}",
            leading = { GlassCircleButton(icon = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", onClick = onBack) },
            trailing = {
                GlassPillButton(
                    text = "连接",
                    accentText = canSave,
                    onClick = {
                        if (canSave) {
                            onSave(name.trim().ifBlank { preset.displayName }, preset.sourceType, buildConfig())
                        }
                    }
                )
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { GroupedSectionHeader("服务器地址") }
            item {
                GroupedCard {
                    GroupedFormInputRow(label = "名称", value = name, onValueChange = { name = it }, placeholder = preset.displayName)
                    GroupedHairline()
                    GroupedFormInputRow(label = "服务器地址", value = baseUrl, onValueChange = { baseUrl = it }, placeholder = preset.defaultUrlHint)
                }
            }

            if (preset.sourceType != SourceType.WEBDAV) {
                item {
                    SegmentedPillBar(
                        options = listOf("用户名密码登录", "API Key 直连"),
                        selectedIndex = authModeIndex,
                        onSelect = { authModeIndex = it }
                    )
                }
            }

            item { GroupedSectionHeader("身份凭证") }
            item {
                GroupedCard {
                    if (authModeIndex == 0 || preset.sourceType == SourceType.WEBDAV) {
                        GroupedFormInputRow(label = "用户名", value = username, onValueChange = { username = it }, placeholder = "输入服务器用户名")
                        GroupedHairline()
                        GroupedFormInputRow(label = "密码", value = password, onValueChange = { password = it }, placeholder = "输入密码", isPassword = true)
                    } else {
                        GroupedFormInputRow(label = "API Key", value = apiKey, onValueChange = { apiKey = it }, placeholder = "服务端生成的 API Key")
                        GroupedHairline()
                        GroupedFormInputRow(label = "User ID", value = userId, onValueChange = { userId = it }, placeholder = "对应用户的 32 位 UserId")
                    }
                }
            }

            item {
                Surface(
                    onClick = {
                        if (!testing && canSave) {
                            scope.launch {
                                testing = true
                                testMessage = null
                                val res = onTestConnection(preset.sourceType, buildConfig())
                                testSuccess = res.isSuccess
                                testMessage = res.fold(onSuccess = { it }, onFailure = { it.message ?: "连接失败" })
                                testing = false
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = ext.card,
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (testing) "正在验证登录…" else "测试连接",
                            color = if (canSave) ext.accent else ext.textSecondary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (testMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (testSuccess == true) ext.accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = testMessage!!,
                            color = if (testSuccess == true) ext.accent else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}
