<div align="center">

<img src="../../docs/assets/lumo-logo.svg" width="112" height="112" alt="Lumo Logo" />

# Lumo

**Reproductor de cine en casa de código abierto con doble motor (Media3 + libmpv) para teléfonos y tabletas Android**

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · **Español**

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0--or--later-7348C8?style=flat-square)](../../LICENSE)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](../INSTALL.md)
[![Latest Release](https://img.shields.io/github/v/release/Lange-886/Lumo?style=flat-square&color=8B63E0&label=Release)](https://github.com/Lange-886/Lumo/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Lange-886/Lumo/total?style=flat-square&color=5B4396)](https://github.com/Lange-886/Lumo/releases)

[Portal de descargas](https://lange-886.github.io/Lumo/) · [Guía de instalación](../INSTALL.md) · [Historial de cambios](../../CHANGELOG.md) · [Reportar error](https://github.com/Lange-886/Lumo/issues/new/choose)

</div>

---

**Lumo** (`io.github.cinevault.player`) es un reproductor y gestor de bibliotecas multimedia para Android totalmente de código abierto, sin anuncios, sin compras integradas y sin telemetría. Desarrollado con **Kotlin + Jetpack Compose + Material 3** y una arquitectura de **doble motor Media3 + libmpv**, está adaptado de forma nativa tanto a **teléfonos como a tabletas**, admitiendo almacenamiento local, unidades USB OTG (SAF), NAS por LAN (SMB / WebDAV), almacenamiento personal en la nube y servidores Emby / Jellyfin.

> **Aviso de cumplimiento**: Lumo es estrictamente un reproductor personal y **no incluye, aloja ni indexa ningún contenido multimedia ni enlaces piratas**. Todas las capturas muestran únicamente películas libres de **Blender Foundation** (CC BY 3.0 / 4.0).

---

## Capturas de pantalla (v2.5.16 en dispositivo real)

| Tema Oscuro · Carrusel Ambiental | Tema Claro · Brillo Pastel Dinámico | Vista inmersiva · Múltiples versiones | Fuentes · Nube, USB OTG y NAS |
| :---: | :---: | :---: | :---: |
| <img src="../../docs/screenshots/phone-home-dark.png" width="200" alt="Lumo Inicio Oscuro" /> | <img src="../../docs/screenshots/phone-home-light.png" width="200" alt="Lumo Inicio Claro" /> | <img src="../../docs/screenshots/phone-detail-dark.png" width="200" alt="Lumo Detalle" /> | <img src="../../docs/screenshots/phone-sources-light.png" width="200" alt="Lumo Fuentes" /> |

| Tableta Horizontal · Estanterías Oscuras | Tableta Horizontal · Ajustes y vista previa en vivo |
| :---: | :---: |
| <img src="../../docs/screenshots/tablet-home-dark.png" width="420" alt="Lumo Tableta Biblioteca" /> | <img src="../../docs/screenshots/tablet-settings-light.png" width="420" alt="Lumo Tableta Ajustes" /> |

<div align="center">
  <img src="../../docs/screenshots/player-landscape.png" width="760" alt="Lumo Reproductor Horizontal" />
</div>

---

## Características principales

- **Doble motor intercambiable en caliente (Media3 + libmpv)**: decodificación por hardware, HDR / Dolby Vision passthrough, Picture-in-Picture (PiP), subtítulos avanzados ASS/SSA con `libass` y fuentes integradas MKV, audio Jellyfin FFmpeg (AC3 / EAC3 / DTS / TrueHD / FLAC), barra de búfer de red dedicada y controles de color GPU + mapeo de tonos HDR con `libmpv`.
- **Perfiles duales para pantalla externa / gafas AR (USB-C DP / HDMI)**: salida nativa con subtítulos sincronizados y control remoto OLED de ahorro de energía, guardando perfiles independientes para teléfono/espejo y pantalla externa (**escala continua de 50 %–150 %**, 7 relaciones de aspecto, subtítulos de **8–72 sp** y posición vertical **0 %–100 %**).
- **Inicio ambiental inmersivo, escaneo concurrente 10× y bóveda permanente de pósteres**: carrusel a pantalla completa con color ambiental dinámico, estanterías horizontales reordenables mediante arrastrar y soltar, **Bóveda Permanente de Pósteres** (reutilización instantánea sin volver a descargar), proxy personalizado de TMDB con fotogramas 16:9 de episodios y **renombrado no destructivo + emparejamiento exacto de temporada/episodio** sin modificar archivos originales.
- **Protocolos abiertos, aceleración en la nube y respaldo sin servidor**: SAF / USB OTG, SMB 2/3, WebDAV, Emby / Jellyfin, `.strm`, montaje multicarpeta en nubes personales con proxy local de precarga por bloques, copia de seguridad local en JSON y sincronización bidireccional vía WebDAV.
- **Actualizador integrado con verificación criptográfica y soporte para Obtainium**: verifica localmente **SHA-256 y certificado oficial de firma** antes de instalar, preservando al 100 % la biblioteca y el progreso al actualizar.

---

## Descarga

Descarga el APK oficial desde [GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) o el [Portal de descargas](https://lange-886.github.io/Lumo/) (para la mayoría de dispositivos modernos, elige **`Lumo-vX.Y.Z-arm64-v8a.apk`**, ~21 MB).

- **Huella SHA-256 del certificado oficial**: `0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41`
- **Licencia**: [GNU GPL-3.0-or-later](../../LICENSE) · [Licencias de terceros](../../THIRD_PARTY_LICENSES.md)
