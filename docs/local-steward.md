# 工作台管家与本机受限 Magpie 网关（2026-12-31）

## 目的与状态

- 本文记录 Mac 既有受信入口 `https://127.0.0.1:18443/` 的工作台管家独立页、全局右侧对话抽屉与本机受限网关，保留原有 `/assistant` 排查助手页、五入口和首页结构，不在首页堆叠管家卡片。**V6 后记（2026-12-31）**：`/steward` 与同一管家网关代码已随 V6 发布腾讯云正式环境（云端 systemd `personal-workbench-steward` 仅监听 `127.0.0.1:19444`，Caddy 精确 `/api/steward/*` 同源反代并复用工作台 JWT），本文的本机 18443 路由仍然有效；云端备份、模型边界与验收见 [`releases/2026-12-31-v6-cloud-steward.md`](releases/2026-12-31-v6-cloud-steward.md)。
- 本机管家直接复用同机真实 Magpie（`POST http://127.0.0.1:3425/v1/chat/completions`、模型 `opendesign/deepseek-v4.1-flash-1214`、既有 0600 私有认证配置），不接模拟服务。云端 V6 的管家用 `/opt/personal-workbench/steward/model-config.json`（0600）配置经实测可达的 Open Design 兼容上游与模型 `deepseek-v4.1-flash-1214`，不把云机 `127.0.0.1` 当作 Mac；本机 18443 与云端各自使用自己的配置与业务 API。

## 页面入口与会话

- 独立页：`https://127.0.0.1:18443/steward`；顶栏“工作台助手”按钮打开右侧抽屉，保留当前页面并支持 `Esc` 关闭（`frontend/src/app/router.ts:71-80`、`frontend/src/features/shell/TopBar.vue:105-113`、`frontend/src/features/shell/AppShell.vue:6-71`、`frontend/src/features/steward/StewardDrawer.vue:9-51`）。
- 独立页与抽屉共享同一份会话和草稿状态，存于当前浏览器 `sessionStorage` 并按范围键隔离；同样请求刷新时未完成的回复转为可重试错误，正在确认的草稿转为“可能已部分写入”的失败态，避免静默丢失或重复提交（`frontend/src/stores/steward.ts:42-89`）。
- 当前页面可自动识别范围：项目路由取该项目；问题详情、需求详情、带 `issue` 的 `/assistant` 取其所属项目；其余默认“整个工作台（含无项目任务）”。也可在管家内显式切换项目或整个工作台；存在未确认草稿时禁止切换范围并提示，防止串话或草稿错写（`frontend/src/stores/steward.ts:242-333`、`frontend/src/features/steward/StewardConversation.vue:209-225`）。

## 查询、草稿与人工确认

