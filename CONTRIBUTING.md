# 分支管理与贡献规范

本仓库采用 **精简主干开发（Trunk-Based Development）+ `2.x` 归档分支 + Tag 驱动发版** 模式，不维护长期 `develop` 分支。

---

## 1. 分支模型

### 常驻分支（仅 2 条）

| 分支 | 定位 | 规则 |
| :--- | :--- | :--- |
| `master` | 3.x 唯一开发与发布主干，随时可构建、可测试、通过 CI | 禁止强推与删除；合入前必须通过 CI 检查 |
| `2.x` | 2.x 历史归档与应急维护分支 | 仅收严重 bugfix，不合入新功能；禁止强推与删除 |

### 短期工作分支（合并后立即删除）

统一从 `master` 拉出（2.x 应急修复从 `2.x` 拉出），按变更类型命名：

- `feat/<topic>`：新特性与较大改造（如 `feat/v3`、`feat/multi-barcode`）
- `fix/<topic>`：缺陷修复（如 `fix/mlkit-roi-mapping`）
- `refactor/<topic>`：不改变外部行为的重构
- `build/<topic>`：Gradle / 依赖 / 发布与 CI 调整
- `docs/<topic>`：文档更新
- `chore/<topic>`：杂项维护与清理
- `release/<version>`：仅在发版前需要独立收口（如 RC 验证、更新日志）时按需创建，发布后合回 `master` 并删除

---

## 2. 提交规范（Conventional Commits）

所有提交统一使用 `<type>(<scope>): <subject>` 格式（`<scope>` 可选）：

- `type`：`feat` / `fix` / `refactor` / `perf` / `test` / `build` / `ci` / `docs` / `chore`
- `scope`：推荐对应模块名，如 `core`、`view`、`compose`、`zxingcpp`、`mlkit`、`sample`、`repo`

示例：

```text
feat(compose): add pinch-to-zoom and tap-to-focus gestures
fix(core): clamp ROI bounds when preview size differs from screen
build: upgrade CameraX to 1.5.3
```

原则：
- **小步原子提交**：一次提交只做一件事，不把功能改动、格式化与无关清理混在一个 commit 里；
- 禁止提交签名私钥（`.jks` / `.keystore`）、个人凭证、构建产物（`.apk` / `.aab`）与大型无用媒体文件。

---

## 3. PR 与合并策略

1. 所有变更优先通过短期分支提交 Pull Request 到 `master`，等待 `Android CI` 全部通过；
2. 合并方式约定：
   - 已经按模块/阶段整理好原子 commit 的功能分支：使用 **Rebase and merge**（大里程碑如 `feat/v3` 可用 **Create a merge commit** 保留里程碑）；
   - 零散修复或社区小改动 PR：使用 **Squash and merge**，保持主干历史线性简洁；
3. 合并完成后及时删除源分支。

---

## 4. 版本号与发版流程

- **开发态与发布态严格分离**：
  - 平时在 `master` 和短期分支上，`gradle.properties` 中 `VERSION_NAME` 保持 `-SNAPSHOT` 后缀（例如 `3.0.0-SNAPSHOT`）；
  - 只有正式发版或预发布（如 `3.0.0-rc.1`、`3.0.0`）时，才在专门的发布提交中去掉 `-SNAPSHOT`。
- **Tag 格式**：延续仓库历史规范，使用纯语义化版本号（不带 `v` 前缀），如 `3.0.0`、`3.0.0-rc.1`、`3.0.1`。

### 标准发版步骤

1. 确认目标分支 CI 全绿，更新 `gradle.properties` 中 `VERSION_NAME` 为正式版本（如 `3.0.0`），同步校验 `README.md` 版本示例；
2. 提交发版准备 commit：`chore(release): prepare 3.0.0`；
3. 本地使用 JDK 21 验证并发布至 Maven Central：
   ```bash
   ./gradlew publishAndReleaseToMavenCentral
   ```
4. Maven Central 验证通过后，打 Tag 并推送（会自动触发 `Release` 工作流复验并生成 GitHub Release）：
   ```bash
   git tag 3.0.0
   git push origin 3.0.0
   ```
5. 立即将 `VERSION_NAME` 切回下一个开发快照（如 `3.0.1-SNAPSHOT`）并提交 `chore(release): bump version to 3.0.1-SNAPSHOT`。

---

## 5. 本地验证命令

提交 PR 前请使用 JDK 17 或 JDK 21 执行：

```bash
# 单元测试
./gradlew :scanx-core:testDebugUnitTest

# 全模块 Lint
./gradlew :scanx-core:lintDebug :scanx-core:lintRelease \
  :scanx-zxingcpp:lintDebug :scanx-zxingcpp:lintRelease \
  :scanx-mlkit:lintDebug :scanx-mlkit:lintRelease \
  :scanx-view:lintDebug :scanx-view:lintRelease \
  :scanx-compose:lintDebug :scanx-compose:lintRelease \
  :app:lintDebug

# R8 混淆 Release 构建与本地 Maven 产物检查
./gradlew :app:assembleRelease publishToMavenLocal
```

---

## 6. 建议的 GitHub 仓库保护配置

在 GitHub `Settings → Branches`（或 Rulesets）中为 `master` 与 `2.x` 配置：
- 禁止 Force Push、禁止删除分支；
- `master` 开启 `Require status checks to pass before merging`，勾选 `verify`（来自 `.github/workflows/ci.yml`）；
- 开启 `Automatically delete head branches`，PR 合并后自动清理短期分支。
