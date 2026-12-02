package io.github.cinevault.player.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.cinevault.player.BuildConfig
import io.github.cinevault.player.data.update.ApkInstallAction
import io.github.cinevault.player.data.update.ApkSignatureStatus
import io.github.cinevault.player.data.update.AppUpdateUiState
import io.github.cinevault.player.data.update.ResolvedUpdateRelease
import io.github.cinevault.player.ui.theme.LocalCineVaultColors
import java.io.File

@Composable
fun LumoUpdateDialog(
    state: AppUpdateUiState,
    onStartDownload: (ResolvedUpdateRelease) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (File) -> ApkInstallAction,
    onIgnoreVersion: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (state is AppUpdateUiState.Idle || state is AppUpdateUiState.Checking || state is AppUpdateUiState.UpToDate) {
        return
    }

    val context = LocalContext.current
    val ext = LocalCineVaultColors.current

    fun openExternalUrl(url: String?) {
        val target = url?.takeIf { it.isNotBlank() } ?: return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    val dismissable = state !is AppUpdateUiState.Downloading && state !is AppUpdateUiState.Verifying

    Dialog(onDismissRequest = { if (dismissable) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ext.card,
            border = BorderStroke(1.dp, ext.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state) {
                    is AppUpdateUiState.Available -> {
                        val rel = state.release
                        Text(
                            text = if (rel.isCurrentVersionRecalled) "安全版本更新建议" else "发现新版本 v${rel.versionName}",
                            color = ext.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpecBadge(text = "v${BuildConfig.VERSION_NAME} → v${rel.versionName}", highlighted = true)
                            SpecBadge(text = rel.selectedAsset.abi)
                            if (rel.selectedAsset.sizeBytes > 0L) {
                                SpecBadge(text = formatByteSize(rel.selectedAsset.sizeBytes))
                            }
                        }
                        if (rel.isCurrentVersionRecalled) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0x28F59E0B),
                                border = BorderStroke(1.dp, Color(0x66F59E0B)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "当前版本已标记为撤回，建议尽快更新至稳定版本 v${rel.versionName}。",
                                    color = ext.textPrimary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp, max = 220.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ext.pillTrack)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = rel.changelog.ifBlank { "包含性能优化与问题修复，覆盖安装将完整保留片库、U 盘授权与观看进度。" },
                                color = ext.textPrimary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }

                        Text(
                            text = "校验来源：${rel.metadataSource} · 覆盖更新保留本地数据与设置",
                            color = ext.textSecondary,
                            fontSize = 11.5.sp
                        )

                        Surface(
                            onClick = { onStartDownload(rel) },
                            shape = RoundedCornerShape(12.dp),
                            color = ext.accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "立即下载更新",
                                    color = ext.onAccent,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (rel.releaseUrl.isNotBlank()) {
                                Text(
                                    text = "浏览器下载",
                                    color = ext.iconAccent,
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { openExternalUrl(rel.releaseUrl) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            } else {
                                Spacer(Modifier.height(1.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (!rel.isCurrentVersionRecalled && rel.versionCode > 0) {
                                    Text(
                                        text = "忽略此版",
                                        color = ext.textSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onIgnoreVersion(rel.versionCode) }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = "稍后",
                                    color = ext.textSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onDismiss() }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    is AppUpdateUiState.Downloading -> {
                        Text(
                            text = "正在下载 Lumo v${state.release.versionName}",
                            color = ext.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "当前线路：${state.activeRouteLabel}",
                            color = ext.textSecondary,
                            fontSize = 12.5.sp
                        )
                        val progress = if (state.totalBytes > 0L) {
                            (state.downloadedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            -1f
                        }
                        if (progress >= 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = ext.accent,
                                trackColor = ext.pillTrack,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            LinearProgressIndicator(
                                color = ext.accent,
                                trackColor = ext.pillTrack,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val sizeText = if (state.totalBytes > 0L) {
                                "${formatByteSize(state.downloadedBytes)} / ${formatByteSize(state.totalBytes)}"
                            } else {
                                formatByteSize(state.downloadedBytes)
                            }
                            Text(
                                text = sizeText,
                                color = ext.textPrimary,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = if (state.speedBytesPerSec > 0L) "${formatByteSize(state.speedBytesPerSec)}/s" else "连接中…",
                                color = ext.iconAccent,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "取消下载",
                                color = ext.textSecondary,
                                fontSize = 13.5.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onCancelDownload() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    is AppUpdateUiState.Verifying -> {
                        Text(
                            text = "正在校验安装包安全性…",
                            color = ext.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        LinearProgressIndicator(
                            color = ext.accent,
                            trackColor = ext.pillTrack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = "正在核验 SHA-256 完整性与正式发布签名证书，确保安装包未被篡改。",
                            color = ext.textSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }

                    is AppUpdateUiState.ReadyToInstall -> {
                        Text(
                            text = "Lumo v${state.release.versionName} 已就绪",
                            color = ext.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val verifyBadgeText = buildString {
                            if (state.sha256Verified) append("SHA-256 已通过 · ")
                            append(
                                when (state.signatureStatus) {
                                    ApkSignatureStatus.MATCHES_INSTALLED -> "签名一致（无损覆盖更新）"
                                    ApkSignatureStatus.MATCHES_OFFICIAL_RELEASE_BUT_DIFFERS_FROM_INSTALLED -> "官方正式签名（跨渠道迁移）"
                                    ApkSignatureStatus.UNTRUSTED_MISMATCH -> "签名异常"
                                }
                            )
                        }
                        SpecBadge(text = verifyBadgeText, highlighted = true)

                        if (state.signatureStatus == ApkSignatureStatus.MATCHES_OFFICIAL_RELEASE_BUT_DIFFERS_FROM_INSTALLED) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0x28F59E0B),
                                border = BorderStroke(1.dp, Color(0x66F59E0B)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "当前已安装版本使用开发/调试签名，而本次下载为官方正式签名版。若系统提示“签名冲突”，请先通过 WebDAV 同步进度后卸载旧版再安装；后续所有正式版均可直接无损覆盖更新。",
                                    color = ext.textPrimary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        } else {
                            Text(
                                text = "安装包完整性与签名均已验证通过。点击下方按钮调用系统安装器覆盖升级，片库数据、U 盘权限与播放进度将完整保留。",
                                color = ext.textSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }

                        Surface(
                            onClick = {
                                when (val action = onInstallApk(state.apkFile)) {
                                    is ApkInstallAction.RequestUnknownSourcesPermission -> {
                                        Toast.makeText(
                                            context,
                                            "请先允许「安装未知应用」权限，返回后再次点击安装",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        runCatching { context.startActivity(action.settingsIntent) }
                                    }

                                    is ApkInstallAction.LaunchSystemInstaller -> {
                                        runCatching { context.startActivity(action.installIntent) }
                                            .onFailure {
                                                Toast.makeText(context, "调起系统安装器失败：${it.message}", Toast.LENGTH_LONG).show()
                                            }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = ext.accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "立即安装覆盖更新",
                                    color = ext.onAccent,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "稍后安装",
                                color = ext.textSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onDismiss() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    is AppUpdateUiState.Error -> {
                        Text(
                            text = "更新检查 / 下载未完成",
                            color = ext.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.message,
                            color = ext.textSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!state.releasePageUrl.isNullOrBlank()) {
                                Text(
                                    text = "打开 Releases 页面",
                                    color = ext.iconAccent,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { openExternalUrl(state.releasePageUrl) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            Text(
                                text = "关闭",
                                color = ext.textSecondary,
                                fontSize = 13.5.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onDismiss() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> "%.1f MB".format(mb)
        kb >= 1.0 -> "%.0f KB".format(kb)
        else -> "$bytes B"
    }
}
