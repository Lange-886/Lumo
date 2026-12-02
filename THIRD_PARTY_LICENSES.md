# Third-Party Open Source Licenses & Attributions

**Lumo** (`io.github.cinevault.player`, formerly codenamed CineVault) is licensed under the **GNU General Public License v3.0 or later (GPL-3.0-or-later)**.

## Open-Source & Copyleft Boundary Audit

Because the distributed Android APK links strong-copyleft native multimedia libraries (`org.jellyfin.media3:media3-ffmpeg-decoder` under GPL-3.0 and `dev.jdtech.mpv:libmpv` compiled with GPL FFmpeg), **100% of the Android application Corresponding Source compiled into the APK is published under GPL-3.0-or-later** alongside every public Release tag.

## Core Third-Party Libraries

| Library | Coordinate | License | Copyleft Impact | Usage |
| :--- | :--- | :--- | :--- | :--- |
| **Jellyfin Media3 FFmpeg Decoder** | `org.jellyfin.media3:media3-ffmpeg-decoder` | **GNU GPL-3.0** | Strong copyleft (requires GPL-3.0 APK source) | Software FFmpeg audio decoding (AC3/EAC3/DTS/TrueHD/FLAC/ALAC/Opus) for Media3 |
| **libmpv for Android** | `dev.jdtech.mpv:libmpv` | **GPL-2.0+ / GPL-3.0** (FFmpeg `--enable-gpl`) | Strong copyleft (requires GPL-compatible APK source) | Secondary full-compatibility playback engine, ASS/SSA rendering, GPU color controls, HDR tone-mapping |
| **libass-android (`ass-media`)** | `io.github.peerless2012:ass-media` | MIT (wrapping ISC `libass`, MIT HarfBuzz, FTL/GPLv2 FreeType) | Permissive / GPL-3.0 compatible | Native `libass` ASS/SSA subtitle rendering & MKV embedded font extraction for Media3 |
| **AndroidX Media3 (ExoPlayer)** | `androidx.media3:*` | Apache License 2.0 | Permissive | Hardware-first video playback engine, HLS/DASH/OkHttp data sources, MediaSession |
| **SMBJ** | `com.hierynomus:smbj` | Apache License 2.0 | Permissive | SMB 2/3 client for LAN NAS browsing and streaming |
| **OkHttp** | `com.squareup.okhttp3:okhttp` | Apache License 2.0 | Permissive | WebDAV, Emby/Jellyfin, TMDB, WebDAV Sync, In-App Updater, HTTP streaming |
| **Jetpack Compose & Material 3** | `androidx.compose.*` | Apache License 2.0 | Permissive | Phone & Tablet adaptive declarative UI |
| **AndroidX Room / Core / Lifecycle / DocumentFile** | `androidx.*` | Apache License 2.0 | Permissive | Local SQLite persistence, SAF file access, `FileProvider` |
| **Coil** | `io.coil-kt:coil-compose` | Apache License 2.0 | Permissive | Asynchronous poster & backdrop image loading and caching |
| **Kotlinx Coroutines & Serialization** | `org.jetbrains.kotlinx:*` | Apache License 2.0 | Permissive | Coroutines concurrency and JSON serialization |
| **JUnit 4** (test only) | `junit:junit` | Eclipse Public License 1.0 | Test-only (not shipped in APK) | JVM unit tests |

## Metadata Service Attribution

- **The Movie Database (TMDB)**:
  > *"This product uses the TMDB API but is not endorsed or certified by TMDB."*
  Users supply their own non-commercial TMDB API key (BYOK). No personal or commercial TMDB keys are bundled in this repository.

## Open Demo Media Attribution

Optional demo stream entries included for first-run UI testing point strictly to Creative Commons open movies by **Blender Foundation** (CC BY 3.0):
- *Big Buck Bunny* (© 2008 Blender Foundation)
- *Sintel* (© 2010 Blender Foundation)
- *Tears of Steel* (© 2012 Blender Foundation)
