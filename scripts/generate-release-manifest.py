#!/usr/bin/env python3
"""
Deterministic release packager & manifest generator for Lumo Android Player.
Used both locally and inside GitHub Actions so CI behavior is 100% reproducible.
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import pathlib
import re
import shutil
import sys
from typing import Any

DEFAULT_CN_MIRRORS = [
    "https://gh-proxy.org/",
    "https://ghfast.top/",
    "https://hk.gh-proxy.org/",
]

ABI_ORDER = ["arm64-v8a", "armeabi-v7a", "x86_64", "universal"]


def sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest().lower()


def infer_abi(filename: str) -> str:
    lower = filename.lower()
    if "arm64-v8a" in lower:
        return "arm64-v8a"
    if "armeabi-v7a" in lower:
        return "armeabi-v7a"
    if "x86_64" in lower:
        return "x86_64"
    if "universal" in lower:
        return "universal"
    return "universal"


def extract_changelog_section(changelog_path: pathlib.Path, version_name: str) -> str:
    if not changelog_path.exists():
        return ""
    text = changelog_path.read_text(encoding="utf-8")
    pattern = re.compile(
        rf"^##\s+\[?v?{re.escape(version_name)}\]?[^\n]*\n(.*?)(?=^##\s+|\Z)",
        flags=re.M | re.S,
    )
    m = pattern.search(text)
    return m.group(1).strip() if m else ""


def format_mb(size_bytes: int) -> str:
    return f"{size_bytes / (1024 * 1024):.1f} MB"


def build_obtainium_config(repo_slug: str) -> dict[str, Any]:
    repo_url = f"https://github.com/{repo_slug}" if repo_slug else "https://github.com/OWNER/Lumo"
    additional_settings = {
        "includePrereleases": False,
        "fallbackToOlderReleases": True,
        "filterReleaseTitlesByRegEx": "",
        "filterReleaseNotesByRegEx": "",
        "verifyLatestTag": False,
        "dontSortReleasesList": False,
        "useLatestAssetDateAsReleaseDate": False,
        "trackOnly": False,
        "versionExtractionRegEx": "",
        "matchGroupToUse": "",
        "versionDetection": True,
        "releaseDateAsVersion": False,
        "useVersionCodeAsOSVersion": False,
        "apkFilterRegEx": r"Lumo-v.*-(arm64-v8a|armeabi-v7a|x86_64|universal)\.apk$",
        "invertAPKFilter": False,
        "autoApkFilterByArch": True,
        "appName": "Lumo",
        "shizukuPretendToBeGooglePlay": False,
        "exemptFromBackgroundUpdates": False,
        "skipUpdateNotifications": False,
        "about": "Lumo 开源双内核本地/NAS 影院播放器 (GPL-3.0)",
    }
    return {
        "id": "io.github.cinevault.player",
        "url": repo_url,
        "author": repo_slug.split("/")[0] if "/" in repo_slug else "OWNER",
        "name": "Lumo",
        "preferredApkIndex": 0,
        "additionalSettings": json.dumps(additional_settings, ensure_ascii=False),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Package Lumo Release APKs and generate manifests")
    parser.add_argument("--apk-dir", required=True, help="Directory containing built release APKs")
    parser.add_argument("--out-dir", required=True, help="Output directory for canonical release artifacts")
    parser.add_argument("--version-code", required=True, type=int)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--tag-name", default="")
    parser.add_argument("--repo-slug", default="", help="Public GitHub repo slug (owner/repo)")
    parser.add_argument("--signing-cert-sha256", default="")
    parser.add_argument("--channel", default="stable", choices=["stable", "prerelease"])
    parser.add_argument("--changelog-file", default="CHANGELOG.md")
    parser.add_argument("--release-notes-override", default="")
    parser.add_argument("--existing-history", default="", help="Optional path to existing releases.json")
    parser.add_argument("--recalled-codes", default="", help="Comma-separated recalled versionCodes")
    args = parser.parse_args()

    apk_dir = pathlib.Path(args.apk_dir)
    out_dir = pathlib.Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    version_name = args.version_name.lstrip("vV")
    tag_name = args.tag_name or f"v{version_name}"
    repo_slug = args.repo_slug.strip().strip("/")
    cert_sha = args.signing_cert_sha256.strip().lower()
    published_at = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    raw_apks = sorted(
        p for p in apk_dir.rglob("*.apk") if not p.name.endswith("-unsigned.apk")
    )
    if not raw_apks:
        print(f"Error: No signed .apk files found under {apk_dir}", file=sys.stderr)
        return 1

    assets_by_abi: dict[str, dict[str, Any]] = {}
    for src in raw_apks:
        abi = infer_abi(src.name)
        canonical_name = f"Lumo-v{version_name}-{abi}.apk"
        dst = out_dir / canonical_name
        shutil.copy2(src, dst)
        digest = sha256_file(dst)
        size_bytes = dst.stat().st_size
        download_url = (
            f"https://github.com/{repo_slug}/releases/download/{tag_name}/{canonical_name}"
            if repo_slug
            else f"./{canonical_name}"
        )
        assets_by_abi[abi] = {
            "abi": abi,
            "fileName": canonical_name,
            "sizeBytes": size_bytes,
            "sha256": digest,
            "downloadUrl": download_url,
        }

    ordered_assets = [assets_by_abi[a] for a in ABI_ORDER if a in assets_by_abi]
    for abi, item in assets_by_abi.items():
        if abi not in ABI_ORDER:
            ordered_assets.append(item)

    sha_lines = [f"{a['sha256']}  {a['fileName']}" for a in ordered_assets]
    (out_dir / "SHA256SUMS.txt").write_text("\n".join(sha_lines) + "\n", encoding="utf-8")

    changelog = args.release_notes_override.strip() or extract_changelog_section(
        pathlib.Path(args.changelog_file), version_name
    )
    if not changelog:
        changelog = "- 性能优化与稳定性改进，覆盖更新完整保留片库、U 盘授权与观看进度。"

    recalled_codes = [
        int(x.strip()) for x in args.recalled_codes.split(",") if x.strip().isdigit()
    ]
    release_url = (
        f"https://github.com/{repo_slug}/releases/tag/{tag_name}" if repo_slug else ""
    )

    manifest = {
        "schemaVersion": 1,
        "channel": args.channel,
        "versionCode": args.version_code,
        "versionName": version_name,
        "tagName": tag_name,
        "publishedAt": published_at,
        "minSdk": 28,
        "releaseUrl": release_url,
        "changelog": changelog,
        "signingCertSha256": cert_sha,
        "recalledVersionCodes": recalled_codes,
        "mirrorPrefixes": DEFAULT_CN_MIRRORS,
        "assets": ordered_assets,
    }
    (out_dir / "update.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    # Update historical releases index (stable releases)
    history: list[dict[str, Any]] = []
    if args.existing_history:
        hp = pathlib.Path(args.existing_history)
        if hp.exists():
            try:
                loaded = json.loads(hp.read_text(encoding="utf-8"))
                if isinstance(loaded, dict) and isinstance(loaded.get("releases"), list):
                    history = loaded["releases"]
                elif isinstance(loaded, list):
                    history = loaded
            except Exception:
                history = []

    history = [r for r in history if r.get("tagName") != tag_name]
    if args.channel == "stable":
        history.insert(0, manifest)
    releases_index = {
        "schemaVersion": 1,
        "updatedAt": published_at,
        "latestTag": tag_name if args.channel == "stable" else (history[0]["tagName"] if history else tag_name),
        "recalledVersionCodes": recalled_codes,
        "releases": history[:30],
    }
    (out_dir / "releases.json").write_text(
        json.dumps(releases_index, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    # Obtainium config
    obtainium = build_obtainium_config(repo_slug)
    (out_dir / "obtainium.json").write_text(
        json.dumps(obtainium, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    # Generate rich Markdown release notes with structured metadata comments for GitHub API fallback
    abi_rows = []
    abi_desc = {
        "arm64-v8a": "现代 64 位 Android 手机/平板（**绝大多数用户推荐，体积最小**）",
        "armeabi-v7a": "老款 32 位 ARM Android 设备 / 部分电视盒子",
        "x86_64": "Android 模拟器 / x86_64 平板或 ChromeOS",
        "universal": "全架构通用包（不确定设备架构时选择）",
    }
    for a in ordered_assets:
        abi_rows.append(
            f"| `{a['fileName']}` | `{a['abi']}` | {format_mb(a['sizeBytes'])} | {abi_desc.get(a['abi'], '')} |"
        )

    cert_colon = ":".join(cert_sha[i : i + 2].upper() for i in range(0, len(cert_sha), 2)) if len(cert_sha) == 64 else "N/A"
    mirror_hint = ""
    if repo_slug:
        first_arm64 = next((a for a in ordered_assets if a["abi"] == "arm64-v8a"), ordered_assets[0])
        mirror_hint = (
            f"\n### 中国大陆高速下载提示\n"
            f"- 推荐直接在 Lumo App 内「设置 → 检查更新与关于 Lumo」自动优选加速节点下载并自动完成 **SHA-256 + 签名证书双校验**。\n"
            f"- 浏览器手动加速示例：`https://gh-proxy.org/{first_arm64['downloadUrl']}`\n"
            f"- 支持 **Obtainium** 自动追踪更新（已自动匹配 `arm64-v8a` / `universal` 架构包）。\n"
        )

    notes_md = "\n".join(
        [
            f"<!-- lumo:versionCode={args.version_code} -->",
            f"<!-- lumo:signingCertSha256={cert_sha} -->",
            f"## Lumo {tag_name} (Build {args.version_code})",
            "",
            changelog,
            "",
            "### 安装包架构选择",
            "",
            "| 文件名 | 架构 (ABI) | 大小 | 适用设备 |",
            "| :--- | :--- | :--- | :--- |",
            *abi_rows,
            "",
            "> **覆盖更新说明**：同一正式签名通道内直接安装新版本，将**完整保留**已挂载的 U 盘/NAS 媒体源、片库海报与播放进度。若你此前安装过早期 Debug 测试版，首次切换至正式签名版需先通过 WebDAV 同步进度后卸载旧版再安装。",
            mirror_hint,
            "### SHA-256 完整性与签名校验",
            "",
            f"- **正式发布签名证书 SHA-256**：`{cert_colon}`",
            "",
            "```text",
            *sha_lines,
            "```",
            "",
            "---",
            "*Licensed under GNU GPL-3.0-or-later · Zero ads · Zero telemetry · BYOK TMDB.*",
        ]
    )
    (out_dir / "release-notes.md").write_text(notes_md + "\n", encoding="utf-8")

    print(f"Packaged {len(ordered_assets)} APK(s) into {out_dir}")
    for a in ordered_assets:
        print(f"  - {a['fileName']} ({format_mb(a['sizeBytes'])}) sha256={a['sha256'][:16]}...")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