- 真实模型只做意图规划：输出受限 JSON（查询、时间线追问、草稿、修改/取消草稿、交接或澄清），不能执行 SQL、访问任意 URL、编造统计或确认写入（`scripts/local/steward-gateway.mjs:33-95`、`:371-410`、`:1483-1526`）。
- 业务数据只由网关服务端按固定白名单 API 读取：项目、需求、问题与详情/时间线、项目任务、今日独立任务和未安排收件箱。统计、来源、可点击原记录由服务端依据真实查询结果生成，模型不返回统计数字或伪链接（`scripts/local/steward-gateway.mjs:650-868`、`:1210-1481`）。
- 送模上下文仅含当前范围、用户输入、截断的最近历史（最多 8 条/4000 字符）、上一轮结果引用（标题/状态或序号）和当前草稿；不送登录凭证、完整业务列表、完整时间线或本地数据（`scripts/local/steward-gateway.mjs:214-289`、`:1491-1525`）。
- 项目序号与项目名：`modelContext.projects` 提供当前范围可见活跃项目的序号与名称，模型将“第二个项目”或项目名称映射为 `query.projectId` 后，服务端在当前授权范围内切换临时上下文查询并标明项目范围，避免混合问法退化成全工作台统计；项目范围下跨项目请求被拒绝并提示切换范围（`scripts/local/steward-gateway.mjs:86-87`、`:1524-1539`、`:1590-1644`）。
- 原记录焦点：从管家结果打开问题/需求/任务详情后，前端只把 `{kind,id}` 作为 `focusRecord` 发给网关，服务端按当前权限核验并解析最小标题、状态与链接；抽屉继续问“它/当前记录”时优先使用该焦点，非法或越权引用不解析（`frontend/src/stores/steward.ts:336-350`、`:466-473`、`:693-706`、`scripts/local/steward-gateway.mjs:277-301`、`:1506-1523`、`:1646-1664`）。
- 新增问题/待办先进入可编辑草稿：支持独立、关联项目/需求/任务/问题，支持今天/明天/后天/指定日/未安排与分类；可修改或取消，模型无权确认（`scripts/local/steward-gateway.mjs:291-369`、`frontend/src/features/steward/StewardDraftCard.vue:277-464`）。
- 只有用户显式点击“确认”才调用既有业务写接口。网关先校验范围、关联与草稿内容，再通过私有操作账本（`~/Library/Application Support/Personal Workbench Local/steward-ledger.json`，`0600`）和服务端幂等键防重；相同草稿重复确认返回 `duplicate=true`，同标识改内容返回 409；部分写入失败后重试复用已创建记录，不重复建任务或问题。确认成功后派发 `workbench:steward-changed`，项目、任务、问题、需求与今日任务列表刷新并给出原记录链接（`scripts/local/steward-gateway.mjs:528-592`、`:1843-2075`、`frontend/src/stores/steward.ts:556-633`、`frontend/src/features/project/ProjectPage.vue:89-93` 等）。
- 待确认草稿存在时，输入明确的“确认/确认吧/就这样/按这个来”走与按钮相同的确认接口，不会交给模型口头声称已写入；带修改、附加条件、否定或仅要求“确认一下标题”的输入仍走自然语言规划，不直接写入（`frontend/src/features/steward/confirm-intent.ts:1-10`、`frontend/src/features/steward/StewardConversation.vue:91-102`、`frontend/src/stores/steward.ts:603-620`）。
- 对话与确认请求标记 `silentError`，失败提示留在页面内或草稿卡片上并保留重试，不叠加右下角全局 Toast 遮挡抽屉输入框（`frontend/src/shared/lib/http.ts:4-8`、`:72-79`、`frontend/src/features/steward/api.ts:68-84`）。
- 问题卡片可显式“交给排查助手”，只站内跳到 `/assistant?issue=:id`；仍由用户确认脱敏摘要并主动发送，仍保留人工确认回填，管家不自动发消息或写入排查结果（`frontend/src/features/steward/StewardConversation.vue:113-115`、`:339-364`、`scripts/local/steward-gateway.mjs:1566-1594`）。

## 本地确定性指代与上下文恢复（2026-12-31）

