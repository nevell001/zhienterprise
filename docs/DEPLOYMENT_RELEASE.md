# 基于 Release 产物的部署指南

本文说明如何用 GitHub/Gitee Release 下载的产物部署知企建站系统，**无需源码构建**。
日常源码部署请走 `docker compose -f docker-compose.prod.yml up -d --build`（见 README）。

## 1. 下载产物

从 GitHub Releases（推荐）或 Gitee 发行版下载当前版本的附件：

| 附件 | 说明 |
| --- | --- |
| `zhi-admin.jar` | 后端可执行包（含 common/framework/system/quartz/generator 全部模块） |
| `frontend-dist.zip` | 前端构建产物（解压后 `index.html` 在根目录） |
| `deploy-assets.zip` | 部署配套：`sql/`（`00_init_database.sql` + 全部 `99_*.sql` 存量补丁 + README）、`scripts/`（备份/恢复/升级）、nginx 配置、compose 编排（`docker-compose.release.yml` + `docker-compose.base.yml`）、`.env` 示例、本指南与 [BACKUP_RESTORE.md](BACKUP_RESTORE.md) |

## 2. 整理目录

```bash
mkdir -p deploy/sql deploy/ssl uploadPath scripts docs
mv zhi-admin.jar deploy/
unzip frontend-dist.zip -d deploy/frontend-dist
unzip deploy-assets.zip -d deploy/tmp
cp deploy/tmp/sql/* deploy/sql/
cp deploy/tmp/scripts/* scripts/
chmod +x scripts/*.sh
cp deploy/tmp/DEPLOYMENT_RELEASE.md deploy/tmp/BACKUP_RESTORE.md docs/
mv deploy/tmp/nginx.conf deploy/nginx.conf
mv deploy/tmp/nginx-https.conf deploy/nginx-https.conf
mv deploy/tmp/docker-compose.release.yml ./
mv deploy/tmp/docker-compose.base.yml ./
cp deploy/tmp/.env.example .env
rm -rf deploy/tmp
```

最终结构：

```text
deploy/
├── zhi-admin.jar
├── frontend-dist/          # index.html 在根目录
├── nginx.conf              # HTTP 默认配置
├── nginx-https.conf        # HTTPS 配置（可选，见下文）
├── ssl/                    # HTTPS 证书目录（fullchain.pem / privkey.pem）
└── sql/
    ├── 00_init_database.sql
    ├── 99_*.sql            # 存量升级补丁（幂等，升级时由 scripts/upgrade.sh 执行）
    └── README.md
scripts/
├── backup.sh               # 备份数据库 + uploadPath
├── restore.sh              # 恢复（含恢复前安全备份）
├── upgrade.sh              # 执行 00 + 99 补丁并重启后端
└── common.sh
docs/
├── DEPLOYMENT_RELEASE.md
└── BACKUP_RESTORE.md       # 备份/恢复/升级/回滚手册
uploadPath/                 # 图片上传目录（可预先创建，须可写）
docker-compose.release.yml
docker-compose.base.yml     # 公共基础设施片段（mysql/redis），必须与上面文件同目录
.env
```

## 3. 配置环境变量

编辑 `.env`（从 `.env.example` 复制），至少设置：

> 模板里的 🔴 密钥位**一律留空**：生产 profile 下缺值、或仍是 `your_*` / `changeme` /
> `placeholder` 这类占位串，都会被 `SecurityConfigValidator` 直接阻断启动。
> 也就是说 `cp .env.example .env` 之后必须逐个填真实值，照抄模板不再等于「通过安全校验」。

- `DB_PASSWORD` / `DB_ROOT_PASSWORD` / `DRUID_PASSWORD` / `REDIS_PASSWORD`（强密码）
- `R_TOKEN_SECRET`（>= 64 字符随机串，生产模式缺失会阻止启动）
- `INIT_ADMIN_PASSWORD`（首次部署必填）：8–20 位，同时包含字母和数字，不能是公开弱口令；仅用于初始化仍处于锁定状态的 `admin` 口令，初始化成功后请从 `.env` 移除。已有管理员口令的数据库无需设置。

