#!/usr/bin/env bash
# 四份 Compose 编排静态语义校验（以 .env.example 提供变量，不触碰本地 .env）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
# dev/prod 的 zhi-admin 通过 env_file: .env 注入变量；CI 环境没有 .env。
# 仅在缺失时用模板生成临时 .env，退出时删除，绝不覆盖本地已有的 .env。
if [ ! -f .env ]; then
  cp .env.example .env
  trap 'rm -f .env' EXIT
fi
for f in docker-compose.base.yml docker-compose.dev.yml docker-compose.prod.yml docker-compose.release.yml; do
  docker compose --env-file .env.example -f "$f" config -q
  echo "OK: $f"
done