- 网关每轮由 `scripts/local/steward-reference.mjs` 维护版本化 tracker：按时间记录最近提及的 `project/issue/requirement/task/standalone` 实体（id、标题、所属项目、来源轮次）与按类型区分的最近列表（`mixed/issue/requirement/todo/project`）；上限 24 个实体、8 个列表、每列表 12 项，标题 60 字、项目名 30 字，旧字段白名单校验拒绝超限或跨轮数据。
- 本地解析“刚才那个 / 那个问题 / 它 / 第二个 / 排第二的那个 / 第3个 / 最后一个 / 上一个 / 第一个”等指代：序号优先映射到对应类型最近列表，名词映射到最近同类型实体或焦点；问题序号不会套到需求或待办列表。类型不匹配、越界、无实体或无候选时直接给出明确提示；多候选歧义列出最多 3 条候选让用户用一句话选择，不交给模型猜。项目范围内“这个项目”解析为当前范围项目，整个工作台范围不猜测（`scripts/local/steward-reference.mjs:32-43`、`:374-430`、`:538-707`）。
- 模型 prompt 显式注入 `modelContext.tracker`（最近实体与列表摘要）与 `modelContext.resolvedReference`（本地解析结果），保留 `focusRecord`、`previousResults` 兼容；模型返回的 `reference.id`、`relatedId` 必须来自真实查询、焦点、草稿或本地解析集合，否则网关拒绝（`scripts/local/steward-gateway.mjs:94-103`、`:1680-1716`、`:1793-1804`、`:1860-1876`）。
- 新增草稿的关联目标走同一套本地解析；草稿卡片显示“确认后将关联到 问题「…」 / 所属项目：… / 查看原记录”，确认前即可核对目标，确认后只更新被指代问题的时间线，不会写错同名跨项目记录（`frontend/src/features/steward/StewardDraftCard.vue:425-446`、`scripts/local/steward-gateway.mjs:1226-1338`）。
- 前端 `frontend/src/stores/steward.ts` 将 `scopeKey/sessions/drafts/trackers/focus` 持久化在 `sessionStorage`（不含 token）；刷新或落在 `/today`、`/knowledge` 等无关路由后再回到 `/steward` 或打开顶栏抽屉时，自动恢复范围、正在关注记录、会话消息与 tracker 列表，可直接继续“它/刚才第二个问题”。轻量上下文条显示“正在关注 问题「…」”并支持一键“清除关注”；范围选择器保留切换整个工作台/项目，切到其他项目会清掉不属于该范围的关注（`frontend/src/features/steward/context-state.ts:37-72`、`:233-263`、`frontend/src/stores/steward.ts:140-152`、`:340-405`、`frontend/src/features/steward/StewardConversation.vue:257-284`）。
- 验证（2026-12-31）：`node --test scripts/local/steward-reference.test.mjs` 8 项、`scripts/local/steward-gateway.test.mjs` 16 项、`scripts/local/learning-gateway.test.mjs` 11 项全部通过；前端 `npm test` 19 项、`npm run build` 通过。隔离临时库（`19873/19882/19893`，虚构数据）+ 真实本机 Magpie + 真实浏览器 32 项通过：隔 5 轮以上交叉问需求/待办/不同项目后“刚才第二个问题”仍命中项目 B 问题列表第 2 项；“它现在什么状态”准确；草稿关联显示并确认写入到正确项目的问题（同名跨项目问题时间线不变，`#6` 0→1、同名 `#2` 不变）；`/today`、`/knowledge` 刷新后打开抽屉与回到 `/steward` 保持范围、关注、会话消息，且可用恢复的 tracker 直接按“刚才第二个问题”继续；1440/390 双主题与抽屉无横向溢出，上下文条可换行，控制台/HTTP 错误为零。正式 `https://127.0.0.1:18443/` 只读复验 22 项通过；正式云端 21 张表只读前后计数与最新时间一致，真实 8090 会话数保持 20，未向真实业务数据送模或发送排查消息。

## 本机路由、运行与依赖

- 本机 Caddy（`dist/personal-workbench-1.0.0-macos-20261221/config/desktop-https/Caddyfile:5-26`）精确分流：
  - `/api/steward/*` → `127.0.0.1:19444`（本机管家网关）
  - `/api/learning-plans/status`、`/api/learning-plans/generate` → `127.0.0.1:19443`（已有本机学习网关）
  - 其余 `/api/*`、`/uploads/*` → `127.0.0.1:19080`（既有隧道到腾讯云 V5 sidecar）
  - 其余静态与 SPA 路由 → 本机 `frontend/dist`
- 管家网关代码：`scripts/local/steward-gateway.mjs`（Node 22，零第三方依赖），仅监听 `127.0.0.1:19444`；健康接口 `GET /api/steward/health`、对话 `POST /api/steward/chat`、确认 `POST /api/steward/confirm`。Magpie Bearer 复用 `~/Library/Application Support/Personal Workbench Local/magpie.json`（目录 `0700`、文件 `0600`），不进入仓库、前端、日志或文档。
- 常驻方式：`~/Library/LaunchAgents/com.luyan.personal-workbench.local-steward.plist`（`RunAtLoad`、`KeepAlive`），使用绝对 Node 22 路径；日志在 `~/Library/Application Support/Personal Workbench Local/logs/steward-gateway.log`，仅输出启动/错误类型，不记录请求正文、用户输入、令牌或模型输出。开发环境 Vite 仅在回环代理 `/api/steward` 到 `19444`，生产构建不启用 Vite 代理（`frontend/vite.config.ts:15-19`）。
- 运行依赖：本机 18443 Caddy 与 watchdog、19080 隧道（同时提供登录校验及云端业务 API）、云端正式业务数据、本机 3425 Magpie、Node 22 与对应 LaunchAgent。任一不可用时页面明确显示离线/错误并允许重试，不伪造回复或结果。

