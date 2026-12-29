#!/usr/bin/env bash
# 后端统一门禁：编译 + 单测 + checkstyle + JaCoCo 覆盖率门槛
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"
mvn -B clean verify
