#!/usr/bin/env bash
# 前端统一门禁：依赖安装 + 产线依赖审计 + Compose 静态校验 + lint/format/typecheck/test/build
# 可通过 NPM_REGISTRY 指定镜像（Gitee 用 npmmirror；audit 命令内部仍固定 npmjs）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT/zhi-ui"
if [ -n "${NPM_REGISTRY:-}" ]; then
  npm config set registry "$NPM_REGISTRY"
fi
npm ci
npm run audit
npm run check:compose
npm run lint:check
npm run format:check
npm run typecheck
npm run test:coverage
npm run build:prod
