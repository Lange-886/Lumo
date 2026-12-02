<div align="center">

<img src="../../docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**Android 스마트폰·태블릿용 오픈소스 듀얼 엔진(Media3 + libmpv) 홈 시어터 플레이어**

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [日本語](README.ja.md) · **한국어** · [Español](README.es.md)

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](../../LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](../INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)

[다운로드 포털](https://lange-886.github.io/Lumo/) · [설치 및 검증 가이드](../INSTALL.md) · [변경 로그](../../CHANGELOG.md) · [이슈 제보](https://github.com/Lange-886/Lumo/issues/new/choose)

</div>

---

**Lumo**(`io.github.cinevault.player`)는 광고, 인앱 결제, 사용자 추적이 전혀 없는 완전 오픈소스 Android 로컬 및 프라이빗 네트워크 미디어 플레이어입니다. **Kotlin + Jetpack Compose + Material 3** 및 **Media3 + libmpv 듀얼 엔진** 기반으로 스마트폰과 태블릿 대형 화면 모두에 네이티브 최적화되어 있으며, 로컬 영상·USB OTG(SAF)·LAN NAS(SMB / WebDAV)·개인 클라우드·Emby / Jellyfin 서버를 지원합니다.

> **준수 안내**: Lumo는 사용자가 합법적으로 보유한 개인 미디어를 관리·재생하는 플레이어이며, 어떠한 불법 스트림이나 영상 콘텐츠도 내장·제공하지 않습니다. 아래 스크린샷에는 **Blender Foundation**의 Creative Commons 오픈 무비(CC BY 3.0 / 4.0)만 사용되었습니다.

---

## 스크린샷 (v2.5.3 실제 기기 캡처)

| 다크 테마 · 4분류 포스터 월 | 라이트 테마 · 4분류 포스터 월 | 몰입형 상세 페이지 · 다중 화질 | 미디어 소스 · 클라우드 / USB / NAS |
| :---: | :---: | :---: | :---: |
| <img src="../../docs/screenshots/phone-home-dark.png" width="200" alt="Lumo 다크 홈" /> | <img src="../../docs/screenshots/phone-home-light.png" width="200" alt="Lumo 라이트 홈" /> | <img src="../../docs/screenshots/phone-detail-dark.png" width="200" alt="Lumo 상세 페이지" /> | <img src="../../docs/screenshots/phone-sources-light.png" width="200" alt="Lumo 소스 관리" /> |

| 태블릿 가로 · 다크 2단 라이브러리 | 태블릿 가로 · 라이트 설정 및 실시간 미리보기 |
| :---: | :---: |
| <img src="../../docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo 태블릿 라이브러리" /> | <img src="../../docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo 태블릿 설정" /> |

<div align="center">
  <img src="../../docs/screenshots/player-landscape.png" width="760" alt="Lumo 가로 플레이어" />
</div>

---

## 주요 기능

- **Media3 + libmpv 듀얼 엔진 실시간 전환**: 하드웨어 디코딩, HDR / Dolby Vision 패스스루, PiP, `libass` 기반 ASS/SSA 스타일 자막 및 MKV 내장 폰트 렌더링, Jellyfin FFmpeg 오디오 디코더(AC3 / EAC3 / DTS / TrueHD / FLAC), `libmpv` GPU 색상 보정 및 HDR 톤 매핑 지원.
- **외부 디스플레이 / AR 글래스 독립 출력 (USB-C DP / HDMI)**: Android `Presentation`을 통해 외부 화면에 자막 포함 네이티브 해상도로 출력하며, 스마트폰은 OLED 절전 터치 리모컨으로 사용할 수 있습니다.
- **4분류 스마트 라이브러리 (영화 · 드라마 · 애니메이션 · 기타)**: 동일 영화의 다중 화질 버전 자동 병합, 실시간 비디오/오디오/자막 트랙 상세 정보 조회, 로컬 `.nfo` 우선 및 개인 TMDB API 키(BYOK) 메타데이터 스크래핑 지원.
- **개방형 프로토콜 & 서버리스 동기화**: 로컬 SAF / USB OTG, SMB 2/3, WebDAV, Emby / Jellyfin, `.strm`, 로컬 JSON 백업/복원 및 WebDAV 양방향 시청 기록 동기화.
- **암호화 검증 인앱 자동 업데이트 & Obtainium 지원**: 설치 전 **SHA-256 및 공식 서명 인증서 이중 검증**을 수행하며, 덮어쓰기 업데이트 시 모든 라이브러리·권한·시청 기록을 100% 보존합니다.

---

## 다운로드

[GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) 또는 [다운로드 포털](https://lange-886.github.io/Lumo/)에서 최신 APK를 다운로드하세요(대부분의 최신 기기는 **`Lumo-vX.Y.Z-arm64-v8a.apk`** 약 21 MB 권장).

- **공식 릴리스 서명 인증서 SHA-256**: `0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41`
- **라이선스**: [GNU GPL-3.0-or-later](../../LICENSE) · [서드파티 라이선스](../../THIRD_PARTY_LICENSES.md)
