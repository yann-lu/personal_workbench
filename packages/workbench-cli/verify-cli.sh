#!/usr/bin/env bash
set -euo pipefail
BASE="${WORKBENCH_BASE_URL:-http://127.0.0.1:19080}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CLI="node $ROOT/packages/workbench-cli/dist/index.js"
JWT=$(curl -sf "$BASE/api/auth/login" -H 'Content-Type: application/json' -d '{"username":"admin","password":"admin123"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['token'])")
TOKEN=$(curl -sf "$BASE/api/ai/tokens" -H "Authorization: Bearer $JWT" -H 'Content-Type: application/json' -d '{"name":"cli-accept"}' | python3 -c "import sys,json; print(json.load(sys.stdin)['data']['token'])")
export WORKBENCH_BASE_URL="$BASE" WORKBENCH_API_TOKEN="$TOKEN"
KEY="cli-$(date +%s)"
echo ">> CLI record"
JSON1=$($CLI issues record -k "$KEY" -t "CLI验收" --system billing --note "CLI首次" --json)
ID=$(python3 -c "import json,sys; print(json.load(sys.stdin)['issue']['issue']['id'])" <<<"$JSON1")
echo ">> CLI idempotent retry"
JSON2=$($CLI issues record -k "$KEY" -t "应忽略" --json)
python3 -c "import json,sys; d=json.load(sys.stdin); assert d['created']==False; print('idempotent ok')" <<<"$JSON2"
echo ">> CLI update"
$CLI issues update "$ID" --occurrence --note "CLI再次" --json >/tmp/cli-up.json
python3 -c "import json; d=json.load(open('/tmp/cli-up.json')); assert d['issue']['occurrenceCount']>=2; print('update ok', d['issue']['occurrenceCount'])"
echo ">> CLI search"
$CLI issues search -q CLI验收 --json | python3 -c "import json,sys; rows=json.load(sys.stdin); assert len(rows)>=1; print('search ok', len(rows))"
echo ">> CLI get"
$CLI issues get "$ID" --json | python3 -c "import json,sys; d=json.load(sys.stdin); assert len(d['timeline'])>=2; print('get ok timeline', len(d['timeline']))"
PID=$(curl -sf "$BASE/api/projects" -H "Authorization: Bearer $JWT" | python3 -c "import json,sys; d=json.load(sys.stdin)['data']; print(d[0]['id'] if d else '')")
if [[ -z "$PID" ]]; then
  PID=$(curl -sf "$BASE/api/projects" -H "Authorization: Bearer $JWT" -H 'Content-Type: application/json' -d '{"name":"CLI验收项目"}' | python3 -c "import json,sys; print(json.load(sys.stdin)['data']['id'])")
fi
RKEY="cli-req-$(date +%s)"
RURL="http://corp.example/r/$RKEY"
echo ">> CLI requirements record"
RJSON1=$($CLI requirements record -k "$RKEY" -t "CLI需求" --url "$RURL" --project-id "$PID" --note "下一步" --json)
RTASK=$(python3 -c "import json,sys; print(json.load(sys.stdin)['requirement']['taskId'])" <<<"$RJSON1")
echo ">> CLI requirements idempotent"
RJSON2=$($CLI requirements record -k "$RKEY" -t "CLI需求" --url "$RURL" --project-id "$PID" --json)
python3 -c "import json,sys; d=json.load(sys.stdin); assert d['created']==False; print('req idempotent ok')" <<<"$RJSON2"
echo ">> CLI requirements search/get"
$CLI requirements search -q CLI需求 --json | python3 -c "import json,sys; rows=json.load(sys.stdin); assert any(r['taskId']==$RTASK for r in rows); print('req search ok')"
$CLI requirements get "$RTASK" --json | python3 -c "import json,sys; d=json.load(sys.stdin); assert d['requirementUrl']=='$RURL'; print('req get ok')"
echo "PASS cli_verify issue_id=$ID req_task=$RTASK"