`DB_HOST`、`REDIS_HOST` 保持 `mysql` / `redis`（容器网络内服务名）。

## 4. 启动

```bash
docker compose -f docker-compose.release.yml up -d
```

首次启动时 MySQL 会自动执行 `deploy/sql/00_init_database.sql` 完成建库初始化。

## 5. 验证

- 站点前台：`http://服务器IP/`
- 管理后台：`http://服务器IP/admin`
- 后端健康检查：`http://服务器IP/manage/actuator/health`
- 本机调试可直接访问 `http://127.0.0.1:8080`

## HTTPS（可选）

1. 将证书 `fullchain.pem`、`privkey.pem` 放入 `deploy/ssl/`。
2. 把 `docker-compose.release.yml` 中 zhi-ui 的配置挂载从 `nginx.conf` 换成 `nginx-https.conf`。
3. 重新创建前端容器：`docker compose -f docker-compose.release.yml up -d --force-recreate zhi-ui`。

启用后 80 端口会自动 301 跳转到 HTTPS。**未放置证书时不要切换 HTTPS 配置**（nginx 会启动失败），保持 `nginx.conf` 即可。

## 日志

- **应用日志**：容器内 `/app/logs`（挂载到命名卷 `admin_logs`，容器重建不丢），对应 `sys-info.log` / `sys-error.log` / `sys-user.log`（按天滚动，保留 60 天）。**卷属主由容器入口自动修正**（`docker-entrypoint.sh` 以 root 改属主后降权到 `appuser`），无需手工 `chown`；即使先用 release 模式（以 root 运行）创建过该卷，再切到 prod/dev 也能正常写入。查看：

```bash
docker compose -f docker-compose.release.yml exec zhi-admin ls -l /app/logs
docker compose -f docker-compose.release.yml exec zhi-admin tail -f /app/logs/sys-error.log
```

- **控制台日志**：`docker compose -f docker-compose.release.yml logs -f zhi-admin`；输出走 json-file 驱动，单文件 20MB、最多 5 个（自动轮转，无需手工清理）。
- **nginx / MySQL / Redis** 日志同样用 `docker compose ... logs <服务名>` 查看。

## 6. 更新版本

1. **先备份**：`./scripts/backup.sh`（`upgrade.sh` 也会自动做一次安全备份）。
2. 下载新版 release 附件，替换 `deploy/zhi-admin.jar`，解压新版 `frontend-dist.zip` 覆盖 `deploy/frontend-dist`。
3. 用新版 `deploy-assets.zip` 里的 `sql/` 完整覆盖 `deploy/sql/`（含 `00` 与其余 `99_*.sql`，如有）。
4. 执行数据库升级（`00` 补齐结构后，再执行其余 `99_*.sql`，全部幂等）：

```bash
./scripts/upgrade.sh
```

5. 确认健康检查通过后，前台/后台各抽查一遍。

MySQL/Redis 数据卷和 `uploadPath/` 会保留。升级失败、需要回滚时，按
[BACKUP_RESTORE.md](BACKUP_RESTORE.md) 用升级前备份恢复，并换回上一版 jar/前端产物。

> 只补数据库结构、不换版本时，也只需要 `./scripts/upgrade.sh --no-backup`（已手工备份）或
> `docker compose -f docker-compose.release.yml exec -T mysql … < deploy/sql/00_init_database.sql`。
> 完整策略（定时备份、异地保存、每季度恢复演练）见 [BACKUP_RESTORE.md](BACKUP_RESTORE.md)。

## 7. 自动部署（可选）

两种 CI 都提供基于 release 产物的部署入口，但默认不启用，需先完成服务器初始化与凭据配置：

