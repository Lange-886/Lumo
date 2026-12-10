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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

data class CloudFolderListing(
    val folders: List<CloudFolderEntry>,
    val videoCount: Int = 0,
    val otherFileCount: Int = 0
)

private const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private const val UNLOCK_VIEWPORT_JS = """
(function(){
  try {
    var content = 'width=device-width, initial-scale=1.0, minimum-scale=0.2, maximum-scale=5.0, user-scalable=yes';
    var unlock = function() {
      var metas = document.querySelectorAll('meta[name="viewport"]');
      if (metas.length === 0) {
        var m = document.createElement('meta');
        m.name = 'viewport';
        m.content = content;
        (document.head || document.documentElement).appendChild(m);
      } else {
        for (var i = 0; i < metas.length; i++) {
          if (metas[i].getAttribute('content') !== content) {
            metas[i].setAttribute('content', content);
          }
        }
      }
      if (document.documentElement) {
        document.documentElement.style.touchAction = 'pan-x pan-y pinch-zoom';
        document.documentElement.style.overflowX = 'auto';
        document.documentElement.style.overflowY = 'auto';
      }
      if (document.body) {
        document.body.style.touchAction = 'pan-x pan-y pinch-zoom';
        document.body.style.overflowX = 'auto';
        document.body.style.overflowY = 'auto';
      }
    };
    unlock();
    if (!window.__lumoViewportHooked) {
      window.__lumoViewportHooked = true;
      var head = document.head || document.documentElement;
      if (head && window.MutationObserver) {
        new MutationObserver(function(){ unlock(); }).observe(head, { childList: true, subtree: true, attributes: true });
      }
      var onInteract = function(){ window.__lumoUserInteracted = true; };
      window.addEventListener('touchstart', onInteract, { passive: true, once: true });
      window.addEventListener('pointerdown', onInteract, { passive: true, once: true });
    }
  } catch (e) {}
  return 'ok';
})()
"""

internal fun buildFocusQrCardJs(sourceType: SourceType, autoOnly: Boolean): String {
    val providerKey = sourceType.name
    return """
    (function(){
      try {
        if (${if (autoOnly) "true" else "false"} && window.__lumoUserInteracted) return 'skip';
        if (document.documentElement) document.documentElement.style.zoom = '1';
        var vw = window.innerWidth || document.documentElement.clientWidth || 360;
        var selectors = [
          'iframe[src*="uop.quark.cn"]',
          'iframe[src*="passport"]',
          'iframe[src*="login"]',
          'iframe[src*="auth"]',
          '[class*="tang-pass-qrcode"]',
          '[class*="pass-login"]',
          '[class*="login-box"]',
          '[class*="loginBox"]',
          '[class*="login-card"]',
          '[class*="loginCard"]',
          '[class*="login-main"]',
          '[class*="qrcode-wrap"]',
          '[class*="qrcode-box"]',
          '[class*="qr-box"]',
          '[class*="scan-box"]',
          '[class*="qrcode"]',
          'canvas'
        ];
        var best = null;
        var bestScore = -1;
        for (var s = 0; s < selectors.length; s++) {
          var nodes = document.querySelectorAll(selectors[s]);
          for (var i = 0; i < nodes.length; i++) {
            var el = nodes[i];
            var r = el.getBoundingClientRect();
            if (r.width < 110 || r.height < 110 || r.width > 640 || r.height > 760) continue;
            if (r.bottom < -50) continue;
            var score = 100 - s * 4;
            if (r.width >= 240 && r.width <= 460 && r.height >= 260 && r.height <= 620) score += 35;
            if (r.top >= 0 && r.top < 500) score += 20;
            if (score > bestScore) { bestScore = score; best = el; }
          }
        }
        if (!best) {
          var all = document.querySelectorAll('div, section, form');
          for (var j = 0; j < all.length; j++) {
            var cand = all[j];
            var cr = cand.getBoundingClientRect();
            if (cr.width < 220 || cr.width > 480 || cr.height < 220 || cr.height > 620) continue;
            var txt = (cand.innerText || '');
            if (txt.indexOf('扫码登录') >= 0 || txt.indexOf('二维码') >= 0 || txt.indexOf('百度账号') >= 0) {
              best = cand;
              break;
            }
          }
        }
        if (best) {
          var rect = best.getBoundingClientRect();
          var targetZoom = Math.min(2.0, Math.max(0.95, (vw * 0.90) / Math.max(220, rect.width)));
          var pct = Math.round(targetZoom * 100);
          document.documentElement.style.zoom = (pct / 100).toFixed(2);
          setTimeout(function(){
            try {
              var r2 = best.getBoundingClientRect();
              var absLeft = r2.left + window.scrollX;
              var absTop = r2.top + window.scrollY;
              var dstX = Math.max(0, absLeft - (window.innerWidth - r2.width) / 2);
              var dstY = Math.max(0, absTop - 18);
              window.scrollTo(dstX, dstY);
            } catch (e) {}
          }, 50);
          return String(pct);
        }
        if ('$providerKey' === 'QUARK') {
          var sw = document.documentElement.scrollWidth || 1200;
          if (sw > vw + 120) {
            document.documentElement.style.zoom = '1.00';
            setTimeout(function(){
              var sw2 = document.documentElement.scrollWidth || 1200;
              window.scrollTo(Math.max(0, sw2 - window.innerWidth - 12), 48);
            }, 50);
            return '100';
          }
        }
        return '100';
      } catch (e) {
        return '100';
      }
    })()
    """.trimIndent()
}

