#!/usr/bin/env bash
# 四份 Compose 编排静态语义校验（以 .env.example 提供变量，不触碰本地 .env）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
for f in docker-compose.base.yml docker-compose.dev.yml docker-compose.prod.yml docker-compose.release.yml; do
  docker compose --env-file .env.example -f "$f" config -q
  echo "OK: $f"
done
