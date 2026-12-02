# Security Policy

## 支持的版本

Lumo 仅对当前最新的 **Stable Release** 提供安全更新与漏洞修复。建议通过 App 内自动更新或 Obtainium 保持最新版本。

## 官方发布包验证

为防范第三方镜像或网络中间人篡改风险，请始终验证以下唯一官方 Release 签名证书 SHA-256 指纹：

```text
0E:85:2F:5D:26:FB:3D:5C:03:A4:C5:2E:DD:25:7B:08:C7:F0:1C:B9:8B:9F:62:CB:EE:D7:F5:E7:BA:C0:09:41
```

- Lumo 内置更新器在每次下载完成后都会自动校验 **SHA-256 摘要** 与 **APK 签名证书**；任一校验失败将立即删除临时文件并阻止安装。
- 手动校验方法见 [docs/INSTALL.md](docs/INSTALL.md#5-手动验证安装包-sha-256-与签名证书)。

## 安全与隐私承诺

- **零外部遥测**：Lumo 不集成任何广告 SDK、崩溃商业统计或设备指纹采集模块。
- **凭据本地存储**：用户自行填写的 SMB / WebDAV / Emby / Jellyfin 密码及个人 TMDB API Key 仅存储于本机应用私有目录，不会上传至任何开发者服务器。
- **最小权限原则**：仅使用 Android SAF 与标准媒体权限，不申请 `MANAGE_EXTERNAL_STORAGE` 全局存储权限。

## 报告安全漏洞

如你发现可能影响用户安全的问题（例如更新校验绕过、本地 HTTP 代理暴露、敏感凭据泄露等）：
1. **请勿直接在公开 Issue 中披露未修复的利用细节**。
2. 请通过 GitHub 仓库的 **Security → Advisories → Report a vulnerability** 私密提交漏洞报告，附带复现步骤与影响范围。
3. 维护者将在确认后尽快评估并发布带独立 `versionCode` 的安全修复版本，并在 `CHANGELOG.md` 中说明。
