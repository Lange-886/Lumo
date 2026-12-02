# AGENTS.md — Lumo Android Player 工程开发、发布与长期维护规范

本文档为 **Lumo**（`io.github.cinevault.player`）的权威工程规范，面向所有人类维护者与 AI 编程助手，覆盖架构红线、开源合规边界、版本管理、密钥安全、CI/CD 审批发布、失败重试及紧急回滚 SOP。

---

## 1. 项目概览与架构不变量

- **应用名称 / 包名**：`Lumo` / `io.github.cinevault.player`（Debug 构建带后缀 `io.github.cinevault.player.debug`，名称 `Lumo Debug`，支持与正式版同机共存）。
- **SDK 目标**：`minSdk = 28`（Android 9.0+），`targetSdk = 35`，`compileSdk = 36`，JDK 17，Gradle 8.11.1，AGP 8.9.1。
- **核心架构**：Kotlin + Jetpack Compose + Material 3 + Room + Media3 (`ass-media` + Jellyfin FFmpeg) + `libmpv` 双内核 + OkHttp + SMBJ + Coil。

### 不可违背的工程铁律
1. **无损升级与用户数据保护（最高优先级）**：
   - `CineVaultDatabase` 启用 `exportSchema = true`（导出目录 `app/schemas/`），**严禁恢复 `fallbackToDestructiveMigration`**。
   - 任何对 `Entities.kt` 的字段或索引修改，必须同步递增 `@Database(version = N)`、提供完整无损 `MIGRATION_(N-1)_N` 并提交对应 Schema JSON，确保真机覆盖安装 100% 保留片库、外接 U 盘 SAF 持久化授权与播放进度。
   - `AppSettings`（JSON 持久化于 `SharedPreferences`）新增字段必须带默认值，严禁删除或修改既有字段类型导致旧用户配置反序列化失败。
2. **SAF / USB OTG 扫描规范**：
   - 严禁使用 `DocumentFile.listFiles()` 逐项 IPC；必须保持 `DocumentsContract.buildChildDocumentsUriUsingTree` 单次 `Cursor` 批量读取。
   - 过滤 `.` 开头隐藏文件（尤其是 macOS `._*` 4 KB AppleDouble 文件）与 `< 128 KB` 的非 `.strm` 碎片；BDRip 花絮特典归入 `Season 0`。
3. **Coil 硬件位图采样防崩溃**：
   - 凡需要从 Coil 返回的 `Bitmap` 调用 `getPixel` 提取主色调的场景，必须显式设置 `.allowHardware(false)`。
4. **版本号动态读取**：
   - 严禁在 UI 或业务逻辑中硬编码版本号字符串；统一读取 `BuildConfig.VERSION_NAME`、`BuildConfig.VERSION_CODE` 与 `BuildConfig.BUILD_COMMIT_SHA`。

---

## 2. 开源与闭源边界（GPL-3.0 合规矩阵）

由于分发的 APK 链接了 **GPL-3.0** 的 `org.jellyfin.media3:media3-ffmpeg-decoder` 与 **GPL** 配置编译的 `dev.jdtech.mpv:libmpv`，本项目受强 Copyleft 约束：

| 资产类别 | 必须开源（公开仓） | 保持私有（仅本地 / 私有开发仓） | 说明 |
| :--- | :---: | :---: | :--- |
| `app/src/main/**`、`app/src/test/**`、`app/schemas/**` | ✅ | ✅ | 属于 GPL-3.0 Corresponding Source，随每个公开 Release Tag 同步公开 |
| `build.gradle.kts`、`settings.gradle.kts`、`gradle/**`、`version.properties`、`app/proguard-rules.pro` | ✅ | ✅ | 完整可复现构建所需脚本与配置 |
| `LICENSE`、`THIRD_PARTY_LICENSES.md`、`DISCLAIMER.md`、`README.md`、`CHANGELOG.md`、`docs/**` | ✅ | ✅ | 公开文档、安装教程、合规声明与 Obtainium 配置 |
| `.github/workflows/ci.yml`、Issue/PR 模板 | ✅ | ✅ | 公开社区 CI 与问题反馈机制 |
| `.agents/**`（AI 规则与私有网盘自动上传 Skill/FID） | ❌ | ✅ | 内部运营与自动化脚本，通过 `.public-sync-exclude` 严格隔离 |
| `PROJECT_CONTEXT_EXPORT.md`、`lumo-demo.html`、内部草稿与未发布实验分支 | ❌ | ✅ | 内部设计上下文与原型，不进入公开仓 |
| `.github/workflows/release.yml`、`rollback.yml`、`sync-docs.yml`、`scripts/bootstrap-github.sh` | ❌ | ✅ | 私有仓发布与跨仓同步编排，不暴露于公开仓 |
| `*.jks`、`keystore.properties`、`local.properties`、`secrets.env`、`*.base64`、`*.enc` | ❌ | ❌（**禁止入库**） | 仅存在于本机加密保险库 `~/.lumo-signing/` 与 GitHub Secrets |

