#!/usr/bin/env bash
# 打包发布配套 deploy-assets.zip（sql / scripts / nginx 配置 / compose / 文档）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
command -v zip >/dev/null 2>&1 || { echo "ERROR: 需要 zip" >&2; exit 1; }
rm -rf deploy-assets deploy-assets.zip
mkdir -p deploy-assets
cp -r sql deploy-assets/sql
cp -r scripts deploy-assets/scripts
cp zhi-ui/nginx.conf deploy-assets/
cp zhi-ui/nginx-https.conf deploy-assets/
cp .env.example deploy-assets/
cp docs/DEPLOYMENT_RELEASE.md docs/BACKUP_RESTORE.md deploy-assets/
cp docker-compose.release.yml deploy-assets/
cp docker-compose.base.yml deploy-assets/
(cd deploy-assets && zip -qr ../deploy-assets.zip .)
