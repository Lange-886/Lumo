<div align="center">

<img src="docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**开源、纯净、无广告的 Android 手机 & 平板双内核私人影院播放器**

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](docs/INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)
[![Obtainium Ready](https://img.shields.io/badge/Obtainium-Ready-6B46B8?style=flat-square)](docs/INSTALL.md#obtainium-自动更新配置)

[快速安装](docs/INSTALL.md) · [中国大陆高速下载](#下载与安装) · [更新日志](CHANGELOG.md) · [问题反馈](https://github.com/Lange-886/Lumo/issues/new/choose) · [免责声明](DISCLAIMER.md)

</div>

---

**Lumo**（包名 `io.github.cinevault.player`）是一款完全开源、无广告、无内购、零追踪、纯洁净室实现的 Android 本地与私有网络媒体库播放器。采用 **Kotlin + Jetpack Compose + Material 3** 与 **Media3 + libmpv 双内核播放架构**，原生适配 **Android 手机与平板大屏**，支持外接 U 盘（USB OTG / SAF）、局域网 NAS（SMB / WebDAV）与私有媒体服务器（Emby / Jellyfin）。

> **合规与纯净声明**：Lumo 仅作为个人本地与私有媒体库播放器，**不内置、不提供、不索引任何影视片源或商业网盘逆向代码**，零商业追踪与外部遥测。详见 [DISCLAIMER.md](DISCLAIMER.md) 与 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)。

---

## 界面预览

### 手机端（深浅紫调双主题）

| 深色主题 · 私人影库 | 浅色主题 · 私人影库 |
| :---: | :---: |
| <img src="docs/screenshots/phone-home-dark.png" width="290" alt="Lumo 手机深色首页" /> | <img src="docs/screenshots/phone-home-light.png" width="290" alt="Lumo 手机浅色首页" /> |

### 平板大屏 & 横屏影院播放

| 平板端 · 双栏影库（深色） | 平板端 · 双栏设置与实时预览（浅色） |
| :---: | :---: |
| <img src="docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo 平板深色影库" /> | <img src="docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo 平板浅色设置" /> |

<div align="center">
  <img src="docs/screenshots/player-landscape.png" width="760" alt="Lumo 横屏双内核播放界面" />
</div>

---

## 核心特性

### 播放引擎与影院体验
- **双内核随时热切换（Media3 + libmpv）**：
  - **Media3 (ExoPlayer 1.8.0)**：优先走系统 `MediaCodec` 硬件解码、低功耗、HDR / 杜比视界透传、画中画（PiP），集成 `ass-media`（原生 `libass` ASS/SSA 字幕与 MKV 内嵌字体）及 Jellyfin FFmpeg 软解音轨（AC3 / EAC3 / DTS / TrueHD / FLAC / ALAC / Opus）。
  - **libmpv (`dev.jdtech.mpv:libmpv`)**：全格式高兼容播放、原生 `libass` 复杂特效字幕、GPU 实时调色（亮度/对比度/饱和度/伽马）、HDR → SDR 色调映射（`bt.2390`）、音画/字幕毫秒偏移、多字符集编码切换（UTF-8 / GB18030 / Big5 / Shift-JIS）。
  - **智能路由与故障无缝降级**：`AUTO` 模式自动匹配最佳内核，遇到不支持封装或编码自动切至 `libmpv` 无缝续播。
- **全套手势、外接大屏投屏与自定义字幕**：左滑调亮度、右滑调音量、横滑精准拖动、双击快进退、长按临时倍速、防 HDR 锁死峰值亮度开关、快捷锁屏、跳过片头片尾、连续播放、6 种剪辑风字幕预设 + 2D 调色盘 + 字幕纵向移出黑边位置调节；原生支持 **USB-C DP / HDMI / AR 眼镜独立纯净投屏**（字幕同步投射大屏 + 手机 OLED 息屏省电遥控），支持作为系统外部播放器（`ACTION_VIEW`）被其他 App 拉起。

### 开放协议媒体源与智能影库
- **四大分类海报墙与同片多版本归并**：首页原生支持 **「电影 · 电视剧 · 动漫 · 其他」** 四分类自动识别与手动归类、同电影多画质版本合并（详情页一键切换版本）以及实时视频/音轨/字幕轨道参数探测。
- **本地存储 & 外接 U 盘（USB OTG）**：纯 Android SAF 目录批量游标扫描 + MediaStore 本机视频库（无需高危 `MANAGE_EXTERNAL_STORAGE` 权限），自动过滤 macOS `._*` 幽灵文件与 BDRip 花絮特典（归入 Season 0）。
- **局域网 NAS、私有媒体服务器与个人云盘**：
  - **SMB 2/3**（基于 `smbj` + 内置 `127.0.0.1` HTTP Range 分块预读代理）
  - **WebDAV**（内置群晖 / 飞牛 fnOS / OpenList / CloudDrive2 / 123云盘 / PikPak / 坚果云预设，支持 302 直链自动跟随与内网自签名 HTTPS）
  - **个人授权云盘挂载**（支持用户自有账号授权浏览与直连播放个人合法影视目录，配备限速防风控与目录选择器）
  - **Emby / Jellyfin**（直连同步海报墙、演职员、分季分集，并自动回写播放进度）
  - **`.strm` 虚拟流文件** & 目录内批量正则重命名
- **四级中文元数据与海报刮削**：本地 `.nfo` / 本地海报优先 → 文件名 `tmdbid` 标签 → 零配置公开海报与真实视频截帧兜底 → 用户自带个人免费 TMDB API Key（BYOK，支持自定义反代地址）。
- **零自建服务器备份与跨端同步**：支持本地 **JSON 完整配置/历史/收藏导出与预览恢复**，以及通过个人 WebDAV 目录双向合并观看进度与收藏夹（LWW 冲突解决）。

### 零成本自动化分发与无损更新
- **App 内自动检查与安全更新**：内置 jsDelivr CDN → GitHub Pages → GitHub API 多级更新探测，支持**国内镜像加速下载 + 官方直连自动回退**；安装前自动完成 **SHA-256 完整性 + 正式签名证书双层校验**。
- **完整保留用户数据**：同签名覆盖升级 100% 保留本地 Room 片库、U 盘 SAF 持久化目录授权、播放进度与字幕偏好。
- **原生兼容 Obtainium**：规范化 ABI 分包命名（`arm64-v8a` / `armeabi-v7a` / `x86_64` / `universal`），支持一键导入自动追踪正式版更新。

---

## 下载与安装

### 方式一：下载官方正式版 APK（推荐）

前往 [GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) 或 [Lumo 下载门户（含国内加速链接）](https://Lange-886.github.io/Lumo/) 获取最新稳定版：

| 推荐安装包 | CPU 架构 | 说明 |
| :--- | :--- | :--- |
| **`Lumo-vX.Y.Z-arm64-v8a.apk`** | 64 位 ARM | **绝大多数现代 Android 手机与平板首选（R8 优化仅 ~21 MB，较全架构 Debug 包缩减 ~85%）** |
| `Lumo-vX.Y.Z-armeabi-v7a.apk` | 32 位 ARM | 较早期的 32 位设备或部分电视盒子 |
| `Lumo-vX.Y.Z-x86_64.apk` | 64 位 x86 | Android 模拟器 / x86_64 平板 / ChromeOS |
| `Lumo-vX.Y.Z-universal.apk` | 全架构通用 | 不确定设备架构时的兜底通用包 |

> **中国大陆用户提示**：若直接访问 GitHub 下载缓慢，可通过 [下载门户页](https://Lange-886.github.io/Lumo/) 点击「国内加速」下载，或安装后在 App 内「设置 → 检查更新与关于 Lumo」启用**自动优选（国内镜像 + GitHub 兜底）**。所有通过镜像下载的安装包均在本地强制校验 **SHA-256 与官方发布签名证书**，杜绝篡改风险。

### 方式二：使用 Obtainium 自动追踪更新

1. 安装开源工具 [Obtainium](https://github.com/ImranR98/Obtainium)。
2. 下载仓库内置配置 [docs/obtainium.json](docs/obtainium.json) 导入，或手动添加仓库地址 `https://github.com/Lange-886/Lumo` 并勾选「按 CPU 架构自动筛选 APK」。
3. 完整图文教程、历史版本回退与签名核验命令详见 **[docs/INSTALL.md](docs/INSTALL.md)**。

### 官方正式版签名证书指纹

安装或通过镜像下载后，可核对以下唯一官方发布签名证书 SHA-256：

```text
0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41
```

---

## 从源码构建

1. 安装 **JDK 17** 与 **Android SDK**（`compileSdk = 36` / `targetSdk = 35`）。
2. （可选）在本地被 `.gitignore` 忽略的 `local.properties` 中配置 SDK 路径（及个人非商业 TMDB Key）：
   ```properties
   sdk.dir=/path/to/Android/sdk
   # 可选，个人自用，严禁提交到 Git
   # tmdb.api.key=YOUR_PERSONAL_TMDB_KEY
   ```
3. 运行全量单元测试并构建 Debug APK：
   ```bash
   ./gradlew testDebugUnitTest testReleaseUnitTest assembleDebug
   ```
   Debug 包使用独立包名后缀 `io.github.cinevault.player.debug`（应用名 `Lumo Debug`），可与正式版同机共存互不干扰。

---

## 开源协议与致谢

- 本项目依据 **[GNU General Public License v3.0 or later (GPL-3.0-or-later)](LICENSE)** 开源发布。因链接了 GPL-3.0 许可的 `org.jellyfin.media3:media3-ffmpeg-decoder` 与 `dev.jdtech.mpv:libmpv`，每个公开发布版本均提供完整对应源码与精确 Git Tag。
- 第三方开源组件完整清单见 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)。
- *This product uses the TMDB API but is not endorsed or certified by TMDB.*
- 贡献代码与安全漏洞反馈请参阅 [CONTRIBUTING.md](CONTRIBUTING.md) 与 [SECURITY.md](SECURITY.md)。