## 安全边界

- 网关仅接受回环连接，要求 Caddy 注入的 HTTPS 转发头、精确 `https://127.0.0.1:18443` 的 `Origin`/`Referer`，带 `Sec-Fetch-Site` 时只允许 `same-origin`；绕过 Caddy 直连返回 403。
- 所有管家接口要求工作台 Bearer JWT，只把该 Authorization 发往既有 `http://127.0.0.1:19080/api/auth/me` 校验登录；不向 Magpie 转发 Cookie、登录令牌、完整业务记录或云端数据库访问权（`scripts/local/steward-gateway.mjs:121-144`、`:446-484`）。
- 固定上游地址和模型，没有可配置的通用 URL、SQL、模型或任意代理；请求体上限 32 KB、拒绝未知字段、不发送 CORS 放行头，不访问云端新增端口或本机非 3425 服务。
- V6 起云端公网 `http://101.34.207.232/` 已包含同源 `/api/steward/*`，由云端 Caddy 转发到云端回环 `127.0.0.1:19444` 网关；该网关只访问云端业务 API（`http://127.0.0.1:8080`）与 0600 私有配置指定的上游模型，不代理也不暴露 Mac 的 `3425/8090`，不新增公网端口。由于浏览器非安全上下文禁止公网 HTTP 页面访问 Mac 回环，公网 `/assistant` 与“交给排查”仍提示使用 `https://127.0.0.1:18443/assistant`，不放宽浏览器安全策略。

## 操作与回滚

查看本机网关（只操作已核实的 LaunchAgent，不按端口杀进程）：

```bash
launchctl print gui/$(id -u)/com.luyan.personal-workbench.local-steward
lsof -nP -iTCP:19444 -sTCP:LISTEN
launchctl kickstart -k gui/$(id -u)/com.luyan.personal-workbench.local-steward
```

查看 18443 Caddy：

```bash
PID=$(lsof -nP -iTCP:18443 -sTCP:LISTEN -t | head -1)
ps -p "$PID" -o command=
```

回滚本次本机管家接入（不改云端）：

1. 恢复 Caddy 配置为不含 `/api/steward/*` 的上一版（已在私有备份 `~/Library/Application Support/Personal Workbench Local/backups/steward-20261231-112747/Caddyfile.before` 保存，仍保留学习网关精确路由）；`caddy validate` 后只重启归属明确的 Caddy，由既有 watchdog 拉起。
2. 停用并移除 LaunchAgent：`launchctl bootout gui/$(id -u)/com.luyan.personal-workbench.local-steward`，将 plist 与该网关私有 ledger 移出或删除。
3. 如需恢复到上一版前端，重新构建/部署本机静态；云端未改动，无需云端回滚。管家网关停用后 `/steward` 页面与抽屉会显示离线，不影响 `/assistant`、学习网关、云端业务数据和 8090 排查助手。

## 验证记录

