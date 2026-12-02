# 安装、更新、校验与回退指南

本指南涵盖 Lumo 的安装、架构选择、中国大陆稳定下载、Obtainium 自动更新、安装包安全校验以及版本回退方法。

---

## 1. 如何选择安装包（ABI）

在 [GitHub Releases](https://github.com/Lange-886/Lumo/releases/latest) 或 [Lumo 下载门户](https://Lange-886.github.io/Lumo/) 中，每个正式版均提供 4 个 APK：

1. **`Lumo-vX.Y.Z-arm64-v8a.apk`（首选）**：适用于 2018 年以后的几乎所有 Android 手机和平板，经 R8 优化后下载体积仅约 **21 MB**（较全架构通用包缩减 ~65%）。
2. **`Lumo-vX.Y.Z-armeabi-v7a.apk`**：适用于较老的 32 位 ARM 手机或低配电视盒子。
3. **`Lumo-vX.Y.Z-x86_64.apk`**：适用于 Android Studio 模拟器、WSA、ChromeOS 或 x86 平板。
4. **`Lumo-vX.Y.Z-universal.apk`**：包含全部架构，不确定设备类型时直接安装即可。

> 如安装时系统提示“应用与手机不兼容（INSTALL_FAILED_NO_MATCHING_ABIS）”，换用 `universal` 包即可。

---

## 2. 中国大陆用户稳定下载与自动更新

Lumo 的自动更新与分发体系完全零服务器、零成本，同时针对中国大陆网络环境做了多层优化：

1. **元数据检查（无 GitHub API 限流）**：App 内按顺序自动探测：
   - `fastly.jsdelivr.net` 静态清单（`update.json`）
   - `cdn.jsdelivr.net` 静态清单
   - `GitHub Pages` 官方静态清单
   - `api.github.com/repos/.../releases/latest` 官方兜底
2. **APK 下载线路优选**：
   - 默认模式为 **「自动优选（国内镜像 + GitHub 兜底）」**，当某个镜像超时或返回异常时自动切换下一个节点并最终回退 GitHub 官方直连。
   - 你也可以在 **「设置 → 检查更新与关于 Lumo → 更新下载线路」** 中选择「自定义加速代理」（例如填写自建 Cloudflare Workers 代理前缀 `https://your-worker.workers.dev/`）。
3. **绝对安全原则（信任数学而非镜像）**：
   - 无论安装包来自哪个镜像节点，App 在调用系统安装器前均会在本地执行**双层校验**：
     1. 流式计算完整文件的 **SHA-256**，必须与官方清单完全一致；
     2. 读取 APK 内部签名证书，必须与当前已安装正式版及内置官方证书指纹一致。
   - 任何不匹配的文件都会被立即删除并拦截安装。

---

## 3. Obtainium 自动更新配置

[Obtainium](https://github.com/ImranR98/Obtainium) 可让你直接从 GitHub Releases 自动追踪并更新开源 Android 应用。

### 一键导入方式
1. 下载本仓库提供的配置文件：[docs/obtainium.json](obtainium.json)（或下载门户页中的 `obtainium.json`）。
2. 打开 Obtainium → **导入 / 导出** → 选择导入 JSON 配置即可完成添加。

### 手动添加方式
- **App 来源 URL**：`https://github.com/Lange-886/Lumo`
- **包含预发布版本（Pre-releases）**：关闭（仅追踪正式稳定版）
- **按 CPU 架构自动筛选 APK**：开启
- **APK 文件名筛选正则（可选）**：
  ```regex
  Lumo-v.*-(arm64-v8a|armeabi-v7a|x86_64|universal)\.apk$
  ```

---

## 4. 覆盖升级与数据保留说明

- **正式版 → 更高正式版**：直接安装覆盖即可，Android 系统与 Lumo Room 数据库迁移机制会 **100% 保留**：
  - 所有已添加的本地 U 盘/文件夹（SAF 持久化授权）、SMB / WebDAV / Emby / Jellyfin 来源
  - 刮削后的海报墙数据、收藏夹与播放进度
  - 全部播放器、字幕样式、主题与 TMDB / WebDAV 同步配置
- **从早期 Debug 测试版首次迁移至正式版**：
  - 早期 Debug 版本使用调试签名，而正式版使用独立 Release 密钥签名，Android 系统不允许不同签名直接覆盖。
  - 建议先在旧版「设置 → WebDAV 同步」备份观看进度与收藏，卸载旧版后再安装正式版并同步恢复。此后所有正式版均可永久无损覆盖更新。

---

## 5. 手动验证安装包 SHA-256 与签名证书

从 Releases 下载 `SHA256SUMS.txt` 与对应 APK 后，可在电脑终端校验：

```bash
# 1. 校验文件 SHA-256（macOS / Linux）
shasum -a 256 -c SHA256SUMS.txt --ignore-missing   # macOS
sha256sum -c SHA256SUMS.txt --ignore-missing       # Linux

# 2. 校验 APK 签名证书指纹（需安装 Android build-tools）
apksigner verify --verbose --print-certs Lumo-v2.4.0-arm64-v8a.apk
```

核对输出中的 `Signer #1 certificate SHA-256 digest` 与官方唯一正式证书一致：

```text
0e852f5d26fb3d5c03a4c52edd257b08c7f01cb98b9f62cbeed7f5e7bac00941
```

---

## 6. 历史版本下载与回退

- 所有历史正式版均永久归档在 [GitHub Releases](https://github.com/Lange-886/Lumo/releases) 与 [下载门户历史列表](https://Lange-886.github.io/Lumo/)。
- **Android 降级限制说明**：Android 系统默认不允许将较低 `versionCode` 的旧版本直接覆盖高版本。
  - 若需要降级回旧版：请先通过 **WebDAV 进度同步** 保存观看记录，卸载当前版本后安装目标历史版，再从 WebDAV 拉取恢复进度。
  - 若遇到紧急回归缺陷，维护团队会通过回滚工作流立即停止问题版本推送，并尽快发布递增 `versionCode` 的热修版（如 `v2.4.2`），让受影响用户直接**无损覆盖升级**修复。
