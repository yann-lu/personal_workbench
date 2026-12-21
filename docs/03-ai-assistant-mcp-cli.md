# AI 助手写入：MCP 与 CLI

版本：2026-12-20

## 目标

让 Codex / Claude / Orca 等 AI 成为问题记录的主要写入者；用户在网页查询、复盘和修正。不在 MCP/CLI 配置中保存 `admin` 密码，使用可撤销的专用 API 令牌（`wb_` 前缀，服务端仅存 SHA-256 哈希）。

## 架构

| 组件 | 路径 | 说明 |
| --- | --- | --- |
| 共享客户端 | `packages/workbench-client` | HTTP 封装，MCP 与 CLI 共用 |
| MCP stdio | `packages/workbench-mcp` | 问题：`record_issue` / `update_issue` / `search_issues` / `get_issue`；需求：`record_requirement` / `update_requirement` / `search_requirements` / `get_requirement` / `list_projects` |
| CLI | `packages/workbench-cli` | `issues *` 与 `requirements *`、`projects`，支持 `--json` |
| 后端 API | `/api/ai/issues/*`、`/api/ai/requirements/*`、`/api/ai/projects`、`/api/ai/tokens` | 需求复用 task；幂等键或规范化需求链接 |

数据边界：问题标题、现象、排查摘要可进云端；**勿**通过 AI 通道写入令牌、客户资料、完整日志或本机路径。本地敏感材料仍用 Mac 桌面授权 Markdown + `local_ref` UUID。

## 构建

```bash
REPO=/path/to/personal-workbench
cd "$REPO/packages/workbench-client" && npm install && npm run build
cd "$REPO/packages/workbench-mcp" && npm install && npm run build
cd "$REPO/packages/workbench-cli" && npm install && npm run build
```

## 可执行入口（无需全局安装）

仓库内绝对路径（替换 `REPO`）：

| 入口 | 命令 |
| --- | --- |
| MCP stdio | `node REPO/packages/workbench-mcp/dist/index.js` |
| CLI | `node REPO/packages/workbench-cli/dist/index.js` |

可选：在 `packages/workbench-cli` 或 `packages/workbench-mcp` 下执行 `npm link`，之后可直接运行 `workbench-cli` / `workbench-mcp`（依赖已 `npm link @personalworkbench/client` 时）。

为方便记忆，也可使用仓库脚本（均调用上述 `dist`）：

```bash
# MCP 全流程验收（需已启动后端，默认连 19080 或设 WORKBENCH_BASE_URL）
node REPO/scripts/verify-ai-channel.mjs

# CLI 冒烟（同上）
WORKBENCH_BASE_URL=http://127.0.0.1:8080 bash REPO/packages/workbench-cli/verify-cli.sh
```

## 发放 API 令牌

```bash
REPO=/path/to/personal-workbench
CLI="node $REPO/packages/workbench-cli/dist/index.js"

# 1. 登录（会话 JWT 写入 ~/.config/personal-workbench/config.json，权限 600）
$CLI login -u admin -p '***' --base-url http://127.0.0.1:8080

# 2. 创建 AI 令牌（明文仅显示一次，并写入 config 的 apiToken）
$CLI token create -n "codex-home"
# 仅需求写入：$CLI token create -n "req-only" --scopes requirements
# 仅问题写入：$CLI token create -n "issue-only" --scopes issues
# 省略 --scopes 与历史令牌等价：issues + requirements 均可
```

也可在已登录网页会话下调用 `POST /api/ai/tokens`（需用户 JWT，**不可**用 API 令牌调用）。

## MCP 配置示例（Cursor / Codex / Claude Desktop）

```json
{
  "mcpServers": {
    "personal-workbench": {
      "command": "node",
      "args": [
        "/ABS/PATH/personal-workbench/packages/workbench-mcp/dist/index.js"
      ],
      "env": {
        "WORKBENCH_BASE_URL": "http://127.0.0.1:8080",
        "WORKBENCH_API_TOKEN": "wb_…"
      }
    }
  }
}
```

Orca / Cursor Agent 要点：只用 `wb_` 令牌，不要把 `admin` 密码写进 MCP 配置；`WORKBENCH_BASE_URL` 指向本机或可信 HTTPS 工作台，不会把令牌或客户数据发到第三方。

## CLI 示例

