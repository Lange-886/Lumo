<div align="center">

<img src="../../docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**Android スマホ・タブレット向け オープンソース デュアルエンジン（Media3 + libmpv）ホームシアタープレーヤー**

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · **日本語** · [한국어](README.ko.md) · [Español](README.es.md)

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](../../LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](../INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)

[ダウンロードポータル](https://lange-886.github.io/Lumo/) · [インストールガイド](../INSTALL.md) · [更新履歴](../../CHANGELOG.md) · [Issue 報告](https://github.com/Lange-886/Lumo/issues/new/choose)

</div>

---

**Lumo**（パッケージ名：`io.github.cinevault.player`）は、広告なし・課金なし・テレメトリ完全ゼロのオープンソース Android 動画プレーヤーです。**Kotlin + Jetpack Compose + Material 3** および **Media3 + libmpv デュアル再生エンジン**を採用し、スマートフォンとタブレットの両方に最適化されています。ローカル動画・USB OTG（SAF）・LAN NAS（SMB / WebDAV）・個人向けクラウドストレージ・Emby / Jellyfin サーバーのメディアを一元管理・再生できます。

> **免責事項**：本アプリは個人所有の合法的なメディアを管理・再生するためのツールであり、動画コンテンツや違法ストリームは一切内蔵・提供しません。以下のスクリーンショットには **Blender Foundation** 公開の Creative Commons 作品（CC BY 3.0 / 4.0）のみを使用しています。

---

## スクリーンショット（v2.5.3 実機撮影）

| ダークテーマ · 4分類ポスターウォール | ライトテーマ · 4分類ポスターウォール | 没入型詳細画面 · マルチ画質切替 | ソース管理 · クラウド / USB / NAS |
| :---: | :---: | :---: | :---: |
| <img src="../../docs/screenshots/phone-home-dark.png" width="200" alt="Lumo ダークホーム" /> | <img src="../../docs/screenshots/phone-home-light.png" width="200" alt="Lumo ライトホーム" /> | <img src="../../docs/screenshots/phone-detail-dark.png" width="200" alt="Lumo 詳細画面" /> | <img src="../../docs/screenshots/phone-sources-light.png" width="200" alt="Lumo ソース画面" /> |

| タブレット横画面 · ダーク2ペイン | タブレット横画面 · ライト設定＆ライブプレビュー |
| :---: | :---: |
| <img src="../../docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo タブレットライブラリ" /> | <img src="../../docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo タブレット設定" /> |

<div align="center">
  <img src="../../docs/screenshots/player-landscape.png" width="760" alt="Lumo 横画面プレーヤー" />
</div>

---

## 主な機能

- **Media3 + libmpv デュアルエンジン切替**：ハードウェアデコード・HDR/Dolby Vision パススルー・PiP・`libass` による ASS/SSA 字幕＆MKV 内蔵フォント描画・Jellyfin FFmpeg 音声デコード（AC3 / EAC3 / DTS / TrueHD / FLAC）・`libmpv` GPU カラー調整＆HDR トーンマッピングに対応。
- **外部ディスプレイ / AR グラス純粋出力（USB-C DP / HDMI）**：Android `Presentation` により外部画面へ字幕付きネイティブ解像度出力。スマホ側は OLED 消灯省電力リモコンとして操作可能。
- **4分類ライブラリ（映画・ドラマ・アニメ・その他）**：マルチ画質バージョンの自動統合、リアルタイム動画/音声/字幕トラック詳細インスペクタ、ローカル `.nfo` 優先＆BYOK TMDB メタデータ取得に対応。
- **オープンプロトコル＆サーバーレス同期**：ローカル SAF / USB OTG、SMB 2/3、WebDAV、Emby / Jellyfin、`.strm`、ローカル JSON バックアップ/復元、WebDAV 双方向再生位置同期をサポート。
- **安全なアプリ内自動更新 & Obtainium 対応**：ダウンロード後に **SHA-256 と公式署名証明書を自動検証**。上書きアップデートでもライブラリと視聴履歴を 100% 保持します。

---

## ダウンロード

[GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) または [ダウンロードポータル](https://lange-886.github.io/Lumo/) から最新 APK を取得してください（ほとんどの最新端末は **`Lumo-vX.Y.Z-arm64-v8a.apk`** 約 21 MB を推奨）。

- **公式リリース署名証明書 SHA-256**：`0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41`
- **ライセンス**：[GNU GPL-3.0-or-later](../../LICENSE) · [サードパーティライセンス](../../THIRD_PARTY_LICENSES.md)
