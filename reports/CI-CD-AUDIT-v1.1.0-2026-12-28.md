# ZhiEnterprise v1.1.0 CI/CD 排查报告

> 日期：2026-12-28　基线：`bec1c56f`
> 方式：静态核对 GitHub Actions / Gitee Go / 发布资产 / 部署脚本，并在本机执行与流水线等价的命令。

## 一、结论

发现并修复了一个会直接阻断 GitHub CI 与 Release 的实质问题，以及若干发布配置缺口：

1. **`npm run audit` 退出码 1（已修复）**：产线依赖 `axios@1.20.0`、`dompurify@3.4.17` 命中高危漏洞。GitHub `ci.yml` 与 `release.yml` 都会执行该审计，因此 GitHub 流水线必然失败。已升级到 `axios@1.23.0`、`dompurify@3.5.2`（同时将中等风险的 `postcss-selector-parser` 从 `7.1.6` 升到 `7.2.1`），prod 审计现为 **0 vulnerabilities**。
2. **GitHub Release 未校验 Compose 编排（已修复）**：CI 的 `compose` job 只在分支/PR 触发；`v*` tag 只触发 Release。此前发布包可能携带无法解析的 Compose。已在打包前增加四份 Compose 的 `docker compose config -q` 校验。
3. **Gitee Release 元数据版本写死且无保护（已修复）**：`releaseName` / `description` / `tagName` 仍按版本手工维护，但此前 backend 阶段不校验它们与触发 tag 一致，忘记同步会把新版本附件发到旧发行版。已增加与触发 tag 的一致性守卫；仍保留手工同步流程，但会 fail-fast。
4. **Gitee 分支/PR/Master 未校验运维脚本语法（已修复）**：补齐 `bash -n scripts/*.sh`，与 GitHub CI 对齐。
5. **CI 文档过期（已修复）**：`.workflow/README.md` 仍写 Gitee 检不出 tag 时“仅打印告警”，实际代码已经 strict fail；已同步修正，并补充两边审计/Compose 校验的差异说明。

## 二、本机等价验证

- `mvn -B clean verify`：**BUILD SUCCESS**（包含单测、Checkstyle、JaCoCo 门槛；`zhi-admin`/`zhi-generator` 在各自 POM 中显式跳过 JaCoCo，其余模块覆盖检查通过）。
- 前端 CI 全链路：
  - `npm ci`：通过
  - `npm run audit`：**found 0 vulnerabilities**（prod 依赖）
  - `npm run lint:check`：通过
  - `npm run format:check`：通过
  - `npm run typecheck`：通过
  - `npm run test:coverage`：**233 文件 / 2060 tests 全部通过**
  - `npm run build:prod`：通过
- 四份 Compose 使用 `.env.example` 执行 `docker compose config -q`：全部通过。
- `scripts/*.sh` 执行 `bash -n`：全部通过。
- 全部 6 个 workflow YAML 通过解析；引用的 GitHub Action 主版本（checkout@v7、setup-java@v6、setup-node@v7、upload-artifact@v7、download-artifact@8 等）在上游仓库存在。
- Gitee 版本守卫用当前 `TAG_VERSION=1.1.0` 模拟通过；用其它版本模拟会阻断。

## 三、本次改动文件

- 依赖与锁定：`zhi-ui/package.json`、`zhi-ui/package-lock.json`。
- GitHub：`.github/workflows/release.yml`（打包前 Compose 校验、修正发行说明注释）、`.github/workflows/README.md`。
- Gitee：`.workflow/ReleasePipeline.yml`（发行版版本守卫）、`.workflow/BranchPipeline.yml` / `PRPipeline.yml` / `MasterPipeline.yml`（脚本语法检查）、`.workflow/README.md`。
- 文档：`docs/VERSION_MANAGEMENT.md`。
- 测试：`zhi-ui/src/release-assets.test.ts` 新增 CI 门禁一致性断言（Compose 校验、Gitee 脚本校验、发行版版本守卫）。

## 四、当前残余（随 §五更新）

- **Gitee Go 尚未实际运行**：本机无 Gitee 登录态/凭据，无法触发并观察流水线；Gitee 侧 npmjs 审计端点可达性、`check:compose`、Release 守卫及 `deploy@agent` 需首次真实运行确认。
- **Gitee 发布元数据仍手工维护**：已加 fail-fast 守卫；未来可评估用流水线变量或脚本进一步自动化，但未在 Gitee Go 实机验证动态变量，故不贸然改动。
- **完整 `npm audit` 仍有 4 个中危**：剩余为 `@vue/test-utils` 间接引入的 `js-beautify`/`editorconfig`/`minimatch` 开发测试链，无安全升级路径；产线依赖审计仍为 0 漏洞，CI 的 prod-only 门禁不受影响。
- **自动部署尚未真实执行**：GitHub/Gitee 部署 job 与 `deploy-release.sh` 已实现并通过本机脚本测试，但未配置服务器与 SSH/主机组凭据，未做真实发版部署。

## 五、残余项闭环本轮更新（2026-12-28 续）

- **Gitee CI 对齐**：四个 Gitee 流水线均补 `npm run audit`（显式指向 npmjs）与 `npm run check:compose`。新增 `zhi-ui/scripts/check-compose.mjs` 做 Compose YAML/服务结构静态校验，不依赖 Docker；GitHub 侧继续执行 `docker compose config -q` 完整语义校验。两个平台的 README 同步更新差异说明。
- **自动部署**：新增 `scripts/deploy-release.sh`（校验 release 三个产物、备份、原子替换 jar/frontend/sql、调用发布包内 `upgrade.sh`、健康检查、更新 scripts；不覆盖 nginx/compose）。GitHub `release.yml` 新增由 `vars.DEPLOY_ENABLED == 'true'` 控制的 `deploy` job（`appleboy/scp-action@v1.0.0` + `appleboy/ssh-action@v1.2.5`）；Gitee `ReleasePipeline.yml` 新增手动 `deploy` 阶段（`deploy@agent`，`hostGroupID` 为占位）。部署入口默认不启用，需要服务器与凭据。
- **依赖审计**：开发依赖升级后完整 `npm audit` 剩 4 个中危（0 高/0 严重），产线依赖仍为 0；jsdom 27 兼容问题修复并重新跑全量前端。
- **全量验证**：`mvn -B clean verify` 通过（1558 tests、Checkstyle 0 violations）；前端 `npm ci`、audit、`check:compose`、lint、format、typecheck、`test:coverage`（234 文件 / 2070 tests）、build 全部通过；四份 Compose `docker compose config -q`、`bash -n scripts/*.sh`、全部 YAML 解析通过；`release-assets.test.ts` 27 条通过（含部署脚本成功/失败路径与部署 job 契约）。