internal fun buildSetZoomJs(zoomPercent: Int): String {
    val clamped = zoomPercent.coerceIn(30, 260)
    val factor = clamped / 100.0
    return """
    (function(){
      try {
        window.__lumoUserInteracted = true;
        var prevZoom = parseFloat(document.documentElement.style.zoom || '1') || 1;
        var centerRatioX = (window.scrollX + window.innerWidth / 2) / Math.max(1, document.documentElement.scrollWidth);
        var centerRatioY = (window.scrollY + window.innerHeight / 2) / Math.max(1, document.documentElement.scrollHeight);
        document.documentElement.style.zoom = '$factor';
        setTimeout(function(){
          try {
            var newSw = document.documentElement.scrollWidth;
            var newSh = document.documentElement.scrollHeight;
            var dstX = Math.max(0, centerRatioX * newSw - window.innerWidth / 2);
            var dstY = Math.max(0, centerRatioY * newSh - window.innerHeight / 2);
            if (prevZoom !== $factor) window.scrollTo(dstX, dstY);
          } catch (e) {}
        }, 40);
      } catch (e) {}
      return '$clamped';
    })()
    """.trimIndent()
}

internal fun buildOverviewZoomJs(): String = """
(function(){
  try {
    window.__lumoUserInteracted = true;
    document.documentElement.style.zoom = '1';
    var vw = window.innerWidth || 360;
    var sw = Math.max(vw, document.documentElement.scrollWidth || vw);
    var fitPct = Math.max(30, Math.min(100, Math.floor((vw / sw) * 100)));
    document.documentElement.style.zoom = (fitPct / 100).toFixed(2);
    window.scrollTo(0, 0);
    return String(fitPct);
  } catch (e) {
    return '100';
  }
})()
""".trimIndent()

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
    return !map["__puus"].isNullOrBlank() ||
        !map["__pus"].isNullOrBlank() ||
        !map["pus"].isNullOrBlank() ||
        (!map["__kps"].isNullOrBlank() && !map["__uid"].isNullOrBlank())
}

internal fun hasQuarkFullSessionCookie(cookieHeader: String): Boolean {
    val map = parseCookieMap(cookieHeader)
    return !map["__puus"].isNullOrBlank()
}

internal fun hasBaiduAuthCookie(cookieHeader: String): Boolean {
    val map = parseCookieMap(cookieHeader)
    return !map["BDUSS"].isNullOrBlank() || !map["BDUSS_BFESS"].isNullOrBlank()
}

