<div align="center">

<img src="../../docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**开源、纯净、无广告的 Android 手机 & 平板双内核私人影院播放器**

[English](../../README.md) · **简体中文** · [繁體中文](README.zh-TW.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md)

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](../../LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](../INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)
[![Obtainium Ready](https://img.shields.io/badge/Obtainium-Ready-6B46B8?style=flat-square)](../INSTALL.md#3-obtainium-自动更新配置)

[下载门户（含国内加速）](https://lange-886.github.io/Lumo/) · [安装与校验指南](../INSTALL.md) · [更新日志](../../CHANGELOG.md) · [问题反馈](https://github.com/Lange-886/Lumo/issues/new/choose) · [免责声明](../../DISCLAIMER.md)

</div>

---

**Lumo**（包名 `io.github.cinevault.player`）是一款完全开源、无广告、无内购、零追踪、纯洁净室实现的 Android 本地与私有网络媒体库播放器。采用 **Kotlin + Jetpack Compose + Material 3** 与 **Media3 + libmpv 双内核播放架构**，原生适配 **Android 手机与平板大屏**，支持外接 U 盘（USB OTG / SAF）、局域网 NAS（SMB / WebDAV）、个人授权云盘与私有媒体服务器（Emby / Jellyfin）。

> **合规与纯净声明**：Lumo 仅作为个人本地与私有媒体库播放器，**不内置、不提供、不索引任何盗版影视片源**，零商业追踪与外部遥测。下方展示截图均采用 **Blender Foundation** 开源开放版权影片（CC BY 3.0 / 4.0）。详见 [DISCLAIMER.md](../../DISCLAIMER.md) 与 [THIRD_PARTY_LICENSES.md](../../THIRD_PARTY_LICENSES.md)。

---

## 界面预览（v2.5.16 真机实拍）

### 手机端 · 沉浸式流光轮播首页、详情页与全新来源管理

| 深色主题 · 全幅流光轮播首页 | 浅色主题 · 动态主色调氛围 | 沉浸式流光详情页 · 多画质版本 | 视频来源 · 网盘 / U盘 / NAS |
| :---: | :---: | :---: | :---: |
| <img src="../../docs/screenshots/phone-home-dark.png" width="200" alt="Lumo 手机深色首页" /> | <img src="../../docs/screenshots/phone-home-light.png" width="200" alt="Lumo 手机浅色首页" /> | <img src="../../docs/screenshots/phone-detail-dark.png" width="200" alt="Lumo 沉浸式详情页" /> | <img src="../../docs/screenshots/phone-sources-light.png" width="200" alt="Lumo 视频来源" /> |

### 平板大屏 & 横屏影院播放

| 平板端 · 精简侧边栏与横向海报货架（深色） | 平板端 · 双栏设置与实时预览（浅色） |
| :---: | :---: |
| <img src="../../docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo 平板深色影库" /> | <img src="../../docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo 平板浅色设置" /> |

<div align="center">
  <img src="../../docs/screenshots/player-landscape.png" width="760" alt="Lumo 横屏双内核播放界面" />
</div>

---

## 核心特性

### 播放引擎与影院体验
- **双内核随时热切换（Media3 + libmpv）**：
  - **Media3 (ExoPlayer 1.8.0)**：优先系统 `MediaCodec` 硬解、低功耗、HDR / 杜比视界透传、画中画（PiP），集成 `ass-media`（原生 `libass` ASS/SSA 特效字幕与 MKV 内嵌字体）及 Jellyfin FFmpeg 音频软解（AC3 / EAC3 / DTS / TrueHD / FLAC / ALAC / Opus）。
  - **libmpv (`dev.jdtech.mpv:libmpv`)**：全格式高兼容播放、原生 `libass` 特效字幕、GPU 实时调色、HDR → SDR 色调映射（`bt.2390`）、音画/字幕毫秒偏移、多字符集编码切换（UTF-8 / GB18030 / Big5 / Shift-JIS）。
  - **智能路由与故障降级**：`AUTO` 模式自动匹配最佳内核，遇到不支持编码自动无缝切换至 `libmpv` 续播。
- **外接显示器 / AR 眼镜独立投屏与双模式配置（USB-C DP / HDMI）**：基于 Android `Presentation` 原生分辨率纯净输出（字幕同步投射大屏、手机可一键切换 OLED 纯黑息屏遥控），并支持 **「普通 / 镜像」与「外接输出」独立保存** 画面比例、**`50%–150%` 画面无极缩放**、**`8–72 sp` 字幕字号** 与 **`0%–100%` 全屏垂直移位**。
- **全套手势、网络缓存条与剪辑风字幕系统**：左滑亮度、右滑音量、横滑精准拖动、双击快进退、长按临时倍速、防 HDR 锁死最高亮度开关、底栏快捷锁屏、跳过片头片尾、网络源专属独立白色缓存进度条、6 种字幕预设 + 2D 调色盘，支持系统 `ACTION_VIEW` 外部拉起播放。

### 流光首页、10 倍并发刮削与开放协议来源
- **全幅流光轮播首页 & 弹簧拖拽分类货架**：自动提取当前海报主色调渲染全页动态氛围背景（自适应深浅文字与状态栏反色），支持自定义显隐与弹簧拖拽排序横向海报货架（`继续观看 / 电影 / 电视剧 / 动漫 / 已观看 / 未观看 / 其他`）、同片多画质版本自动归并与实时轨道参数探测。
- **10 倍级并发扫描、永久海报库与无损精准纠错**：
  - 按层并发 BFS 遍历 + 多源并发扫描 + 10 路并发海报匹配与 TMDB 超时熔断。
  - **永久海报库（`PosterVaultManager`）**：海报与元数据按片名永久落盘保存，不受清理缓存、删除网盘文件或拔出 U 盘影响，再次导入秒级复用并支持可视化勾选管理。
  - **不改原始文件的纠错与选季/集精准匹配**：直接在片库修改影片显示名、年份与分类（锁定 `user_override` 防止覆盖），并支持手动选择具体 TMDB 季与 16:9 分集剧照精准绑定，原始网盘/本地文件分毫不动。
- **本地存储 & 外接 U 盘（USB OTG）**：纯 Android SAF 单次游标批量扫描 + MediaStore（无需 `MANAGE_EXTERNAL_STORAGE`），自动过滤 macOS `._*` 幽灵文件并将 BDRip 花絮特典归入 Season 0。
- **局域网 NAS、私有媒体服务器与高速个人云盘**：
  - **SMB 2/3**（`smbj` + 内置 `127.0.0.1` HTTP Range 分块预读代理）
  - **WebDAV**（内置群晖 / 飞牛 fnOS / OpenList / CloudDrive2 / 123云盘 / PikPak / 坚果云预设，支持 302 跳转与自签名 HTTPS）
  - **个人授权网盘直连加速**（支持夸克、百度网盘、阿里云盘、115、123、PikPak 多目录免重登追加、登录二维码自动放大工具栏；夸克支持 PC 桌面 UA 突破大文件 400 限制 + **2 MB 分片 3 路预读本地代理，突破 95 KB/s 限速实现 35~70 倍提速**）
  - **Emby / Jellyfin**（完整海报墙、演职员、分季分集同步与观看进度回写）
  - **`.strm` 虚拟流文件** & 目录批量正则重命名
- **四级刮削（含个人 TMDB 反代与剧照）& 零后端同步**：本地 `.nfo` / 海报优先 → `tmdbid` 标签 → 零配置公开海报与防黑帧抽帧 → 个人 TMDB Key / 自定义国内反代中转与单集 16:9 剧照（支持一键测试连通）；支持本地 **JSON 备份恢复** 与个人 **WebDAV 跨端双向进度同步**。

### 零成本分发与加密校验无损更新
- **中国大陆友好自动更新**：按 `fastly.jsdelivr.net` → `cdn.jsdelivr.net` → `GitHub Pages` → `GitHub API` 多级检查更新，支持动态加速镜像 + 官方直连兜底；安装前在本地强制执行 **SHA-256 + 官方签名证书双层核验**。
- **100% 保留用户数据**：Room 非破坏性迁移保证覆盖升级完整保留片库、U 盘 SAF 授权、进度与偏好；原生兼容 **Obtainium** 自动追踪更新。

---

## 下载与安装

前往 [GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) 或 [Lumo 下载门户（含国内加速）](https://lange-886.github.io/Lumo/) 下载最新正式版：

| 安装包 | CPU 架构 | 适用设备 |
| :--- | :--- | :--- |
| **`Lumo-vX.Y.Z-arm64-v8a.apk`** | 64 位 ARM | **绝大多数现代 Android 手机与平板首选（R8 优化仅 ~21 MB）** |
| `Lumo-vX.Y.Z-armeabi-v7a.apk` | 32 位 ARM | 较早期 32 位设备或部分电视盒子 |
| `Lumo-vX.Y.Z-x86_64.apk` | 64 位 x86 | Android 模拟器 / x86_64 平板 / ChromeOS |
| `Lumo-vX.Y.Z-universal.apk` | 全架构通用 | 不确定设备架构时的兜底通用包 |

- **官方唯一正式发布签名证书 SHA-256**：
  `0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41`
- 完整 Obtainium 导入配置、国内加速说明、签名核验命令与历史回退教程详见 [安装与校验指南](../INSTALL.md)。

---

## 开源协议

- 依据 **[GNU General Public License v3.0 or later (GPL-3.0-or-later)](../../LICENSE)** 开源发布，第三方组件许可清单见 [THIRD_PARTY_LICENSES.md](../../THIRD_PARTY_LICENSES.md)。
- *This product uses the TMDB API but is not endorsed or certified by TMDB.*
