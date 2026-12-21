#!/usr/bin/env bash
# 在云端维护 sidecar（127.0.0.1 端口，workbench 用户，独立目录，无 systemd）
set -euo pipefail

usage() {
  echo "用法: $0 ensure-up <local-jar> | backup-only | isolated-verify <local-jar>" >&2
  exit 1
}

[[ $# -ge 1 ]] || usage
CMD="$1"
shift

# 可由调用方 export，或从包内 cloud.env 读取
: "${WORKBENCH_SSH_HOST:?请设置 WORKBENCH_SSH_HOST}"
: "${WORKBENCH_REMOTE_ROOT:=/opt/personal-workbench}"
: "${WORKBENCH_REMOTE_SIDECAR_DIR:=$WORKBENCH_REMOTE_ROOT/sidecar}"
: "${WORKBENCH_REMOTE_SIDECAR_PORT:=18080}"
: "${WORKBENCH_REMOTE_ISOLATED_PORT:=18081}"
DB_MAIN="$WORKBENCH_REMOTE_ROOT/data/workbench.db"
DB_BACKUP_DIR="$WORKBENCH_REMOTE_ROOT/backups"
DB_ISOLATED="$WORKBENCH_REMOTE_SIDECAR_DIR/isolated/workbench-isolated.db"

remote() { ssh "$WORKBENCH_SSH_HOST" "$@"; }

run_backup() {
  echo ">> 云端一致性备份 -> $DB_BACKUP_DIR"
  remote "mkdir -p '$DB_BACKUP_DIR' '$WORKBENCH_REMOTE_SIDECAR_DIR/isolated'"
  scp -q "$(dirname "$0")/backup-db.py" "$WORKBENCH_SSH_HOST:/tmp/workbench-backup-db.py"
  local stamp
  stamp="$(date +%Y%m%d-%H%M%S)"
  local dest="$DB_BACKUP_DIR/workbench-$stamp.db"
  remote "python3 /tmp/workbench-backup-db.py --source '$DB_MAIN' --dest '$dest'"
}

ensure_sidecar_up() {
  local jar="$1"
  [[ -f "$jar" ]] || { echo "本地 JAR 不存在: $jar" >&2; exit 1; }
  run_backup
  echo ">> 上传 JAR"
  remote "mkdir -p '$WORKBENCH_REMOTE_SIDECAR_DIR/app' '$WORKBENCH_REMOTE_SIDECAR_DIR/logs' '$WORKBENCH_REMOTE_SIDECAR_DIR/run'"
  rsync -az "$jar" "$WORKBENCH_SSH_HOST:$WORKBENCH_REMOTE_SIDECAR_DIR/app/app.jar"
  scp -q "$(dirname "$0")/sidecar-remote-ctl.sh" "$WORKBENCH_SSH_HOST:$WORKBENCH_REMOTE_SIDECAR_DIR/sidecar-ctl.sh"
  remote "chown -R workbench:workbench '$WORKBENCH_REMOTE_SIDECAR_DIR' && chmod +x '$WORKBENCH_REMOTE_SIDECAR_DIR/sidecar-ctl.sh'"
  remote "sudo -u workbench env WORKBENCH_REMOTE_ROOT='$WORKBENCH_REMOTE_ROOT' WORKBENCH_REMOTE_SIDECAR_DIR='$WORKBENCH_REMOTE_SIDECAR_DIR' WORKBENCH_REMOTE_SIDECAR_PORT='$WORKBENCH_REMOTE_SIDECAR_PORT' bash '$WORKBENCH_REMOTE_SIDECAR_DIR/sidecar-ctl.sh' start"
}

isolated_verify() {
  local jar="$1"
  [[ -f "$jar" ]] || { echo "本地 JAR 不存在: $jar" >&2; exit 1; }
  echo ">> 准备隔离库副本（写入测试用）"
  remote "mkdir -p '$WORKBENCH_REMOTE_SIDECAR_DIR/isolated'"
  scp -q "$(dirname "$0")/backup-db.py" "$WORKBENCH_SSH_HOST:/tmp/workbench-backup-db.py"
  remote "python3 /tmp/workbench-backup-db.py --source '$DB_MAIN' --dest '$DB_ISOLATED'"
  remote "mkdir -p '$WORKBENCH_REMOTE_SIDECAR_DIR/isolated/app'"
  rsync -az "$jar" "$WORKBENCH_SSH_HOST:$WORKBENCH_REMOTE_SIDECAR_DIR/isolated/app/app.jar"
  scp -q "$(dirname "$0")/sidecar-remote-ctl.sh" "$WORKBENCH_SSH_HOST:$WORKBENCH_REMOTE_SIDECAR_DIR/isolated/sidecar-ctl.sh"
  remote "chown -R workbench:workbench '$WORKBENCH_REMOTE_SIDECAR_DIR/isolated' && chmod +x '$WORKBENCH_REMOTE_SIDECAR_DIR/isolated/sidecar-ctl.sh'"
  remote "sudo -u workbench env WORKBENCH_REMOTE_ROOT='$WORKBENCH_REMOTE_ROOT' WORKBENCH_REMOTE_SIDECAR_DIR='$WORKBENCH_REMOTE_SIDECAR_DIR/isolated' WORKBENCH_REMOTE_SIDECAR_PORT='$WORKBENCH_REMOTE_ISOLATED_PORT' WORKBENCH_DB_PATH='$DB_ISOLATED' bash '$WORKBENCH_REMOTE_SIDECAR_DIR/isolated/sidecar-ctl.sh' restart"
  echo ">> 隔离实例: 127.0.0.1:$WORKBENCH_REMOTE_ISOLATED_PORT (仅云端回环)"
}

case "$CMD" in
  ensure-up) ensure_sidecar_up "${1:?jar}" ;;
  backup-only) run_backup ;;
  isolated-verify) isolated_verify "${1:?jar}" ;;
  *) usage ;;
esac