```bash
export WORKBENCH_BASE_URL=http://127.0.0.1:8080
export WORKBENCH_API_TOKEN=wb_…

workbench-cli issues record -k incident-20251220-001 -t "支付超时" --system billing --note "AI 首次记录"
workbench-cli issues update 12 --occurrence --note "晚间再次出现"
workbench-cli issues search -q 支付 --json
workbench-cli issues get 12

# 需求（公司链接只保存为外部入口，服务端不抓取）
workbench-cli requirements record -k req-20251220-001 -t "登录改版" \
  --url "http://corp.example/require/1001" --project-id 1 --note "补背景与验收" --json
workbench-cli requirements update 42 --note "联调下一步" --status o2 --json
workbench-cli requirements search -q 登录 --json
workbench-cli requirements get 42
workbench-cli projects --json
```

## 需求幂等与冲突

- `idempotencyKey`（最长 64）或 `requirementUrl`（规范化后去重）重复写入返回已有 `taskId`，`created: false`。
- 同一键或同一规范化链接下，若标题/项目等关键指纹与已存记录不一致，返回冲突（409），不会静默覆盖；请用 `update_requirement`。
- 所属项目必须已存在：优先 `projectId`，或唯一匹配的 `projectName`；多项目歧义时接口返回可选列表说明。

## 幂等与时间线（问题）

- `idempotencyKey`（最长 64 字符）相同则返回已有记录，`created: false`。
- 处理过程以 `issue_timeline` 追加：`note`、`steps`、`status`、`occurrence` 等，不覆盖历史。
- `recordOccurrence` / `update_issue` 的 `recordOccurrence: true` 会增加 `occurrenceCount` 并更新 `lastSeenAt`。

## 撤销令牌

`POST /api/ai/tokens/{id}/revoke`（用户 JWT）或重新 `token create` 后停用旧令牌。撤销后该 `wb_` 令牌立即无法调用 API。

## 验证清单（2026-12-20 实测边界）

### 环境与端口

| 用途 | 前端 | 后端 | 数据库 |
|------|------|------|--------|
| **正式** | Vite `5173`（代理 → `8080`） | `java -jar` **`8080`**，Orca `orca terminal create --keep-open` | `backend/data/workbench.db`（验收不写样本需求） |
| **隔离 UI / MCP** | `WORKBENCH_DEV_API_TARGET=http://127.0.0.1:19080 npm run dev -- --port 5174`（本机请用 **`http://localhost:5174`** 访问，避免仅监听 `::1` 时 `127.0.0.1` 拒连） | 同 jar **`--server.port=19080`**，`SPRING_DATASOURCE_URL=jdbc:sqlite:/tmp/wb-ui-isolated.db` | `/tmp/wb-ui-isolated.db`（可种子 ≥25 条需求测分页） |

验收后关闭隔离终端与 `5174`/`19080` 进程；正式 **`8080`/`5173` 保持在线**。

### 自动化

- MCP/CLI 通道：隔离 **19080** 上 `packages/workbench-mcp/verify-channel.mjs`、`packages/workbench-cli/verify-cli.sh`（含需求四工具）。
- **需求页 UI**（隔离 **5174**）：`ego-browser nodejs < scripts/verify-requirements-ui.mjs`（默认列表+分页/筛选回第一页、只读详情、显式新增/取消、保存、详情编辑）。
- **`wb_` scope**：`backend/src/test/java/com/personalworkbench/config/ApiTokenScopeIntegrationTest.java`（无 scope 旧令牌=issues+requirements；仅 `issues` / 仅 `requirements` 互斥；撤销 401）。本机 `mvn test -Dtest=ApiTokenScopeIntegrationTest` 依赖可解析的 Spring Boot parent POM；隔离 **19080** 上亦可用用户 JWT `POST /api/ai/tokens` 造令牌后 `curl /api/ai/issues/search` 与 `/api/ai/requirements/search` 对照状态码。

正式启用前：`bash scripts/backup.sh`；后端须在 `backend/` 目录启动（相对路径 `data/workbench.db`）。

未纳入：`npx` 发布到 npm、远程 HTTPS 域名上的 MCP、桌面壳内合并搜索、需求页原生登录表单（JWT 经 `localStorage` 键 `workbench.token` 注入）。

常规回归：`cd backend && mvn -s maven-settings.xml -Dtest=WorkbenchExtensionServiceTest,IssueAiServiceTest,RequirementAiServiceTest,ApiTokenScopeIntegrationTest test`；`cd frontend && npm run build`。