internal fun hasBaiduFullSessionCookie(cookieHeader: String): Boolean {
    val map = parseCookieMap(cookieHeader)
    return hasBaiduAuthCookie(cookieHeader) && !map["STOKEN"].isNullOrBlank()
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
        SourceType.QUARK -> "夸克网盘登录"
        SourceType.BAIDU -> "百度网盘登录"
        SourceType.PAN115 -> "115网盘登录"
        SourceType.ALIYUN -> "阿里云盘登录"
        else -> "${sourceType.label}登录"
    }
    val entryUrl = when (sourceType) {
        SourceType.QUARK -> "https://pan.quark.cn/"
        SourceType.BAIDU -> "https://pan.baidu.com/disk/main"
        SourceType.PAN115 -> "https://115.com/"
        SourceType.ALIYUN -> "https://www.alipan.com/drive/file/all"
        else -> "https://pan.quark.cn/"
    }

    var desktopMode by remember { mutableStateOf(true) }
    var pageLoading by remember { mutableStateOf(true) }
    var zoomPercent by remember { mutableIntStateOf(100) }
    var statusHint by remember {
        mutableStateOf(
            when (sourceType) {
                SourceType.QUARK -> "已自动解锁缩放，可双指缩放或点上方「+ / 聚焦二维码」放大扫码"
                SourceType.BAIDU -> "支持百度网盘 App 扫码、短信或账号密码登录，登录后自动识别"
                SourceType.PAN115 -> "支持 115 App 扫码或账号登录，登录成功后将自动提取凭证"
                SourceType.ALIYUN -> "支持阿里云盘 App 扫码或短信登录，登录后自动提取 Token"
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
                    cookieManager.getCookie("https://quark.cn"),
                    cookieManager.getCookie("https://pan.quark.cn"),
                    cookieManager.getCookie("https://drive-pc.quark.cn"),
                    cookieManager.getCookie("https://drive-h.quark.cn"),
                    cookieManager.getCookie("https://drive-m.quark.cn"),
                    cookieManager.getCookie("https://drive.quark.cn"),
                    cookieManager.getCookie("https://uop.quark.cn")
                )
                if (hasQuarkAuthCookie(merged)) {
                    CloudLoginResult(cookie = merged, userAgent = ua)
                } else {
                    null
                }
            }

            SourceType.BAIDU -> {
                val merged = mergeRawCookieStrings(
                    cookieManager.getCookie("https://baidu.com"),
                    cookieManager.getCookie("https://passport.baidu.com"),
                    cookieManager.getCookie("https://pan.baidu.com"),
                    cookieManager.getCookie("https://pan.baidu.com/disk/main"),
                    cookieManager.getCookie("https://pcs.baidu.com"),
                    cookieManager.getCookie("https://d.pcs.baidu.com")
                )
                if (hasBaiduAuthCookie(merged)) {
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

    fun isFullSessionReady(result: CloudLoginResult): Boolean = when (sourceType) {
        SourceType.QUARK -> hasQuarkFullSessionCookie(result.cookie)
        SourceType.BAIDU -> hasBaiduFullSessionCookie(result.cookie)
        else -> true
    }

    fun parseZoomPctResult(raw: String, fallback: Int): Int {
        val cleaned = raw.trim().removeSurrounding("\"")
        return cleaned.toIntOrNull()?.coerceIn(30, 260) ?: fallback
    }

    fun unlockAndFocusQr(wv: WebView?, autoOnly: Boolean) {
        val target = wv ?: return
        scope.launch {
            runCatching { evalJsSuspend(target, UNLOCK_VIEWPORT_JS) }
            if (desktopMode || !autoOnly) {
                val res = runCatching {
                    evalJsSuspend(target, buildFocusQrCardJs(sourceType, autoOnly = autoOnly))
                }.getOrDefault("")
                if (!res.contains("skip")) {
                    zoomPercent = parseZoomPctResult(res, zoomPercent)
                }
            }
        }
    }

    fun applyZoomPercent(targetPct: Int) {
        val clamped = targetPct.coerceIn(30, 260)
        zoomPercent = clamped
        val target = webViewRef ?: return
        scope.launch {
            runCatching { evalJsSuspend(target, UNLOCK_VIEWPORT_JS) }
            runCatching { evalJsSuspend(target, buildSetZoomJs(clamped)) }
        }
    }

    fun applyOverviewFit() {
        val target = webViewRef ?: return
        scope.launch {
            runCatching { evalJsSuspend(target, UNLOCK_VIEWPORT_JS) }
            val res = runCatching { evalJsSuspend(target, buildOverviewZoomJs()) }.getOrDefault("")
            zoomPercent = parseZoomPctResult(res, 50)
        }
    }

    fun finalizeLogin(result: CloudLoginResult) {
        if (completedOnce) return
        completedOnce = true
        runCatching { CookieManager.getInstance().flush() }
        onLoginSuccess(result)
    }

    LaunchedEffect(webViewRef, sourceType, desktopMode) {
        var partialAuthTicks = 0
        while (!completedOnce) {
            delay(900L)
            val wv = webViewRef ?: continue
            val res = runCatching { inspectCurrentAuth(wv) }.getOrNull()
            if (res != null) {
                detectedResult = res
                if (isFullSessionReady(res) || partialAuthTicks >= 3) {
                    delay(260L)
                    // Re-read once more right before finalizing to include newest cookies
                    val freshest = runCatching { inspectCurrentAuth(wv) }.getOrNull() ?: res
                    finalizeLogin(freshest)
                    break
                } else {
                    partialAuthTicks++
                    statusHint = "已检测到登录状态，正在同步网盘会话（也可直接点击上方「立即完成」）…"
                }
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
                .widthIn(max = 760.dp)
                .fillMaxHeight(0.93f),
            shape = RoundedCornerShape(20.dp),
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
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
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = dialogTitle,
                        color = ext.textPrimary,
                        fontSize = 15.5.sp,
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
                                zoomPercent = 100
                                webViewRef?.let { wv ->
                                    wv.settings.userAgentString =
                                        if (nextDesktop) QuarkCloudVfsProvider.DEFAULT_DESKTOP_UA else MOBILE_CHROME_UA
                                    wv.settings.useWideViewPort = true
                                    wv.settings.loadWithOverviewMode = false
                                    wv.loadUrl(entryUrl)
                                }
                            }
                        }
                    )
                    Spacer(Modifier.width(6.dp))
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

                // Zoom & QR Focus Toolbar (solves viewport zoom locks & mouse/scrcpy zooming)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.sidebar)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactZoomChip(
                        onClick = { applyZoomPercent(zoomPercent - 20) },
                        description = "缩小页面"
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = null,
                            tint = ext.textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "${zoomPercent}%",
                        color = ext.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.widthIn(min = 38.dp)
                    )
                    CompactZoomChip(
                        onClick = { applyZoomPercent(zoomPercent + 25) },
                        description = "放大页面"
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = ext.textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = { unlockAndFocusQr(webViewRef, autoOnly = false) },
                        shape = CircleShape,
                        color = ext.tintedBg,
                        border = BorderStroke(1.dp, ext.accent.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = null,
                                tint = ext.iconAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "聚焦二维码",
                                color = ext.iconAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Surface(
                        onClick = { applyOverviewFit() },
                        shape = CircleShape,
                        color = ext.pillTrack,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FitScreen,
                                contentDescription = null,
                                tint = ext.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "全览",
                                color = ext.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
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
                                    loadWithOverviewMode = false
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    javaScriptCanOpenWindowsAutomatically = true
                                    setSupportMultipleWindows(false)
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                        // Prevent custom app jump schemes (quark://, baiduyun://, alipan://, an115://)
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
                                                if (isFullSessionReady(found)) {
                                                    finalizeLogin(found)
                                                    return@launch
                                                }
                                            }
                                            // Unlock viewport & auto-focus QR card on SPA login pages
                                            unlockAndFocusQr(view, autoOnly = true)
                                            delay(650L)
                                            if (!completedOnce && detectedResult == null) {
                                                unlockAndFocusQr(view, autoOnly = true)
                                            }
                                            delay(900L)
                                            if (!completedOnce && detectedResult == null) {
                                                unlockAndFocusQr(view, autoOnly = true)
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
                                    zoomPercent = 100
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

@Composable
private fun CompactZoomChip(
    onClick: () -> Unit,
    description: String,
    content: @Composable () -> Unit
) {
    val ext = LocalCineVaultColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = ext.pillTrack,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier
            .size(28.dp)
            .semantics { contentDescription = description }
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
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
    listFolders: suspend (folderId: String, path: String) -> Result<CloudFolderListing>,
    onSelectFolder: (folderId: String, path: String, displayName: String) -> Unit,
    onDismiss: () -> Unit,
    mountedFolderIds: Set<String> = emptySet(),
    mountedFolderPaths: Set<String> = emptySet(),
    confirmButtonText: String = "选择此目录挂载",
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val ext = LocalCineVaultColors.current
    val scope = rememberCoroutineScope()

    val folderStack = remember(rootFolderId) {
        mutableStateListOf(
            CloudFolderEntry(id = rootFolderId, name = rootDisplayName, path = "/")
        )
    }
    val currentFolder = folderStack.last()

    var listing by remember { mutableStateOf(CloudFolderListing(emptyList())) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun isAlreadyMounted(folder: CloudFolderEntry): Boolean {
        val normPath = folder.path.trim().ifBlank { "/" }
        val byPath = normPath in mountedFolderPaths
        val byId = folder.id.isNotBlank() && folder.id != "/" && folder.id in mountedFolderIds &&
            (normPath == "/" || mountedFolderPaths.isEmpty() || normPath in mountedFolderPaths || folder.id !in setOf("0", "root"))
        return byPath || byId
    }

    val currentAlreadyMounted = isAlreadyMounted(currentFolder)

    fun loadCurrentFolder(entry: CloudFolderEntry) {
        scope.launch {
            loading = true
            errorMsg = null
            listFolders(entry.id, entry.path)
                .onSuccess { res ->
                    listing = res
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
                .fillMaxHeight(0.84f),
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
                    if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                        Surface(
                            onClick = onSecondaryAction,
                            shape = CircleShape,
                            color = ext.pillTrack,
                            border = BorderStroke(1.dp, ext.cardBorder)
                        ) {
                            Text(
                                text = secondaryActionLabel,
                                color = ext.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    LumoCircleIconButton(
                        onClick = { loadCurrentFolder(currentFolder) },
                        size = 34.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新目录",
                            tint = ext.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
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
                    val tipText = if (mountedFolderPaths.isNotEmpty() || mountedFolderIds.isNotEmpty()) {
                        "已复用当前网盘账号：点选任意新文件夹即可追加挂载，不会影响已添加的文件夹。"
                    } else {
                        "提示：点击文件夹可逐层进入子目录，进入专门存放电影/番剧的目录后点击右下角「$confirmButtonText」即可。"
                    }
                    Text(
                        text = tipText,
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
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                                        GlassPillButton(
                                            text = secondaryActionLabel,
                                            accentText = true,
                                            onClick = onSecondaryAction
                                        )
                                    }
                                    GlassPillButton(
                                        text = "重试",
                                        accentText = true,
                                        onClick = { loadCurrentFolder(currentFolder) }
                                    )
                                }
                            }
                        }

                        else -> {
                            val subfolders = listing.folders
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
                                            val emptyHint = if (listing.videoCount > 0) {
                                                "当前目录包含 ${listing.videoCount} 个视频文件，无更深层子文件夹，可直接点击下方「$confirmButtonText」"
                                            } else {
                                                "当前目录下没有子文件夹，可直接点击下方「$confirmButtonText」"
                                            }
                                            Text(
                                                text = emptyHint,
                                                color = ext.textSecondary,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                } else {
                                    itemsIndexed(subfolders, key = { _, item -> "${item.id}:${item.path}" }) { idx, folder ->
                                        val mounted = isAlreadyMounted(folder)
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
                                            if (mounted) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = ext.tintedBg
                                                ) {
                                                    Text(
                                                        text = "已添加",
                                                        color = ext.iconAccent,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                            }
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
                        val summaryLabel = if (!loading && errorMsg == null) {
                            "当前目录 · ${listing.folders.size} 个文件夹 / ${listing.videoCount} 个视频"
                        } else {
                            "当前目录"
                        }
                        Text(
                            text = summaryLabel,
                            color = ext.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                        text = if (currentAlreadyMounted) "此目录已添加" else confirmButtonText,
                        enabled = !loading && errorMsg == null && !currentAlreadyMounted,
                        onClick = {
                            onSelectFolder(currentFolder.id, currentFolder.path, currentFolder.name)
                        },
                        horizontalPadding = 16.dp,
                        verticalPadding = 9.dp
                    )
                }
            }
        }
    }
}
