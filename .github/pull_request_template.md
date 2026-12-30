## 变更说明

<!-- 简明说明本次 PR 解决的问题或新增的能力，以及受影响模块 -->

- 影响模块：`scanx-core` / `scanx-view` / `scanx-compose` / `scanx-zxingcpp` / `scanx-mlkit` / `app`
- 变更摘要：

## 验证记录

- [ ] `./gradlew :scanx-core:testDebugUnitTest` 通过
- [ ] 受影响模块的 `lintDebug` / `lintRelease` 无新增 Error
- [ ] 如涉及混淆规则、SPI 或依赖调整，已验证 `:app:assembleRelease` 与 `publishToMavenLocal`
- [ ] 如涉及对外 API 或行为变更，已同步更新 `README.md` / `MIGRATION.md`
- [ ] 未包含密钥、个人配置或无关临时文件
