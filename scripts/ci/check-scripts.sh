#!/usr/bin/env bash
# 所有运维与 CI 脚本语法检查
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
for f in scripts/*.sh scripts/ci/*.sh; do
  bash -n "$f"
  echo "OK: $f"
done
