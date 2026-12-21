#!/usr/bin/env bash
# 对指定 BASE URL 做 API 冒烟（登录、问题、需求只读/写）
set -euo pipefail
BASE="${1:?BASE_URL e.g. http://127.0.0.1:19080}"
WRITE="${2:-yes}" # yes | readonly

jwt() {
  curl -sf "$BASE/api/auth/login" -H 'Content-Type: application/json' \
    -d '{"username":"admin","password":"admin123"}' \
    | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['token'])"
}

TOKEN="$(jwt)"
AUTH=(-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json')

PROJECTS=$(curl -sf "$BASE/api/projects" "${AUTH[@]}")
PCNT=$(python3 -c "import json,sys; print(len(json.load(sys.stdin)['data']))" <<<"$PROJECTS")
echo "OK login projects=$PCNT"

ISSUES=$(curl -sf "$BASE/api/issues?page=1&size=5" "${AUTH[@]}")
echo "OK issues page $(python3 -c "import json,sys; d=json.load(sys.stdin)['data']; print('total', d.get('total', len(d) if isinstance(d,list) else d))" <<<"$ISSUES")"

REQS=$(curl -sf "$BASE/api/requirements?page=1&size=5" "${AUTH[@]}")
echo "OK requirements page $(python3 -c "import json,sys; d=json.load(sys.stdin)['data']; print('total', d.get('total', 'ok'))" <<<"$REQS")"

if [[ "$WRITE" == "readonly" ]]; then
  echo "PASS readonly_api base=$BASE"
  exit 0
fi

REC=$(curl -sf "$BASE/api/issues" "${AUTH[@]}" -d '{"title":"验收问题","systemName":"pkg-verify"}')
IID=$(python3 -c "import json,sys; print(json.load(sys.stdin)['data']['id'])" <<<"$REC")
curl -sf "$BASE/api/issues/$IID" "${AUTH[@]}" >/dev/null
echo "OK issue create id=$IID"

PID=$(python3 -c "import json,sys; d=json.load(sys.stdin)['data']; print(d[0]['id'])" <<<"$PROJECTS")
RKEY="pkg-req-$(date +%s)"
R=$(curl -sf "$BASE/api/requirements" "${AUTH[@]}" \
  -d "{\"title\":\"验收需求\",\"projectId\":$PID,\"externalUrl\":\"https://example.com/$RKEY\"}")
RTASK=$(python3 -c "import json,sys; print(json.load(sys.stdin)['data']['taskId'])" <<<"$R")
curl -sf "$BASE/api/requirements/$RTASK" "${AUTH[@]}" >/dev/null
echo "PASS write_api base=$BASE issue=$IID requirement_task=$RTASK"