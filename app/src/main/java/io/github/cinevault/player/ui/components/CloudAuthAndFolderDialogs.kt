package io.github.cinevault.player.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.cinevault.player.data.model.SourceType
import io.github.cinevault.player.data.vfs.AliyunDriveVfsProvider
import io.github.cinevault.player.data.vfs.QuarkCloudVfsProvider
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

data class CloudLoginResult(
    val cookie: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val defaultDriveId: String = "",
    val resourceDriveId: String = "",
    val userAgent: String = "",
    val nickName: String = ""
)

data class CloudFolderEntry(
    val id: String,
    val name: String,
    val path: String
)

private const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

internal fun mergeRawCookieStrings(vararg rawCookies: String?): String {
    val merged = LinkedHashMap<String, String>()
    for (raw in rawCookies) {
        if (raw.isNullOrBlank()) continue
        for (segment in raw.split(';')) {
            val trimmed = segment.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val key = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty() && !value.equals("deleted", ignoreCase = true)) {
                    merged[key] = value
                }
            }
        }
    }
    return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

internal fun parseCookieMap(cookieHeader: String): Map<String, String> {
    if (cookieHeader.isBlank()) return emptyMap()
    val map = LinkedHashMap<String, String>()
    for (segment in cookieHeader.split(';')) {
        val trimmed = segment.trim()
        val eq = trimmed.indexOf('=')
        if (eq > 0) {
            val k = trimmed.substring(0, eq).trim()
            val v = trimmed.substring(eq + 1).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                map[k] = v
            }
        }
    }
    return map
}

internal fun hasQuarkAuthCookie(cookieHeader: String): Boolean {
    val map = parseCookieMap(cookieHeader)
    return !map["__puus"].isNullOrBlank() || !map["pus"].isNullOrBlank()
}