- 构建与单测（更新至 2026-12-31）：`frontend` 的 `npm run build` 通过、`npm test` 19 项通过（含 `steward-context-state` 跨路由恢复与 tracker 追加）；`node --test scripts/local/learning-gateway.test.mjs scripts/local/steward-gateway.test.mjs scripts/local/steward-reference.test.mjs` 共 35 项通过（学习 11、管家 16、本地指代追踪 8，含隔 5 轮以上序号指代、跨类型拒绝、歧义候选、草稿关联目标、伪造引用 ID 拒绝）。
- 2026-12-31 首次使用者试用与优化（隔离库 + 真实本机 Magpie）：修复前真实复现了项目序号/项目名查询丢失范围、口述“确认”不执行现有草稿、点开原记录后追问“它”失去指代、失败 Toast 遮挡抽屉输入框、390px 新回复滚出视口等问题；修复后主流程 15 项、真实空查询 1 项、1440/1024/390 双主题与抽屉/移动端新建流程均通过，控制台无错误、无横向溢出。正式 18443 再次完成 27 项只读验收，仍不向真实业务数据送模、不写业务记录。
- 隔离真实 Magpie 回归（临时 SQLite、独立端口 `19973/19982/19993`、虚构数据、真实本机 Magpie，未触发付费云模型）：64 项通过，覆盖自然语言查询与多轮“第二个进展到哪了”→“明天跟进”、范围切换/防跨项目串话、草稿编辑/取消/显式确认、新问题与待办、关联问题时间线、未安排收件箱、重复确认防重与冲突、部分失败重试、断连/重连与失败重试、站内交接 `/assistant?issue=:id`（无弹窗、未发真实排查消息）、双主题、1024/390 布局和无控制台错误。
- 正式受信入口只读验收（`https://127.0.0.1:18443/`，真实云端数据）：27 项通过，确认首页真实加载且无新增管家卡片、顶栏抽屉与 `/steward` 在线可用、五入口页面加载、学习状态已配置且模型正确、`/assistant` 可加载 20 条历史会话、深色与 390px 无横向溢出、无控制台错误；真实 8090 会话数保持 20，未发送消息。云端正式库 21 张表只读前后计数与最新时间完全一致；公网 index 仍为 `138188d6...`、主/sidecar JAR 仍为 `062e4715...`、公网管家接口 401，未部署云端。（该条为 V6 发布前记录；V6 已部署云端，见发布记录。）
- 备份：本机配置与原有学习入口 LaunchAgent 备份位于 `~/Library/Application Support/Personal Workbench Local/backups/steward-20261231-112747/`（`Caddyfile.before`、`Caddyfile.after`、原 `com.luyan.personal-workbench.local-learning.plist` 与 `SHA256SUMS`，目录 `0700`、文件 `0600`）；改造前源码基线在 `.../backups/steward-20261231-105847-source/`（`source-backup.tar.gz`、`worktree.diff`、`git-status.txt`、`untracked-files.txt` 与 `SHA256SUMS`）。管家 LaunchAgent `com.luyan.personal-workbench.local-steward` 为本次新增，回滚时停用并移出。

## 限制与注意事项

- 本机文档中的 LaunchAgent 仅用于 Mac 18443；V6 腾讯云正式环境已部署云端管家（公网 `/steward` 与抽屉在线、云端模型 `configured=true`），本轮云端正式库只做真实模型只读查询，写入/确认/防重/重试仅在云端隔离临时库用虚构数据验证；正式 18443 仍只做只读验收，不将真实业务记录送入模型。
- 真实 Magpie 的意图规划存在模型随机性；已用多轮真实请求验证提示词和规则，后续更换模型或服务不可达时可能需重新验收，页面会如实提示失败而非伪造结果。
- 本地 tracker 与范围/关注仅持久化在当前标签页 `sessionStorage`，关闭标签或换浏览器不保留；单个最近列表最多记 12 项、最多保留 8 个列表与 24 个实体，被截断的更早序号会明确提示重新查询。指代解析覆盖常见序号/名词/代词模式，复杂语义仍由真实模型做最终规划；跨项目指代仍受当前范围约束，需要在范围选择器显式切换，服务端会拒绝越权查询而不是静默返回其他项目数据。
- 重新安装 Mac 客户端包或运行 `setup-desktop-https.sh` 可能覆盖本机 Caddy 路由；需重新保留学习与管家精确路由及对应 LaunchAgent。未恢复 Electron 打包，未修改真实 Magpie、云端数据或 8090 服务。V6 源码、测试、生产静态与发布文档已提交并推送 `origin/main`（代码提交 `9ca4c46`）。
- V6 云端发布后限制：云端管家单一真实模型偶有混合问法只返回需求列表（如“有哪些项目？分别有哪些未完成的需求？”），来源与卡片仍为真实云端数据；需要完整分项时可拆成两问。云端模型凭据来自既有 Open Design access，后续若过期需仅更新云服务器 0600 `model-config.json` 并重启已核实的 `personal-workbench-steward`；未配置时页面会显示“当前公网入口未配置模型服务，请在本机打开 https://127.0.0.1:18443/steward 使用 AI 管家；手动管理功能不受影响”。未对云端学习网关配置模型，云端 `/learning` 仍为未配置、可手动创建；公网 HTTP 仍不能直连 Mac 排查助手。
