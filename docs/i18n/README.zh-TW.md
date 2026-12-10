<div align="center">

<img src="../../docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**開源、純淨、無廣告的 Android 手機 & 平板雙核心私人影院播放器**

[English](../../README.md) · [简体中文](README.zh-CN.md) · **繁體中文** · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md)

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](../../LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](../INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)

[官方下載頁面](https://lange-886.github.io/Lumo/) · [安裝與驗證教學](../INSTALL.md) · [更新日誌](../../CHANGELOG.md) · [問題回報](https://github.com/Lange-886/Lumo/issues/new/choose)

</div>

---

**Lumo**（套件名稱 `io.github.cinevault.player`）是一款完全開源、無廣告、無內購、零追蹤的 Android 本機與私有網路媒體庫播放器。採用 **Kotlin + Jetpack Compose + Material 3** 與 **Media3 + libmpv 雙核心播放架構**，原生適配 **Android 手機與大螢幕平板**，支援外接隨身碟／硬碟（USB OTG / SAF）、區域網路 NAS（SMB / WebDAV）、個人授權雲端硬碟以及 Emby / Jellyfin 媒體伺服器。

> **合規聲明**：Lumo 僅作為個人合法影音管理與播放工具，**不內建、不提供、不索引任何侵權影視來源**。以下截圖皆採用 **Blender Foundation** 開放授權影片（CC BY 3.0 / 4.0）。詳見 [DISCLAIMER.md](../../DISCLAIMER.md)。

---

## 介面預覽（v2.5.16 實機截圖）

| 深色主題 · 全幅流光輪播 | 淺色主題 · 動態氛圍光暈 | 沉浸式詳情頁 · 多畫質版本 | 影片來源 · 雲端／USB／NAS |
| :---: | :---: | :---: | :---: |
| <img src="../../docs/screenshots/phone-home-dark.png" width="200" alt="Lumo 深色首頁" /> | <img src="../../docs/screenshots/phone-home-light.png" width="200" alt="Lumo 淺色首頁" /> | <img src="../../docs/screenshots/phone-detail-dark.png" width="200" alt="Lumo 詳情頁" /> | <img src="../../docs/screenshots/phone-sources-light.png" width="200" alt="Lumo 來源管理" /> |

| 平板橫向 · 精簡側邊欄與橫向海報書架 | 平板橫向 · 淺色設定與即時預覽 |
| :---: | :---: |
| <img src="../../docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo 平板片庫" /> | <img src="../../docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo 平板設定" /> |

<div align="center">
  <img src="../../docs/screenshots/player-landscape.png" width="760" alt="Lumo 橫向播放器" />
</div>

---

## 核心特色

- **Media3 + libmpv 雙核心即時切換**：結合 Android 原生硬體解碼、HDR / 杜比視界透傳、PiP 畫中畫、`libass` ASS/SSA 特效字幕、Jellyfin FFmpeg 音訊軟解（AC3 / EAC3 / DTS / TrueHD / FLAC）、網路源獨立白色緩衝進度條以及 `libmpv` GPU 即時調色與 HDR 色調映射。
- **外接螢幕／AR 眼鏡雙設定檔純淨輸出（USB-C DP / HDMI）**：原生解析度獨立輸出與 OLED 全黑遙控器，並為「普通／鏡像」與「外接輸出」獨立保存 **50%–150% 畫面無段縮放**、7 種比例、**8–72 sp 字幕字級** 與 **0%–100% 黑邊垂移位置**。
- **沉浸式流光首頁 & 10 倍並發永久海報庫**：動態主色調全幅輪播、彈簧拖拽自訂橫向書架、10 路並發刮削、**永久海報庫**（移出隨身碟或刪檔仍保留海報秒級複用）、自訂 TMDB 反代與 16:9 單集劇照，以及**不改原始檔案的片名修改與精準選季／集手動配對**。
- **開放協議、高速雲端硬碟與零伺服器備份**：支援本機 SAF／USB OTG、SMB 2/3、WebDAV、Emby / Jellyfin、`.strm`、夸克／百度／阿里／115 等多目錄免重登掛載（含本機分片預讀加速代理）、本機 JSON 備份還原與 WebDAV 雙向進度同步。
- **內建安全自動更新 & Obtainium 支援**：下載後自動執行 **SHA-256 與官方簽章憑證雙重驗證**，覆蓋升級完整保留片庫與觀看進度。

---

## 下載與安裝

前往 [GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) 或 [下載頁面](https://lange-886.github.io/Lumo/) 下載對應架構版本（絕大多數現代裝置選擇 **`Lumo-vX.Y.Z-arm64-v8a.apk`**，僅約 21 MB）：

- **官方發布簽章憑證 SHA-256**：`0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41`
- **授權條款**：[GNU GPL-3.0-or-later](../../LICENSE) · [第三方授權清單](../../THIRD_PARTY_LICENSES.md)