internal fun has115AuthCookie(cookieHeader: String): Boolean {
    val map = parseCookieMap(cookieHeader)
    return !map["UID"].isNullOrBlank() && !map["CID"].isNullOrBlank() && !map["SEID"].isNullOrBlank()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CloudWebLoginDialog(
    sourceType: SourceType,
    onDismiss: () -> Unit,
    onLoginSuccess: (CloudLoginResult) -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    val dialogTitle = when (sourceType) {
        SourceType.QUARK -> "夸克网盘内置登录"
        SourceType.PAN115 -> "115网盘内置登录"
        SourceType.ALIYUN -> "阿里云盘内置登录"
        else -> "${sourceType.label}登录"
    }
    val entryUrl = when (sourceType) {
        SourceType.QUARK -> "https://pan.quark.cn/"
        SourceType.PAN115 -> "https://115.com/"
        SourceType.ALIYUN -> "https://www.alipan.com/drive/file/all"
        else -> "https://pan.quark.cn/"
    }

    var desktopMode by remember { mutableStateOf(true) }
    var pageLoading by remember { mutableStateOf(true) }
    var statusHint by remember {
        mutableStateOf(
            when (sourceType) {
                SourceType.QUARK -> "支持夸克 App 扫码或手机号短信登录，登录成功后将自动提取凭证"
                SourceType.PAN115 -> "支持 115 App 扫码或账号登录，登录成功后将自动提取凭证"
                SourceType.ALIYUN -> "支持阿里云盘 App 扫码或短信登录，登录后自动提取 Token（零手动复制）"
                else -> "完成网页登录后将自动识别"
            }
        )
    }
    var detectedResult by remember { mutableStateOf<CloudLoginResult?>(null) }
    var completedOnce by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val activeUa = if (desktopMode) QuarkCloudVfsProvider.DEFAULT_DESKTOP_UA else MOBILE_CHROME_UA

    suspend fun inspectCurrentAuth(wv: WebView?): CloudLoginResult? {
        val cookieManager = CookieManager.getInstance()
        val ua = wv?.settings?.userAgentString?.takeIf { it.isNotBlank() } ?: activeUa
        return when (sourceType) {
            SourceType.QUARK -> {
                val merged = mergeRawCookieStrings(
                    cookieManager.getCookie("https://pan.quark.cn"),
                    cookieManager.getCookie("https://drive-pc.quark.cn"),
                    cookieManager.getCookie("https://drive.quark.cn")
                )
                if (hasQuarkAuthCookie(merged)) {
                    CloudLoginResult(cookie = merged, userAgent = ua)
                } else {
                    null
                }
            }

            SourceType.PAN115 -> {
                val merged = mergeRawCookieStrings(
                    cookieManager.getCookie("https://115.com"),
                    cookieManager.getCookie("https://webapi.115.com"),
                    cookieManager.getCookie("https://passportapi.115.com")
                )
                if (has115AuthCookie(merged)) {
                    CloudLoginResult(cookie = merged, userAgent = ua)
                } else {
                    null
                }
            }

            SourceType.ALIYUN -> {
                val targetWv = wv ?: return null
                val rawToken = evalJsSuspend(
                    targetWv,
                    "(function(){try{return window.localStorage.getItem('token')||'';}catch(e){return '';}})()"
                )
                val extracted = AliyunDriveVfsProvider.extractTokenFromLocalStorage(rawToken)
                if (extracted != null) {
                    CloudLoginResult(
                        accessToken = extracted.accessToken,
                        refreshToken = extracted.refreshToken,
                        defaultDriveId = extracted.defaultDriveId,
                        resourceDriveId = extracted.resourceDriveId,
                        userAgent = ua,
                        nickName = extracted.nickName
                    )
                } else {
                    null
                }
            }

            else -> null
        }
    }

    fun finalizeLogin(result: CloudLoginResult) {
        if (completedOnce) return
        completedOnce = true
        runCatching { CookieManager.getInstance().flush() }
        onLoginSuccess(result)
    }

    LaunchedEffect(webViewRef, sourceType, desktopMode) {
        while (!completedOnce) {
            delay(900L)
            val wv = webViewRef ?: continue
            val res = runCatching { inspectCurrentAuth(wv) }.getOrNull()
            if (res != null) {
                detectedResult = res
                delay(300L)
                finalizeLogin(res)
                break
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                CookieManager.getInstance().flush()
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 720.dp)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(20.dp),
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LumoCircleIconButton(onClick = onDismiss, size = 34.dp) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = ext.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = dialogTitle,
                        color = ext.textPrimary,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    LumoInlineSegmentedPill(
                        options = listOf("桌面扫码", "触屏登录"),
                        selectedIndex = if (desktopMode) 0 else 1,
                        onSelect = { idx ->
                            val nextDesktop = idx == 0
                            if (nextDesktop != desktopMode) {
                                desktopMode = nextDesktop
                                webViewRef?.let { wv ->
                                    wv.settings.userAgentString =
                                        if (nextDesktop) QuarkCloudVfsProvider.DEFAULT_DESKTOP_UA else MOBILE_CHROME_UA
                                    wv.settings.useWideViewPort = true
                                    wv.settings.loadWithOverviewMode = nextDesktop
                                    wv.loadUrl(entryUrl)
                                }
                            }
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    LumoCircleIconButton(
                        onClick = { webViewRef?.reload() },
                        size = 34.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新页面",
                            tint = ext.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (pageLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = ext.accent,
                        trackColor = ext.hairline
                    )
                } else {
                    HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)
                }

                // Auto-detected banner if ready
                val ready = detectedResult
                if (ready != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ext.tintedBg)
                            .clickable { finalizeLogin(ready) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = ext.iconAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "检测到已登录，立即完成",
                            color = ext.iconAccent,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        LumoPrimaryCapsuleButton(
                            text = "立即完成",
                            onClick = { finalizeLogin(ready) },
                            horizontalPadding = 14.dp,
                            verticalPadding = 6.dp
                        )
                    }
                }

                // Embedded WebView
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                val cookieManager = CookieManager.getInstance()
                                cookieManager.setAcceptCookie(true)
                                cookieManager.setAcceptThirdPartyCookies(this, true)

                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    userAgentString = activeUa
                                    useWideViewPort = true
                                    loadWithOverviewMode = desktopMode
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                        // Prevent custom app jump schemes (quark://, alipan://, an115://) from showing ERR_UNKNOWN_URL_SCHEME
                                        if (scheme != "http" && scheme != "https") {
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        pageLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        pageLoading = false
                                        scope.launch {
                                            val found = runCatching { inspectCurrentAuth(view) }.getOrNull()
                                            if (found != null) {
                                                detectedResult = found
                                                finalizeLogin(found)
                                            }
                                        }
                                    }
                                }

                                webViewRef = this
                                loadUrl(entryUrl)
                            }
                        }
                    )
                }

                HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)

                // Bottom Action Bar (Status Hint + Switch Account + Manual Complete Button)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.sidebar)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = statusHint,
                        color = ext.textSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = {
                            webViewRef?.let { wv ->
                                CookieManager.getInstance().removeAllCookies {
                                    CookieManager.getInstance().flush()
                                    wv.evaluateJavascript("try{window.localStorage.clear();window.sessionStorage.clear();}catch(e){}", null)
                                    detectedResult = null
                                    statusHint = "已清除旧会话，请重新扫码或输入账号登录"
                                    wv.loadUrl(entryUrl)
                                }
                            }
                        },
                        shape = CircleShape,
                        color = ext.pillTrack,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Text(
                            text = "切换账号",
                            color = ext.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    LumoPrimaryCapsuleButton(
                        text = "我已完成登录",
                        onClick = {
                            scope.launch {
                                val res = runCatching { inspectCurrentAuth(webViewRef) }.getOrNull()
                                if (res != null) {
                                    finalizeLogin(res)
                                } else {
                                    statusHint = "尚未检测到有效登录凭证，请确认页面已进入网盘文件列表后再试"
                                }
                            }
                        },
                        horizontalPadding = 15.dp,
                        verticalPadding = 8.dp
                    )
                }
            }
        }
    }
}

