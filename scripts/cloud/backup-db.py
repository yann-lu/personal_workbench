#!/usr/bin/env python3
"""SQLite 在线一致性备份（backup API），并校验表行数。"""
from __future__ import annotations

import argparse
import sqlite3
import sys
from datetime import datetime, timezone
from pathlib import Path


def table_counts(conn: sqlite3.Connection) -> dict[str, int]:
    cur = conn.cursor()
    cur.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY 1")
    tables = [r[0] for r in cur.fetchall()]
    out: dict[str, int] = {}
    for t in tables:
        cur.execute(f'SELECT COUNT(*) FROM "{t}"')
        out[t] = int(cur.fetchone()[0])
    return out


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument("--source", required=True, help="源 workbench.db 路径")
    p.add_argument("--dest", required=True, help="备份文件路径")
    args = p.parse_args()

    src = Path(args.source)
    dest = Path(args.dest)
    if not src.is_file():
        print(f"源库不存在: {src}", file=sys.stderr)
        return 1

    dest.parent.mkdir(parents=True, exist_ok=True)
    src_conn = sqlite3.connect(f"file:{src}?mode=ro", uri=True, timeout=60)
    try:
        before = table_counts(src_conn)
        dest_conn = sqlite3.connect(dest)
        try:
            src_conn.backup(dest_conn)
            dest_conn.commit()
        finally:
            dest_conn.close()
    finally:
        src_conn.close()

    verify = sqlite3.connect(dest)
    try:
        after = table_counts(verify)
    finally:
        verify.close()

    if before != after:
        print("备份校验失败：行数不一致", file=sys.stderr)
        print("source", before, file=sys.stderr)
        print("backup", after, file=sys.stderr)
        return 2

    ts = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    print(f"OK backup {dest} tables={len(before)} at {ts}")
    print(f"  project={before.get('project')} task={before.get('task')}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())