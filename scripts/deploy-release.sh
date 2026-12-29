#!/usr/bin/env bash
# 基于 Release 产物的部署：替换 jar/前端/sql/scripts，执行数据库升级并重启后端。
#
# 用法：
#   scripts/deploy-release.sh <incoming-dir>             # 交互确认 + 自动备份
#   scripts/deploy-release.sh <incoming-dir> --yes       # 跳过交互确认
#   scripts/deploy-release.sh <incoming-dir> --yes --no-backup
#
# incoming-dir 需包含：zhi-admin.jar、frontend-dist.zip、deploy-assets.zip
# 适用于 docs/DEPLOYMENT_RELEASE.md 的 release 布局：
#   $APP_DIR/deploy/{zhi-admin.jar,frontend-dist,sql,nginx*.conf}
#   $APP_DIR/{.env,docker-compose.release.yml,docker-compose.base.yml,scripts,uploadPath}
#
# 不更新 nginx/compose 配置（这些可能被服务器定制过，例如切换 HTTPS）；
# 发布新配置时请按 docs/DEPLOYMENT_RELEASE.md 人工核对。数据库升级由新发布包中的
# scripts/upgrade.sh 完成；失败时保留备份并按 docs/BACKUP_RESTORE.md 回滚。
#
# 产物替换后必须重建容器：Docker 的 bind 挂载在容器创建时就绑定了宿主路径当时的 inode，
# 用 mv 换掉 jar / 前端目录后，运行中的容器仍指向被挪走的旧 inode（单文件甚至会直接变成
# 「不存在」）。upgrade.sh 只重启 zhi-admin、从不碰 zhi-ui —— 表现是数据库已升级、后端已是
# 新版，前台却继续输出旧构建，而所有健康检查都是绿的（静默发布失败）。

set -euo pipefail

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/common.sh"

ASSUME_YES=0
SKIP_BACKUP=0
INCOMING=""

usage() {
  sed -n '2,21p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
}

while [ $# -gt 0 ]; do
  case "$1" in
    --yes|-y) ASSUME_YES=1 ;;
    --no-backup) SKIP_BACKUP=1 ;;
    -h|--help) usage; exit 0 ;;
    -*) die "未知参数：$1（--help 查看用法）" ;;
    *)
      [ -z "$INCOMING" ] || die "只能指定一个 incoming 目录"
      INCOMING="$1"
      ;;
  esac
  shift
done

