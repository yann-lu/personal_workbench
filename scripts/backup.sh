#!/usr/bin/env bash
# 一键备份：MySQL 导出 + uploads 目录打包，输出到 backup/yyyyMMdd/
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DAY="$(date +%Y%m%d)"
OUT="$ROOT/backup/$DAY"
mkdir -p "$OUT"

DB_NAME="${DB_NAME:-workbench}"
DB_USER="${DB_USER:-root}"
DB_PASS="${DB_PASS:-}"
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"

ARGS=(-h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER")
if [ -n "$DB_PASS" ]; then
  ARGS+=(-p"$DB_PASS")
fi

echo ">> 导出数据库 $DB_NAME"
mysqldump "${ARGS[@]}" --single-transaction --default-character-set=utf8mb4 "$DB_NAME" > "$OUT/$DAY.sql"

if [ -d "$ROOT/uploads" ]; then
  echo ">> 打包 uploads"
  tar -czf "$OUT/uploads-$DAY.tar.gz" -C "$ROOT" uploads
else
  echo ">> uploads 目录不存在，跳过"
fi

echo ">> 备份完成：$OUT"
ls -lh "$OUT"