- **GitHub Actions**：在仓库 Settings → Secrets and variables 配置 `SERVER_HOST`/`SERVER_USER`/`SSH_PRIVATE_KEY`（可选 `SERVER_PORT`），并设置 Variables `DEPLOY_ENABLED=true`（可选 `DEPLOY_PATH`，默认 `/opt/zhienterprise`）。`release.yml` 的 `deploy` job 在 Release 发布成功后，通过 scp 上传产物到 `$DEPLOY_PATH/incoming`，再执行 `deploy-release.sh --yes`。
- **Gitee Go**：在控制台创建主机组并安装 Agent，然后修改 `.workflow/ReleasePipeline.yml` 的 `deploy` 阶段 `hostGroupID`；该阶段默认 `trigger: manual`，验证后可改为 `auto`。部署脚本同样调用 `deploy-release.sh --yes`。

服务器端可手动执行：

```bash
# incoming/ 需包含 zhi-admin.jar、frontend-dist.zip、deploy-assets.zip
./scripts/deploy-release.sh incoming --yes
```

脚本会先校验三个产物，再备份数据库与上传目录（`--no-backup` 可跳过，不建议），原子替换 jar 与 `deploy/frontend-dist`（旧前端保留在 `frontend-dist.prev`），用新包覆盖 `deploy/sql`，调用发布包内的 `upgrade.sh` 执行幂等 SQL 升级并等待后端健康检查；随后 `--force-recreate` 重建 `zhi-admin` 与 `zhi-ui`，等健康检查通过后校验「容器内确实读得到 `/app/zhi-admin.jar` 与 `/usr/share/nginx/html/index.html`」，并比对 jar 内版本与运行实例上报的 `app.version`，最后更新 `scripts`。**不会自动覆盖 nginx/compose 配置**，如新版本有配置变更需按本指南人工核对。

> 为什么必须重建容器：`deploy/zhi-admin.jar` 与 `deploy/frontend-dist` 都是 bind 挂载，
> 而 bind 在容器创建时就绑定了宿主路径当时的 inode。用 `mv` 原子替换后，运行中的容器仍指向
> 被挪走的旧 inode —— 目录挂载会继续输出**旧前端**，单文件挂载甚至会变成「文件不存在」。
> 不重建的表现是：数据库已升级、健康检查全绿、前台却还是上一版，属于静默发布失败。
> 只手工替换过前端产物时，补一句
> `docker compose -f docker-compose.release.yml up -d --no-deps --force-recreate zhi-ui`。

## 注意

- MySQL 初始化脚本只在数据卷首次创建时执行，已有数据卷不会重复建库；如需重置请先备份并删除 `mysql_data` 卷。
- **`deploy/zhi-admin.jar` 必须是文件**：文件缺失时 Docker 会按 bind mount 自动创建同名**目录**，容器里 `java -jar` 直接失败（表现为 `zhi-admin` 一直 unhealthy、`zhi-ui` 不启动）。同理 `deploy/frontend-dist` 若缺失会被建成空目录，nginx 返回 403/404。建议 `up -d` 前先确认这两个路径是文件/目录而非误建的空目录。
- 需要 Docker Compose v2（编排用 `extends` 继承公共片段）；本指南统一用 `docker compose`（v2 插件），不要用旧的 `docker-compose` v1。
- 三套编排（`docker-compose.dev.yml` / `docker-compose.prod.yml` / `docker-compose.release.yml`）解析出的 compose project 都是目录名 `zhienterprise`，容器名与数据卷同名——**不能同时运行**；从 dev/prod 切到 release 会复用同一份 MySQL 数据卷（root 密码只在首次初始化生效）。
- 默认编排开放 HTTP 80 与 HTTPS 443；HTTPS 需要先放置证书并切换配置（见上文）。
- Gitee 发行版同 tag 重跑会更新/追加附件但不会删除旧附件；变更附件清单后需在发行版编辑页手动清理，或删除该发行版（保留 tag）后重跑重建。