[ -n "$INCOMING" ] || { usage; die "缺少 incoming 目录"; }
case "$INCOMING" in
  /*) ;;
  *) INCOMING="$APP_DIR/$INCOMING" ;;
esac
[ -d "$INCOMING" ] || die "incoming 目录不存在：$INCOMING"

for file in zhi-admin.jar frontend-dist.zip deploy-assets.zip; do
  [ -s "$INCOMING/$file" ] || die "incoming 缺少或为空：$INCOMING/$file"
done
command -v unzip >/dev/null 2>&1 || die "需要 unzip"

unzip -tq "$INCOMING/zhi-admin.jar" >/dev/null || die "zhi-admin.jar 不是有效的 jar"
unzip -Z1 "$INCOMING/zhi-admin.jar" | grep -qx 'BOOT-INF/classes/application.yml' \
  || die "zhi-admin.jar 缺少 Spring Boot 入口内容"
unzip -tq "$INCOMING/frontend-dist.zip" >/dev/null || die "frontend-dist.zip 无效"
unzip -Z1 "$INCOMING/frontend-dist.zip" | grep -qx 'index.html' \
  || die "frontend-dist.zip 根目录缺少 index.html"
unzip -tq "$INCOMING/deploy-assets.zip" >/dev/null || die "deploy-assets.zip 无效"

load_db_settings
resolve_compose
require_mysql_running

if [ "$ASSUME_YES" -ne 1 ]; then
  echo "即将用 $INCOMING 中的产物部署到 $APP_DIR（compose: $(basename "$COMPOSE_FILE")）。"
  echo "会替换 deploy/zhi-admin.jar、deploy/frontend-dist、deploy/sql 与 scripts，并执行数据库升级。"
  read -r -p "输入数据库名 $DB_NAME 确认，其它任意输入取消：" answer
  [ "$answer" = "$DB_NAME" ] || die "已取消部署"
fi

if [ "$SKIP_BACKUP" -eq 0 ]; then
  log "部署前安全备份 ..."
  "$SCRIPT_DIR/backup.sh"
fi

STAGE="$(mktemp -d "${TMPDIR:-/tmp}/zhienterprise-deploy.XXXXXX")"
cleanup() {
  rm -rf "$STAGE"
}
trap cleanup EXIT

unzip -q "$INCOMING/deploy-assets.zip" -d "$STAGE"
[ -f "$STAGE/sql/00_init_database.sql" ] || die "deploy-assets.zip 缺少 sql/00_init_database.sql"
[ -f "$STAGE/scripts/upgrade.sh" ] || die "deploy-assets.zip 缺少 scripts/upgrade.sh"
[ -f "$STAGE/scripts/common.sh" ] || die "deploy-assets.zip 缺少 scripts/common.sh"

mkdir -p "$APP_DIR/deploy" "$APP_DIR/uploadPath" "$APP_DIR/scripts"

# jar：先写临时文件再原子替换，避免容器映射到半截文件
cp "$INCOMING/zhi-admin.jar" "$APP_DIR/deploy/zhi-admin.jar.new"
chmod 644 "$APP_DIR/deploy/zhi-admin.jar.new"
mv -f "$APP_DIR/deploy/zhi-admin.jar.new" "$APP_DIR/deploy/zhi-admin.jar"

# 前端：解压到同级新目录后切换，旧目录保留一份便于人工回滚
rm -rf "$APP_DIR/deploy/frontend-dist.next" "$APP_DIR/deploy/frontend-dist.prev"
mkdir -p "$APP_DIR/deploy/frontend-dist.next"
unzip -q "$INCOMING/frontend-dist.zip" -d "$APP_DIR/deploy/frontend-dist.next"
if [ -d "$APP_DIR/deploy/frontend-dist" ]; then
  mv "$APP_DIR/deploy/frontend-dist" "$APP_DIR/deploy/frontend-dist.prev"
fi
mv "$APP_DIR/deploy/frontend-dist.next" "$APP_DIR/deploy/frontend-dist"

# SQL：用新包**完整替换** deploy/sql。
# 不能只覆盖不删除：旧版本带过、新版本已删除的历史 99_*.sql 会留在目录里，
# 人工 upgrade.sh 默认读 deploy/sql，就会反复重放已废弃的补丁。
rm -rf "$APP_DIR/deploy/sql"
mkdir -p "$APP_DIR/deploy/sql"
cp -a "$STAGE/sql/." "$APP_DIR/deploy/sql/"

log "执行数据库升级并重启后端（使用新发布包中的 upgrade.sh）..."
APP_DIR="$APP_DIR" SQL_DIR="$STAGE/sql" COMPOSE_FILE="$COMPOSE_FILE" \
  bash "$STAGE/scripts/upgrade.sh" --yes --no-backup

# ---------------------------------------------------------------------------
# 让新产物真正生效
#
# upgrade.sh 只 stop/up zhi-admin，而：
#   · zhi-admin.jar 是单文件 bind —— mv 换掉后运行中的容器里该路径直接「不存在」；
#   · deploy/frontend-dist 是目录 bind —— 运行中的 nginx 会继续服务被 mv 走的旧目录。
# 因此必须按路径重建容器（重建才会重新解析宿主路径），zhi-ui 也在其中。
# 用 --no-deps 避免连带重建 mysql/redis（会白丢一次数据库冷启动）。
log "重建 zhi-admin / zhi-ui 以加载新产物 ..."
compose up -d --no-deps --force-recreate zhi-admin zhi-ui >/dev/null

wait_for_health || die "重建后端后健康检查未通过，请按 docs/BACKUP_RESTORE.md 回滚"

# 容器内必须能读到新产物：读不到说明挂载没换过来（例如误用了同名目录）
compose exec -T zhi-admin test -r /app/zhi-admin.jar \
  || die "zhi-admin 容器内读不到 /app/zhi-admin.jar，部署未生效"
compose exec -T zhi-ui test -r /usr/share/nginx/html/index.html \
  || die "zhi-ui 容器内读不到 /usr/share/nginx/html/index.html，前端未生效"

# 版本一致性：jar 里的 application.yml 与运行实例上报的 app.version 必须一致。
# 这一步专门用来抓「部署完但进程还是旧包」的静默失败。
if [ "${SKIP_VERSION_CHECK:-0}" != "1" ]; then
  expected_version="$(unzip -p "$APP_DIR/deploy/zhi-admin.jar" BOOT-INF/classes/application.yml 2>/dev/null \
    | sed -n 's/^[[:space:]]*version:[[:space:]]*\([0-9][0-9.]*\)[[:space:]]*$/\1/p' | head -1)"
  served_version="$(compose exec -T zhi-admin curl -fsS http://localhost:8080/manage/actuator/info 2>/dev/null \
    | tr -d ' \n' | sed -n 's/.*"version":"\([0-9][0-9.]*\)".*/\1/p' | head -1)"
  if [ -z "$expected_version" ] || [ -z "$served_version" ]; then
    warn "跳过版本一致性校验（jar 内版本=${expected_version:-未知}，运行实例上报=${served_version:-未知}）"
  elif [ "$expected_version" != "$served_version" ]; then
    die "运行实例仍是旧版本：期望 $expected_version，实际 $served_version"
  else
    log "版本一致性校验通过：$served_version"
  fi
fi

# 脚本也跟随发布更新；先把旧目录挪开，避免覆盖当前正在执行的脚本文件
rm -rf "$APP_DIR/scripts.prev"
if [ -d "$APP_DIR/scripts" ]; then
  mv "$APP_DIR/scripts" "$APP_DIR/scripts.prev"
fi
cp -a "$STAGE/scripts" "$APP_DIR/scripts"

log "部署完成：$INCOMING"
log "提示：nginx/compose 配置未自动覆盖；如需更新请按 docs/DEPLOYMENT_RELEASE.md 人工核对"