private suspend fun evalJsSuspend(webView: WebView, script: String): String =
    suspendCancellableCoroutine { cont ->
        webView.post {
            webView.evaluateJavascript(script) { result ->
                if (cont.isActive) {
                    cont.resume(result.orEmpty())
                }
            }
        }
    }

@Composable
fun CloudFolderPickerDialog(
    title: String,
    rootFolderId: String,
    rootDisplayName: String = "网盘根目录",
    listFolders: suspend (folderId: String, path: String) -> Result<List<CloudFolderEntry>>,
    onSelectFolder: (folderId: String, path: String, displayName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    val folderStack = remember(rootFolderId) {
        mutableStateListOf(
            CloudFolderEntry(id = rootFolderId, name = rootDisplayName, path = "/")
        )
    }
    val currentFolder = folderStack.last()

    var subfolders by remember { mutableStateOf<List<CloudFolderEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadCurrentFolder(entry: CloudFolderEntry) {
        scope.launch {
            loading = true
            errorMsg = null
            listFolders(entry.id, entry.path)
                .onSuccess { list ->
                    subfolders = list
                }
                .onFailure { ex ->
                    errorMsg = ex.message ?: "读取文件夹列表失败"
                }
            loading = false
        }
    }

    LaunchedEffect(currentFolder.id, currentFolder.path) {
        loadCurrentFolder(currentFolder)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .fillMaxHeight(0.82f),
            shape = RoundedCornerShape(20.dp),
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = ext.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        val breadcrumb = folderStack.joinToString(" / ") { it.name }
                        Text(
                            text = breadcrumb,
                            color = ext.iconAccent,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LumoCircleIconButton(onClick = onDismiss, size = 34.dp) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = ext.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)

                // Dedicated Media Folder Tip Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.tintedBg.copy(alpha = 0.65f))
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "提示：强烈建议点进专门存放影视的子目录（如 /影视/4K电影）再挂载，速度更快且避免全盘扫描触发网盘风控。",
                        color = ext.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)

                // Folder List Content
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = ext.accent, modifier = Modifier.size(32.dp))
                                Text("正在读取网盘目录…", color = ext.textSecondary, fontSize = 13.sp)
                            }
                        }

                        errorMsg != null -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "目录读取失败",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = errorMsg.orEmpty(),
                                    color = ext.textSecondary,
                                    fontSize = 12.5.sp
                                )
                                GlassPillButton(
                                    text = "重试",
                                    accentText = true,
                                    onClick = { loadCurrentFolder(currentFolder) }
                                )
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                if (folderStack.size > 1) {
                                    item(key = "__up__") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    if (folderStack.size > 1) {
                                                        folderStack.removeAt(folderStack.lastIndex)
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                                contentDescription = null,
                                                tint = ext.iconAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = "返回上一级",
                                                color = ext.textPrimary,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        GroupedHairline(startIndent = 12.dp)
                                    }
                                }

                                if (subfolders.isEmpty()) {
                                    item(key = "__empty__") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 36.dp, horizontal = 16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "当前目录下没有子文件夹，可直接点击下方「选择此目录挂载」",
                                                color = ext.textSecondary,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                } else {
                                    itemsIndexed(subfolders, key = { _, item -> "${item.id}:${item.path}" }) { idx, folder ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    folderStack.add(folder)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Folder,
                                                contentDescription = null,
                                                tint = ext.iconAccent,
                                                modifier = Modifier.size(21.dp)
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = folder.name,
                                                color = ext.textPrimary,
                                                fontSize = 14.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = ext.textSecondary.copy(alpha = 0.65f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        if (idx < subfolders.lastIndex) {
                                            GroupedHairline(startIndent = 12.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.8.dp, color = ext.hairline)

                // Footer Mount Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.sidebar)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "当前目录",
                            color = ext.textSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = currentFolder.path,
                            color = ext.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LumoPrimaryCapsuleButton(
                        text = "选择此目录挂载",
                        enabled = !loading && errorMsg == null,
                        onClick = {
                            onSelectFolder(currentFolder.id, currentFolder.path, currentFolder.name)
                        }
                    )
                }
            }
        }
    }
}
