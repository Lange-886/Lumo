<div align="center">

<img src="docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**Open-source, ad-free dual-engine (Media3 + libmpv) home theater video player for Android phones & tablets**

**English** · [简体中文](docs/i18n/README.zh-CN.md) · [繁體中文](docs/i18n/README.zh-TW.md) · [日本語](docs/i18n/README.ja.md) · [한국어](docs/i18n/README.ko.md) · [Español](docs/i18n/README.es.md)

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](docs/INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)
[![Obtainium Ready](https://img.shields.io/badge/Obtainium-Ready-6B46B8?style=flat-square)](docs/INSTALL.md#3-obtainium-自动更新配置)

[Download Portal](https://lange-886.github.io/Lumo/) · [Install & Verify](docs/INSTALL.md) · [Changelog](CHANGELOG.md) · [Report Issue](https://github.com/Lange-886/Lumo/issues/new/choose) · [Disclaimer](DISCLAIMER.md)

</div>

---

**Lumo** (`io.github.cinevault.player`) is a clean-room, open-source, zero-ad, zero-telemetry Android home theater player built with **Kotlin + Jetpack Compose + Material 3** and a **dual Media3 + libmpv playback engine**. Designed natively for both **Android phones and large-screen tablets**, it organizes and plays your legal local videos, USB OTG drives (SAF), LAN NAS shares (SMB / WebDAV), personal cloud storage, and private Emby / Jellyfin servers.

> **Compliance Notice**: Lumo is strictly a personal media player and library organizer. It **does not bundle, host, or index any media content or pirated streams**. Screenshots below exclusively feature Creative Commons open movies by the **Blender Foundation** (CC BY 3.0 / 4.0). See [DISCLAIMER.md](DISCLAIMER.md) and [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

---

## Screenshots (v2.5.16 Real Device Captures)

### Phone — Immersive Ambient Carousel, Detail & Restructured Sources

| Dark Theme · Ambient Glow Carousel | Light Theme · Dynamic Pastel Glow | Immersive Full-Bleed Detail & Multi-Version | Sources · Cloud, USB OTG & NAS |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/phone-home-dark.png" width="200" alt="Lumo Phone Dark Home" /> | <img src="docs/screenshots/phone-home-light.png" width="200" alt="Lumo Phone Light Home" /> | <img src="docs/screenshots/phone-detail-dark.png" width="200" alt="Lumo Immersive Detail" /> | <img src="docs/screenshots/phone-sources-light.png" width="200" alt="Lumo Sources" /> |

### Tablet Large Screen & Landscape Cinema Player

| Tablet Landscape · Dark Horizontal Shelves | Tablet Landscape · Light Settings & Live Preview |
| :---: | :---: |
| <img src="docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo Tablet Dark Library" /> | <img src="docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo Tablet Light Settings" /> |

<div align="center">
  <img src="docs/screenshots/player-landscape.png" width="760" alt="Lumo Landscape Cinema Player" />
</div>

---

## Key Features

### Dual-Engine Playback & Cinema Controls
- **Hot-Swappable Media3 + libmpv Architecture**:
  - **Media3 (ExoPlayer 1.8.0)**: Hardware-first `MediaCodec` decoding, low power usage, HDR / Dolby Vision passthrough, Picture-in-Picture (PiP), integrated `ass-media` (`libass` ASS/SSA styled subtitles + MKV embedded fonts), and Jellyfin FFmpeg software audio decoding (AC3 / EAC3 / DTS / TrueHD / FLAC / ALAC / Opus).
  - **libmpv (`dev.jdtech.mpv:libmpv`)**: Maximum format compatibility, native `libass` rendering, real-time GPU color controls (brightness/contrast/saturation/gamma), HDR-to-SDR tone-mapping (`bt.2390`), millisecond A/V & subtitle sync offset, and subtitle charset switching (UTF-8 / GB18030 / Big5 / Shift-JIS).
  - **Smart Auto-Routing**: Automatically selects the optimal engine and seamlessly falls back to `libmpv` on unsupported containers or codecs.
- **Dual-Profile External Display / AR Glasses Output (USB-C DP & HDMI)**: Dedicated Android `Presentation` output at native external resolution with synchronized subtitles and OLED black-screen touch remote, plus **independent saved presets for Phone/Mirror vs. External Display** (aspect ratio, **50%–150% continuous video scale**, **8–72 sp** subtitle size, and **0%–100%** full-height positioning into black bars).
- **Complete Cinema Gestures & Network Buffer Bar**: Brightness/volume swipe, precision seek, double-tap seek, hold-to-speed, anti-HDR max-brightness lock toggle, quick screen lock, skip intro/outro, dedicated white network buffer progress bar for streaming sources, 6 subtitle presets + 2D color palette, and `ACTION_VIEW` external player support.

### Immersive Home, 10× Concurrent Library & Open Protocols
- **Ambient Glow Carousel & Drag-and-Drop Shelves**: Full-bleed poster hero carousel with real-time dominant-color ambient glow and adaptive status-bar contrast, customizable horizontal shelves (`Continue Watching · Movies · TV Shows · Anime · Watched · Unwatched · Other`) with physics-spring drag reordering, multi-version movie merging, and real-time track specs inspector.
- **10× Concurrent Scanning, Permanent Poster Vault & Precision Matching**:
  - Parallel BFS directory traversal, 10-way concurrent scraping, and automatic TMDB fallback circuit-breaker.
  - **Permanent Poster Vault (`PosterVaultManager`)**: Posters and metadata persist independently of source deletion or USB unplugging with instant zero-network reuse and built-in vault management.
  - **Non-Destructive Rename & Season/Episode Matching**: Fix mismatched titles, years, categories, or bind exact TMDB seasons & 16:9 episode stills directly in the library **without ever renaming original cloud or local files**.
- **Local & USB OTG (SAF)**: Fast single-cursor `DocumentsContract` batch scanning without `MANAGE_EXTERNAL_STORAGE`, automatically filtering macOS `._*` AppleDouble files and grouping BDRip extras into Season 0.
- **NAS, Private Servers & High-Speed Personal Cloud Storage**:
  - **SMB 2/3** (`smbj` + built-in `127.0.0.1` HTTP Range prefetch proxy)
  - **WebDAV** (presets for Synology, fnOS, OpenList, CloudDrive2, 123Pan, PikPak, Jianguoyun, 302 redirect & self-signed HTTPS support)
  - **User-Authorized Cloud Drives** (Quark, Baidu Netdisk, Aliyun Drive, 115, 123, PikPak — multi-folder mounting without re-login, QR zoom login toolbar, PC desktop UA for large 4K files, and **2 MB chunked 3-way prefetch local proxy for 35–70× streaming acceleration**)
  - **Emby / Jellyfin** (full library sync + two-way watch progress write-back)
  - **`.strm` virtual streams** & batch regex renaming
- **4-Tier Metadata Engine & Serverless Sync**: Local `.nfo` / posters → `{tmdb-xxx}` tags → zero-config public posters & smart black-frame-free video frame extraction → personal TMDB Key / custom reverse-proxy with official 16:9 episode stills; local JSON backup/restore plus bidirectional WebDAV progress sync.

### Zero-Cost Distribution & Cryptographically Verified Updates
- **In-App Auto-Updater**: Multi-tier CDN lookup (`jsDelivr` → `GitHub Pages` → `GitHub API`), automatic mirror fallback for Mainland China, and mandatory local **SHA-256 + Release Signing Certificate verification** before calling the Android installer.
- **100% Data-Preserving Upgrades**: Non-destructive Room schema migrations keep all media sources, SAF permissions, watch progress, and preferences intact across upgrades.
- **Obtainium Compatible**: Standardized ABI-split APK naming (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`) and ready-to-import [`obtainium.json`](docs/obtainium.json).

---

## Download & Installation

Get the latest stable APK from [GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) or the [Download Portal](https://lange-886.github.io/Lumo/):

| Package | CPU ABI | Recommended For |
| :--- | :--- | :--- |
| **`Lumo-vX.Y.Z-arm64-v8a.apk`** | 64-bit ARM | **Most modern Android phones & tablets (~21 MB, 85% smaller than universal debug)** |
| `Lumo-vX.Y.Z-armeabi-v7a.apk` | 32-bit ARM | Older 32-bit Android phones or TV boxes |
| `Lumo-vX.Y.Z-x86_64.apk` | 64-bit x86 | Android emulators / x86_64 tablets / ChromeOS |
| `Lumo-vX.Y.Z-universal.apk` | All ABIs | Universal fallback if unsure about device architecture |

### Official Release Signing Certificate (SHA-256)

```text
0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41
```

See [docs/INSTALL.md](docs/INSTALL.md) for Obtainium one-click setup, Mainland China acceleration mirrors, `apksigner` verification commands, and version rollback steps.

---

## Build from Source

1. Install **JDK 17** and **Android SDK** (`compileSdk = 36`, `targetSdk = 35`, `minSdk = 28`).
2. Create a gitignored `local.properties` in the project root:
   ```properties
   sdk.dir=/path/to/Android/sdk
   # Optional personal non-commercial TMDB key (never commit)
   # tmdb.api.key=YOUR_PERSONAL_TMDB_KEY
   ```
3. Run unit tests and build a side-by-side Debug APK (`io.github.cinevault.player.debug`):
   ```bash
   ./gradlew testDebugUnitTest testReleaseUnitTest assembleDebug
   ```

---

## License & Attribution

- Licensed under **[GNU General Public License v3.0 or later (GPL-3.0-or-later)](LICENSE)**. Full third-party license audit is available in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
- *This product uses the TMDB API but is not endorsed or certified by TMDB.*
- Contributions & security reports: see [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md).
