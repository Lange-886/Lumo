# Contributing to Lumo

感谢你对 **Lumo** 的兴趣与贡献！本项目是一个完全纯净、开源的 Android 手机与平板私人影院播放器（`GNU GPL-3.0-or-later`）。

## 1. 开发环境准备

- **JDK 17**（推荐 Eclipse Temurin 17）
- **Android SDK**（`compileSdk = 36` / `targetSdk = 35` / `minSdk = 28`）
- 克隆仓库后，在根目录创建 `local.properties`（已被 `.gitignore` 忽略）：
  ```properties
  sdk.dir=/path/to/Android/sdk
  ```
- 运行本地验证：
  ```bash
  ./gradlew testDebugUnitTest testReleaseUnitTest lintDebug assembleDebug
  ```

## 2. 合规与代码红线

提交 PR 前请务必遵守以下原则：
1. **许可证兼容（GPL-3.0-or-later）**：所有贡献代码默认以 GNU GPL-3.0-or-later 许可发布；禁止引入与 GPL-3.0 不兼容的闭源 SDK 或专有二进制库。
2. **零盗版 / 零逆向**：严禁内置任何影视站点爬虫、盗版流媒体接口或商业网盘私有协议破解逻辑（详见 [DISCLAIMER.md](DISCLAIMER.md)）。
3. **零硬编码密钥与隐私保护**：禁止在源码或测试中提交真实 TMDB API Key、签名密钥（`*.jks`）、密码或商业追踪 SDK。
4. **数据库无损升级**：任何对 `Entities.kt` 的结构变更必须递增 `CineVaultDatabase` 版本号、提供无损 `Migration` 并提交 `app/schemas/` 导出的 Schema JSON，绝不允许破坏用户本地片库与进度。
5. **SAF / USB OTG 性能约束**：禁止使用 `DocumentFile.listFiles()` 逐项 IPC 遍历外接目录，必须沿用 `DocumentsContract.buildChildDocumentsUriUsingTree` 批量游标读取。

## 3. 提交与 PR 规范

- 推荐采用 Conventional Commits 风格：`feat:`、`fix:`、`perf:`、`refactor:`、`docs:`、`test:`、`chore:`。
- 新增解析器、更新逻辑或扫描规则时，请同步在 `app/src/test/` 补充 JVM 单元测试。
- 不要在普通功能 PR 中修改 `version.properties`；版本号递增与发布仅由维护者通过标准发布流水线执行。
