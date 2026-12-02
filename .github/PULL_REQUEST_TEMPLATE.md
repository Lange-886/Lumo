## 变更概述

<!-- 请简明说明本次 PR 解决的问题或新增的能力 -->

## 关联 Issue

Closes #

## 检查清单

- [ ] 已运行 `./gradlew testDebugUnitTest testReleaseUnitTest` 且全部通过
- [ ] 未提交任何 `*.jks`、`keystore.properties`、`local.properties` 或个人 TMDB API Key
- [ ] 若修改了 Room 表结构（`Entities.kt`），已递增数据库版本、补充无损 `Migration` 并导出 `app/schemas/` JSON
- [ ] 所有新增代码完全符合 GNU GPL-3.0-or-later 许可证与 [DISCLAIMER.md](DISCLAIMER.md) 合规红线
- [ ] 涉及 UI 变更时已在深色/浅色主题与手机/平板形态下验证
