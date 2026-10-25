#!/usr/bin/env bash
# 一键备份：SQLite 数据库文件复制 + uploads 目录打包，输出到 backup/yyyyMMdd/
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DAY="$(date +%Y%m%d)"
OUT="$ROOT/backup/$DAY"
mkdir -p "$OUT"

DB_FILE="${DB_FILE:-$ROOT/backend/data/workbench.db}"

if [ -f "$DB_FILE" ]; then
  echo ">> 复制数据库 $DB_FILE"
  cp "$DB_FILE" "$OUT/workbench-$DAY.db"
else
  echo ">> 数据库文件不存在，跳过：$DB_FILE"
fi

if [ -d "$ROOT/uploads" ]; then
  echo ">> 打包 uploads"
  tar -czf "$OUT/uploads-$DAY.tar.gz" -C "$ROOT" uploads
else
  echo ">> uploads 目录不存在，跳过"
fi

echo ">> 备份完成：$OUT"
ls -lh "$OUT"