> **若未来需要彻底闭源商业化**：必须完整移除 `org.jellyfin.media3:media3-ffmpeg-decoder` 与 GPL 构建的 `dev.jdtech.mpv:libmpv`，改用纯 LGPL 编译产物（不含 `--enable-gpl`）并满足 LGPL 动态重链接义务，或仅保留纯 Media3（Apache-2.0）。在当前双内核架构下，切勿仅公开 APK 而隐藏客户端源码。

---

## 3. 双仓库架构与零成本分发体系

- **私有开发仓库（Private Dev Repo，如 `<owner>/lumo-player-dev`）**：
  - 日常开发、分支合并、CI 验证、签名打包、R8 `mapping.txt` 私有归档、内部 `.agents/` 工具链。
  - 保存全部 GitHub Secrets 与 `production-release` 人工审批环境。
- **公开发布仓库（Public Release Repo，如 `<owner>/Lumo`）**：
  - 仅在正式版通过测试并获人工批准后，由 `release.yml` 自动同步洁净 GPL-3.0 源码、打正式 Tag、发布 GitHub Releases 与更新 `gh-pages`。
  - **GitHub Pages (`gh-pages`)** 零成本托管静态下载门户 `index.html`、`update.json`、`releases.json` 与 `obtainium.json`。
  - **中国大陆稳定访问方案**：App 内更新按 `fastly.jsdelivr.net` → `cdn.jsdelivr.net` → `GitHub Pages` → `api.github.com` 顺次获取清单（避开 GitHub API 60次/小时限流）；APK 下载支持 `update.json` 动态下发的加速镜像池 + 用户自定义代理 + 官方直连兜底，并在本地强制校验 **SHA-256 + 签名证书**。

---

## 4. 版本号、Changelog 与分支管理规范

1. **单一真相源**：版本号集中定义在根目录 [`version.properties`](version.properties)：
   - `VERSION_CODE`：严格单调递增整数（每次可发布构建必须 `+1`，严禁复用或回退）。
   - `VERSION_NAME`：语义化版本 `MAJOR.MINOR.PATCH`（预发布版为 `X.Y.Z-rc.N` / `X.Y.Z-beta.N`）：
     - Bug 修复 / 细节优化：`./scripts/bump-version.sh patch`
     - 新功能 / 明显 UI 改版：`./scripts/bump-version.sh minor`
     - 架构级大版本：`./scripts/bump-version.sh major`
2. **更新日志强制校验**：`release.yml` 会强制校验 `CHANGELOG.md` 中存在对应的 `## [vX.Y.Z]` 章节，否则拒绝构建。
3. **分支策略**：
   - `main`：始终保持可随时发布状态，只允许通过 CI 校验的提交合入。
   - `feat/*`、`fix/*`、`hotfix/*`：日常开发或紧急修复分支。

---

## 5. 开发、测试与本地验证命令

```bash
# 1. 运行全量 Debug + Release 单元测试（任何发布前必过）
./gradlew testDebugUnitTest testReleaseUnitTest --stacktrace

# 2. 运行 Android Lint 检查
./gradlew lintDebug

# 3. 本地构建正式签名分包 APK（arm64-v8a / armeabi-v7a / x86_64 / universal）
./gradlew assembleRelease

# 4. 打包规范命名产物并生成 SHA256SUMS / update.json / release-notes.md / obtainium.json
python3 scripts/generate-release-manifest.py \
  --apk-dir app/build/outputs/apk/release \
  --out-dir dist/release \
  --version-code "$(grep '^VERSION_CODE=' version.properties | cut -d= -f2)" \
  --version-name "$(grep '^VERSION_NAME=' version.properties | cut -d= -f2)" \
  --repo-slug "$(grep '^GITHUB_RELEASE_REPO=' version.properties | cut -d= -f2)" \
  --signing-cert-sha256 "$(grep '^RELEASE_CERT_SHA256=' version.properties | cut -d= -f2)"

# 5. 强校验所有 APK 的 v2+v3 签名证书与 SHA-256
./scripts/verify-release-apks.sh dist/release

# 6. 演练洁净 GPL-3.0 公开源码导出（确认零私密文件泄露）
./scripts/sync-to-public.sh --export-dir /tmp/lumo-public-check
```

---

## 6. 正式发布 SOP（测试门禁 + 人工审批门禁）

1. 在私有开发仓执行 `./scripts/bump-version.sh [patch|minor|major]`，完善 `CHANGELOG.md` 的 `## [vX.Y.Z]` 更新日志并提交推送至 `main`。
2. 在私有开发仓 GitHub Actions 手动触发 **`Release Pipeline`**：
   - 先使用默认 `confirm_publish = STAGE_ONLY`（或推送匹配 Tag `vX.Y.Z`）跑完阶段 1 测试、签名与校验，下载私有 Artifact 真机预检；
   - 确认无误后，选择 `confirm_publish = APPROVE_PUBLIC_RELEASE` 与目标 `channel`（`stable` 或 `prerelease`）触发正式发布（若启用了 GitHub Pro 环境审阅者，还会额外在 `production-release` 环境暂停等待二次点击 **Approve and deploy**）。
