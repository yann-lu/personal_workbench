#!/usr/bin/env bash
# 构建前端并把产物复制到后端 static，供 Spring Boot 一体化托管
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

echo ">> 构建前端"
cd "$ROOT/frontend"
npm install
npm run build

echo ">> 同步产物到 backend/src/main/resources/static"
rm -rf "$ROOT/backend/src/main/resources/static"
mkdir -p "$ROOT/backend/src/main/resources/static"
cp -r "$ROOT/frontend/dist/." "$ROOT/backend/src/main/resources/static/"

echo ">> 完成"