3. **阶段 1（自动门禁 `verify-and-build`）**：
   - 校验 `version.properties` 与 `CHANGELOG.md` 一致性；
   - 运行 `testDebugUnitTest` + `testReleaseUnitTest`（任一失败直接终止）；
   - 解码 Secrets 签名密钥、构建 R8 优化后的 4 档正式 APK 并立即销毁临时密钥；
   - 运行 `apksigner verify` 与 `sha256sum -c` 双重校验；
   - 上传候选 APK 与 `release-notes.md` 为私有 Artifact 供真机预检。
4. **阶段 2（人工审批 `publish-release`）**：
   - 工作流在受保护环境 **`production-release`** 自动暂停，等待项目所有者点击 **Review deployments → Approve and deploy**。
   - 批准后自动同步洁净 GPL 源码与 Tag 至公开仓、发布 GitHub Release、更新 `gh-pages`（`update.json` / `releases.json` / `obtainium.json` / `index.html`）并在私有仓归档 R8 `mapping.txt`。

---

## 7. 密钥安全管理与灾备恢复 SOP

- **主密钥位置（严禁放入 Git 仓库）**：`~/.lumo-signing/lumo-release.jks`（PKCS12，RSA 4096-bit，有效期 25 年，权限 `chmod 600`）。
- **公开发布证书指纹（非机密，可公开核验）**：
  - `0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41`
- **3-2-1 离线备份要求**：
  1. 本机安全保险库：`~/.lumo-signing/lumo-release.jks` 与加密备份 `~/.lumo-signing/lumo-release-backup.tar.gz.enc`（AES-256-CBC + PBKDF2 600,000 次迭代）。
  2. 密码管理器（1Password / Bitwarden / Apple 密码）：保存 `secrets.env` 中的 `LUMO_KEYSTORE_PASSWORD` / `LUMO_KEY_ALIAS` / `LUMO_KEY_PASSWORD` 及加密压缩包附件。
  3. 离线物理介质（加密 U 盘或私有冷备盘）：保存 `lumo-release-backup.tar.gz.enc`（与密码分离存放）。
- **解密恢复命令**：
  ```bash
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
    -in lumo-release-backup.tar.gz.enc | tar -xzf -
  ```
- **GitHub Secrets 最小权限原则**：
  - `RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` 仅存于私有开发仓。
  - `PUBLIC_REPO_SYNC_TOKEN` 必须使用 Fine-Grained PAT，作用域仅限公开仓单一仓库，权限仅授予 `Contents: Read and write`（定期轮换）。
- **严禁丢失或随意更换 Release 密钥**：一旦更换密钥，所有现存用户将无法直接覆盖升级（会触发 Android 签名冲突）。

---

## 8. 异常处理、构建失败重试与紧急回滚 SOP

### 8.1 构建或发布失败重试
- **阶段 1（测试/编译失败）**：查看 Actions 上传的 `ci-reports-*` 测试报告与日志，修复代码后重新提交，**不要绕过单元测试**。
- **阶段 2（发布中途遇 GitHub API 5xx / 网络波动失败）**：`publish-release` 已针对 Tag 推送、`gh release upload --clobber` 与 `gh-pages` 提交做了幂等设计，直接点击 GitHub Actions 的 **Re-run failed jobs** 即可安全续跑，不会产生重复或损坏资产。

### 8.2 紧急版本回滚与热修（两步法）
当已发布的某正式版（例如 `v2.4.1`，Build 7）出现严重回归问题时：
1. **立即止损（1 分钟内阻止新用户升级到问题版本）**：
   - 在私有开发仓触发 **`Emergency Version Rollback` (`rollback.yml`)**，填写：
     - `target_tag`: 上一个稳定版（如 `v2.4.0`）
     - `bad_tag`: 问题版本（如 `v2.4.1`）
     - `bad_version_code`: `7`
     - `bad_release_action`: 推荐 `mark_prerelease`（保留历史链接同时取消 `Latest` 并置顶撤回警示）
   - 经 `production-release` 人工批准后，公开仓 `Latest` 标签与 `gh-pages/update.json` 会立即切回 `v2.4.0`，且 `recalledVersionCodes` 会包含 `7`。
2. **前向热修（解救已安装问题版本的用户）**：
   - 因 Android 系统禁止低 `versionCode` 覆盖高 `versionCode`，针对已经升级到 Build 7 的用户，需在 Git 中 `git revert` 问题提交、执行 `./scripts/bump-version.sh patch`（生成 `v2.4.2`，Build 8），然后走标准 `release.yml` 发布——已中招用户即可直接无损覆盖升级至 Build 8！

### 8.3 国内镜像节点维护（免发版热更新）
- 若 `DEFAULT_CN_MIRRORS` 中某个公开加速代理不可用，无需立刻发新版 App：只需在 `scripts/generate-release-manifest.py` 更新 `DEFAULT_CN_MIRRORS`（或直接修改公开仓 `gh-pages` 分支下的 `update.json` 中的 `mirrorPrefixes` 数组），所有已安装 App 下次检查更新时即自动切换到新镜像列表；若全部镜像不可用，客户端会自动无缝回退至 GitHub 官方直连。
