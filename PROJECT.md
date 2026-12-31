# Personal Workbench 项目概览

## 定位

单人使用的个人开发工作台，管理项目和任务，并逐步扩展为需求、线上问题、Markdown 知识和 AI 学习的统一入口。

## 当前实现

- 前端：Vue 3、TypeScript、Vite；按 `app / entities / features / shared` 组织。
- 后端：Java 17、Spring Boot、MyBatis-Plus、SQLite；业务数据由后端持久化。
- 已有项目、任务、多维表格/看板、任务 Markdown 详情、首页、今日任务、历史收件箱兼容数据、今日计划和能力库。Mac 桌面壳提供部分本地能力。
- 具体运行与构建命令以 [README.md](README.md) 和项目实际脚本为准。阶段 0–4 增量能力已在 2026-12-20 完成构建、单元/样本测试与隔离浏览器/API 验收（临时 SQLite 与端口 19080，未读取真实资料目录）。
- 2026-12-29 在现有项目上增量完成五入口 V2：今天聚合、工作（项目/表格/看板/需求/问题）、知识库、学习、AI 工具箱；新增 TraceBot 人工回填与学习关联两套持久化能力，并保留旧路由及原有表格/视图配置。
- 2026-12-30 在 `main` 未提交工作区完成 V3/V4 本机反馈改造：无项目今日独立任务、持久工作分区导航、原生 `/assistant` 同页排查助手、受信本机 TraceBot 入口迁移与人工确认回填；已随 2026-12-31 精简版（V5）一并发布到腾讯云。
- 2026-12-30 在独立隔离 worktree 完成精简改造；2026-12-31 按差异清单增量集成到 `main` 未提交工作区并发布 V5：首页聚焦快速添加和今天要做的事；收件箱入口合并到今日任务的“未安排”筛选并兼容旧 `/inbox` 链接；知识库只保留检索、浏览和打开笔记，旧 `/resources` 只读兼容；学习改为一句话 AI 生成学习计划，确认前不落库、旧学习关联进度保留；站内排查助手以 `/assistant` 原生内嵌页保留，不新开窗口。

## 一期增量能力（阶段 0–4）

按 [扩展开发文档](docs/02-工作台能力扩展方案.md) 增量实现：需求模板复用现有任务与详情，新增问题记录、云端资源（链接或通用文本）、本机文件资源、Mac 授权目录 Markdown 索引、分源搜索与首页卡片。问题记录页以列表为第一屏：REST `page`/`size` 服务端分页，旧调用省略分页参数仍得全量数组（上限 200）；UI 仅按钮/深链进入新增，取消或保存后回到列表并刷新。第一期不打通公司自建需求系统与流水线，不自动上传工作 Markdown 到云端。阶段 5 未实施。AI 助手 MCP/CLI 与 API 令牌见 [`docs/03-ai-assistant-mcp-cli.md`](docs/03-ai-assistant-mcp-cli.md)。

## 部署与数据边界

采用“云端任务数据 + 本地工作 Markdown”：云端仅保存用户主动创建的结构化数据，本地目录与正文索引只在明确授权的 Mac 上保存。普通浏览器和手机无法读取本机目录。桌面壳默认不加载远程 HTTP 页面，须在本机配置固定的 HTTPS 来源；默认无目录授权，旧能力库扫描/安装也需显式启用。统一搜索的桌面端云端选项默认关闭，勾选后才把关键词发往云端。

- 2026-12-30 已按用户明确授权完成腾讯云正式环境 V2 发布：主服务与旧客户端 sidecar 使用工作区构建的未提交制品（JAR SHA-256 `22e17f90d6b3353a1793d629f21b192b577edfebe45bee3ce1c1abc2c7eea305`，前端入口 `d23dad819c698ed1f64da735c9c5959fe9f1c1cff260641089784207ab8fe21e`），未改变鉴权、端口和网络暴露，未推送源码。备份、回滚、基线计数与验收限制见 [`docs/releases/2026-12-30-v2-cloud.md`](docs/releases/2026-12-30-v2-cloud.md)。
- 2026-12-31 已按用户明确授权完成腾讯云正式环境 V5（精简版 + V3/V4）发布：主服务与旧客户端 sidecar 使用本工作区未提交构建的 JAR（SHA-256 `062e471575eb592893576234bb8ab95ea7c0ecaa8085ba0e4be7c5238aba3012`，前端入口 `138188d66beebbb8eb2aaf0f2c4f2e3f5696feca8d3a947872aec88215233cec`），静态入口与 18443 旧客户端链路一致；未改变鉴权、端口、防火墙或网络暴露，未提交、未推送源码。正式入口为 `http://101.34.207.232/` 与既有受信客户端入口 `https://127.0.0.1:18443/`；公网 HTTP 受浏览器安全上下文限制不能直连 Mac 回环助手，云端也默认不配置学习模型网关。发布备份、真实数据基线、迁移、回滚与限制见 [`docs/releases/2026-12-31-v5-cloud.md`](docs/releases/2026-12-31-v5-cloud.md)。
- 2026-12-31 本机受信入口 `https://127.0.0.1:18443/` 完成未发布云端的本地热修复：Caddy 仅将 `/api/learning-plans/status` 与 `/api/learning-plans/generate` 精确转发到本机回环 `127.0.0.1:19443` 的受限学习网关（固定 Magpie `POST http://127.0.0.1:3425/v1/chat/completions`、模型 `opendesign/deepseek-v4.1-flash-1214`，标准 Bearer 仅存 0600 私有配置），其余 `/api/*`、`/uploads/*` 仍走 `127.0.0.1:19080` 云端 sidecar，学习计划列表、保存、完成/撤销与删除仍由腾讯云 V5 持久化。18443 静态前端改由本机 `frontend/dist` 提供，以承载助手旧入口自动恢复热修复；云端公网静态与主/sidecar 制品未改（仍为 `138188d6...` / `062e4715...`）。运行、安全边界和回滚见 [`docs/local-learning-gateway.md`](docs/local-learning-gateway.md)。
- 2026-12-31 在同一本机受信入口新增工作台管家（**未发布云端**）：Caddy 精确将 `/api/steward/*` 转发到本机回环 `127.0.0.1:19444`，由 Node 22 LaunchAgent `com.luyan.personal-workbench.local-steward` 运行，复用同一 Magpie 私有 Bearer 配置和 0600 操作账本；其余业务 API 仍走 `19080` 腾讯云 V5 sidecar，云端公网制品、鉴权与正式数据未改。提供 `/steward` 独立页与顶栏全局右侧抽屉，聊天上下文按当前项目/整个工作台隔离，模型只做意图规划，真实业务查询与统计由白名单 API 服务端完成，新增仅生成可修改草稿、用户显式确认后才写，详见 [`docs/local-steward.md`](docs/local-steward.md)。
- 2026-12-31 已按用户明确授权完成腾讯云正式环境 V6（精简版 + 工作台管家）发布：主服务与旧客户端 sidecar 使用本工作区构建的 JAR（SHA-256 `6c50f6e8cdec848a30f82442c8e3188e925d0849189567e132ffa703199d03d7`，前端入口 SHA-256 `3f5668103b39d05169e13e1e9f8967bcc5bfde1af30b340505cc0c2b2ef1211f`），云端部署同款 `/steward` 页、顶栏全局抽屉与受限管家网关（systemd `personal-workbench-steward` 仅监听 `127.0.0.1:19444`，Caddy 精确 `/api/steward/*` 同源反向代理并复用工作台 JWT 鉴权）；云端管家模型通过 0600 私有 `model-config.json` 接入经实测可达的 Open Design 兼容上游与 `deepseek-v4.1-flash-1214`，未新增公网端口、未改鉴权、未写正式数据。云端学习模型仍未配置，公网 `/assistant` 因浏览器安全上下文限制提示使用 `https://127.0.0.1:18443/assistant`；本机 18443 的 Magpie 学习/管家路由与 8090 链路保持可用。发布备份、真实数据基线与回滚见 [`docs/releases/2026-12-31-v6-cloud-steward.md`](docs/releases/2026-12-31-v6-cloud-steward.md)。
- 2026-12-31 完成排查助手同源代理修复并向公网静态更新前端（新入口 `ccabfd01740daa189af7f5ab69915ef7e1a965c61890e9154e1276150b06186a`）：本机回环页面默认经 `https://127.0.0.1:18443/__tracebot` 映射到 `127.0.0.1:8090`，不再依赖浏览器直连；`setup-desktop-https.sh` 模板固定生成 `/__tracebot/*`、学习 `19443` 精确路由、管家 `19444` 路由与静态 SPA 回退。云端 JAR、业务服务、Caddy 与数据库未变、未重启；备份与回滚见 [`docs/releases/2026-12-31-v7-assistant-proxy.md`](docs/releases/2026-12-31-v7-assistant-proxy.md)。

站内排查助手以 `/assistant` 原生子页嵌入工作台，不调用 `window.open`、`window.opener` 或 `postMessage`；旧 `/issues/:id/trace` 重定向到 `/assistant?issue=:id`。主导航与工作页入口直接进入 `/assistant`，不强制关联问题；问题上下文只在显式带 `issue` 参数时显示，脱敏摘要仍需人工确认后才填入输入框，且不自动发送。公开 HTTPS 入口保存在工作台服务；用户显式填写的 `localhost`、`127.0.0.1`、`[::1]` 回环根地址只保存在当前浏览器本机（`workbench.assistant.localEntry.v1` 为权威键，旧 V3 键迁移后清理；默认 8090 也持久化覆盖，任意子路径、公网地址和凭据不成为 API 根）。本机回环页面（`127.0.0.1` / `localhost` / `[::1]`，含 18443 与隔离预览）默认经同源 `/__tracebot` 代理访问本机 TraceBot，不再由浏览器直连 8090；Vite 开发/隔离预览同样提供该前缀。显式保存的非默认合法自定义回环根仍兼容；旧默认直连地址与 19390 等失效预览地址会自动清理并回退同源通道。同源响应严格校验 JSON envelope 与 SSE `content-type`，代理误返回 SPA HTML 时明确判错而不是标记在线。非本机来源（公网 HTTP）不请求 8090，显示“请在本机打开排查助手”及“打开本机入口 / 复制地址”操作。人工确认回填仍通过幂等接口更新问题状态、根因/下一步与时间线，失败保留输入；`issue_tracebot_record.idempotency_key` 唯一约束防重复。

学习页不复制 Orca 台账：旧学习关联只引用已有任务和不透明本地笔记标识，进度由关联任务子任务完成状态实时派生，仍保留在折叠区“旧版任务关联进度”；未配置或无数据时显示准确空态。新的一句话学习计划独立存储在 `learning_plan` 与 `learning_plan_step`，不依赖项目、任务或待办，不自动向项目或今日任务写入内容。生成时只把用户主动填写的学习目标、当前基础（可选）和每日分钟（可选）发送到后端显式配置的 OpenAI-compatible 模型网关（`WORKBENCH_LEARNING_AI_BASE_URL`、`WORKBENCH_LEARNING_AI_MODEL`、可选 `WORKBENCH_LEARNING_AI_API_KEY`、`WORKBENCH_LEARNING_AI_TIMEOUT_SECONDS`）；默认地址为空，云端不默认指向 `127.0.0.1:3425`，仅在本机可信环境显式设置。Mac 正式受信入口 18443 现已由本机受限网关仅为 `/api/learning-plans/status` 与 `/api/learning-plans/generate` 接入本地 Magpie，计划列表、保存、完成/撤销和删除继续走云端；公网入口仍显示未配置。不查询工作台数据库、不读取上传或本地私有资料，密钥只在私有配置或后端且不返回前端或写入日志；生成结果只是预览，用户修改并确认保存后才落库，失败时保留输入并提供手动创建。

## 开发约定

- 复用现有项目/任务模型和现有分层，不建立平行的任务系统。
- 保留现有项目列表、任务表格/详情、多视图及分组、排序、筛选、字段配置；需求模板仅作为可选增强，不改变已有数据与操作方式。
- 新后端接口遵循项目现有统一响应、鉴权与错误处理；表结构同时维护 `docs/sql/schema.sql` 和 `backend/src/main/resources/schema.sql`。
- 一期新增 `requirement`、`issue_record`、`resource_link`；V2 新增 `learning_track`、`tracebot_config`、`issue_tracebot_record`；V3 为原有 `inbox_task` 增量补 `scheduled_date`、`category`、`completed_at` 三列；一句话学习计划新增 `learning_plan`、`learning_plan_step`。`SchemaMigrator` 以 `CREATE TABLE/INDEX IF NOT EXISTS` 和 `PRAGMA table_info` 幂等升级存量 SQLite，只增列、不改已有值、不删旧数据；依赖迁移列的索引只能由迁移器在补列后创建，不能提前写入 `schema.sql`。`backend/src/main/resources/schema.sql` 与 `docs/sql/schema.sql` 同步维护。
- 本地索引和本机资源仅保存在桌面端用户数据目录。云端资源可保存 http/https 链接或令牌、命令、文本等通用内容，敏感值默认遮盖；需求外部链接仍只接受标准 HTTPS URL，本地文件关联只保存不透明 UUID。
- 每个阶段核对源码、更新本文件及 README；按实际改动运行对应构建和针对性验证。

## V2 五入口与人工闭环

### 路由与信息架构

- `/` 今天（精简）：只保留日期标题、快速添加今天任务、今天要做的事和站内排查助手入口；快速添加默认创建无项目独立任务，支持勾选完成/撤销、编辑、改期、设为未安排和可选关联项目；逾期与今天合并展示，已完成默认收起，不堆放介绍、工具、知识库、统计或多组卡片。
- `/work` 工作：保留项目归档/新建/重命名/删除与项目表格、看板、日历视图，保留分组/排序/筛选/字段/密度配置；需求、问题、今日任务（含“未安排”筛选）与排查助手作为工作分区入口，分页 CRUD 与原有项目任务详情继续使用。
- `/knowledge` 知识库（精简）：只保留知识检索、浏览和打开笔记；移除管理资源、资源编辑与上传本地 Markdown 入口。旧 `/resources` 重定向到 `/knowledge?view=resources`，只读展示已有资源并可打开/复制，旧记录仍保留并参与搜索。
- `/learning` 学习：打开即可输入一句学习目标，AI 结合可选基础与每日分钟生成少量有顺序、含“做什么/如何验收”的步骤；支持预览修改、重新生成、确认后保存，进入后按真实完成情况显示当前一步、下一步和继续学习。旧任务关联进度仍保留，不依赖项目或预配置关联。
- `/toolbox` AI 工具箱：复用能力库、项目和既有资源做 Skill / MCP / 项目 / 评测四组只读摘要与跳转，不复制专业系统，不另造评测平台。
- 保留 `/today`、`/requirements/:taskId?`、`/issues`、`/issues/:id`、`/issues/:id/trace`、`/resources`、`/local-library`、`/search`、`/capabilities`、`/settings`、`/p/:projectId/v/:viewId` 及 AI MCP/CLI 契约；`/inbox` 保留兼容重定向到 `/today?filter=unscheduled`，`/api/inbox`、`inbox_task` 表及历史未安排记录不删除。

### 搜索与关联

- 顶栏全局搜索按钮及 `Cmd/Ctrl+K` 打开命令面板；输入“会员卡”等关键词可直达只读问题详情，按问题、需求、任务、项目、资源优先级列出，并支持键盘打开与 Esc 关闭。
- 问题只读详情包含下一步、根因与验证、影响范围、排查步骤、排查时间线、TraceBot 人工回填记录及相关需求/任务/笔记；相关记录双向跳转并保留返回来源，编辑仍显式进入原维护表单。
- V2 的最近访问本机存储键保留，但精简首页不再展示最近访问等聚合卡片；统一搜索仍按问题、需求、任务、项目、资源优先级列出结果。

### V2 后端契约

- `GET/PUT /api/tracebot/config`：读取/保存公开 HTTPS 入口；拒绝非 HTTPS、凭据和回环主机。本机回环入口由前端校验并仅存当前浏览器，不调用该配置接口。
- `GET /api/issues/{id}/tracebot-preview`：本地生成脱敏必要摘要，返回脱敏类别供人工复核。
- `POST /api/issues/{id}/tracebot/backfill`：人工确认结论、会话引用、目标状态、根因/下一步并追加时间线；同幂等键同内容返回 `duplicate=true`，同键异内容返回冲突。
- `GET /api/issues/{id}/tracebot/records`：读取人工回填历史。
- `GET/POST/PUT /api/learning-tracks`、`POST /api/learning-tracks/{id}/delete`：学习关联 CRUD，只保存任务 ID 与不透明笔记标识。
- 需求创建接受 `statusOptionId` 并写入项目状态字段；任务/需求关联使用可搜索选择器，不手填内部 ID。

## V3 本地反馈改造（已随 V5 发布）

### 今日独立任务、收件箱与原有计划

- 首页 `/` 与工作分区 `/today` 均提供首屏快速输入：输入标题提交即创建今天的无项目独立任务，默认不选项目；项目、分类收在“更多选项”中。支持跟进/测试/临时分类、勾选完成与撤销、编辑标题/改指定日期、改为明天、设为未安排以及可选关联已有项目。
- 独立任务复用既有 `inbox_task` 表，不创建虚拟项目；旧收件箱记录保持 `scheduled_date`、`completed_at` 为空，作为“未安排”记录保留。`/inbox` 独立菜单和首页按钮已移除，旧 `/inbox` 链接重定向到 `/today?filter=unscheduled`；任务列表可按需切换“未安排”筛选，把旧记录“安排今天”后只在一处显示。独立任务关联项目时创建真实项目任务并保留原日期，再将原独立记录标记为已处理。
- `/today` 下方仍读取并展示原有 `daily_plan` 今日计划（默认折叠）；该计划保持原规则，只挑项目任务，不混入无项目独立任务。
- `GET /api/today` 仍返回独立任务与项目任务分组（首页按精简布局合并展示），并区分来源；`completedProject` 只包含截止日期落在当前日窗口内且今天完成的项目任务，不把其他日期完成的学习子任务或普通任务误列进来。

### 工作分区持久导航

- `AppShell` 在工作区域内统一挂载 `WorkSubnav`，覆盖 `/work`、`/p/...`、`/requirements...`、`/issues...`、`/today`、`/assistant` 的列表、详情、搜索直达、刷新与浏览器返回；当前五项为项目、需求、问题、今日任务、排查助手。
- 分区导航位于页面布局层而非某个页面内，路由切换时不会消失；窄屏保留可横向滚动的同一导航，并继续保留底部五项主导航、原路由、原筛选与项目表格/看板/视图配置。

### 站内排查助手与入口修复

- 首页、工作页、问题列表/详情与工作分区导航都通过 SPA 路由进入 `/assistant`，不新开窗口；问题深链使用 `?issue=:id`，旧 `/issues/:id/trace` 兼容重定向。主导航与工作页普通入口使用 `/assistant`，不强绑当前问题。
- 客户端复用本机 TraceBot 有效配置、模型、会话列表/消息、SSE 发送和取消接口；问题上下文仅在 `?issue=:id` 时显示，脱敏摘要需人工确认后才填入可编辑输入框，不自动发送；用户主动发送并勾选人工确认后才通过幂等接口回填状态、根因/下一步与时间线。
- 入口配置将当前键 `workbench.assistant.localEntry.v1` 作为权威值：默认 8090 保存也写入当前键并清理旧 V3 键；旧 `.../tracebot/` 与曾污染的当前键只归一为回环 origin，任意子路径、公网地址和凭据不成为 API 根，手工提交子路径明确拒绝且不覆盖旧配置。本机回环页面开发与 18443 生产静态均经同源 `/__tracebot` 代理访问 127.0.0.1:8090；Caddy 模板仅对回环 18443 提供该前缀，公网云端不启用、不代理 Mac 本机。

### V3 接口与验证

- `GET /api/today` 在原有 `overdue`、`today` 之外返回 `standaloneOverdue`、`standaloneToday`、`standaloneUpcoming`、`standaloneCompleted`、`completedProject`；新增 `POST /api/today/standalone`、`PUT /api/today/standalone/{id}`、`POST /api/today/standalone/{id}/complete|reopen|convert`。`/api/inbox` 仅返回未安排且未完成的原捕获项。
- 后端新增 `StandaloneTaskServiceTest` 与 `LegacySchemaMigrationTest`，覆盖无项目任务生命周期、旧收件箱行兼容、安排/移出收件箱、转真实项目任务去重，以及仅今日截止的已完成项目任务过滤。

### 一句话学习计划接口与验证

- `GET /api/learning-plans`、`GET /api/learning-plans/status`、`GET /api/learning-plans/{id}`、`POST /api/learning-plans/generate`、`POST /api/learning-plans`、`POST /api/learning-plans/{id}/delete`、`POST /api/learning-plans/{planId}/steps/{stepId}/complete|reopen`。生成只返回预览、不写库；保存只写 `learning_plan` 与 `learning_plan_step`，不创建项目/任务，不写 `inbox_task` 或今日任务，旧 `learning_track` 进度只读保留。
- `LearningPlanServiceTest`、`LearningPlanAiGatewayTest` 与扩展后的 `LegacySchemaMigrationTest` 覆盖预览不落库、保存顺序/验收字段、完成/撤销、删除不触碰旧表、真实 HTTP 网关只发送用户输入、401 与不可解析响应错误映射、旧库升级保留旧学习进度并创建新表。

### 工作台管家（V6 起已发布云端，并保留本机 18443）

- 独立页 `/steward` 与全局右侧抽屉共享当前浏览器会话和范围草稿，保留原有 `/assistant` 排查页与首页结构。页面范围可自动识别当前项目、问题/需求所属项目，或显式切换整个工作台（含无项目任务）；存在未确认草稿时阻止切换，避免跨项目串话或草稿写错范围。`scopeKey/sessions/drafts/trackers/focus` 持久化在当前标签页 `sessionStorage`，刷新或落在 `/today`、`/knowledge` 等无关路由后回到 `/steward` 或打开抽屉可恢复范围、会话与关注记录；顶部轻量上下文条显示“正在关注 问题「…」”并支持一键清除关注。刷新时未完成请求与确认分别转为可重试失败态，不静默丢失或重写。
- 本地确定性指代（`scripts/local/steward-reference.mjs`）：按轮次记录最近实体与按类型区分的最近列表（问题/需求/待办/项目互不串用），本地解析“刚才第二个 / 排第二的那个 / 第3个 / 上一个 / 它 / 这个项目”等；多候选时列候选澄清而不是猜测。解析结果与 tracker 摘要显式注入模型 prompt，模型引用 ID 必须来自真实查询或本地解析结果；草稿关联目标同样走本地解析并在卡片上显示关联问题与所属项目。
- 网关（`scripts/local/steward-gateway.mjs`）在本机 18443 固定调用本机真实 Magpie `POST http://127.0.0.1:3425/v1/chat/completions` 与模型 `opendesign/deepseek-v4.1-flash-1214`；云端 V6 通过 0600 私有配置指向经云端实测可达的 OpenAI 兼容上游与模型 `deepseek-v4.1-flash-1214`，鉴权、白名单、草稿确认与幂等逻辑一致。仅提供 `/api/steward/health|chat|confirm`，模型只返回受限 JSON 规划，不执行 SQL、不访问任意 URL、不提供统计或成功率；服务端按固定白名单接口读取项目、需求、问题与时间线、项目任务、今日独立任务与收件箱，并由真实结果生成统计、来源与可点击原记录。送模内容只含当前范围、用户输入、截断最近历史、上一轮结果引用/标题状态、当前草稿、可见活跃项目序号/名称与当前打开记录的 `{kind,id}` 焦点，不含 JWT、Cookie、完整列表或本地数据；项目序号/项目名混合查询按该范围读取，越权跨项目请求被拒绝并提示切换范围。
- 新增问题/待办先生成可编辑草稿（独立、关联项目/需求/任务/问题，相对日期、未安排、分类），模型无权确认。只有用户显式点击“确认”或在待确认草稿存在时输入明确确认词（“确认/就这样”等）才经白名单业务 API 写入，带修改、条件或否定的句子不直接写入；私有账本与服务端幂等键防重，同草稿重复确认返回重复标记、同标识改内容返回 409，部分失败重试复用已创建记录；成功后派发 `workbench:steward-changed` 刷新相关页面。对话/确认错误只在页内或草稿卡片展示，不叠加全局 Toast 遮挡输入框。问题卡片“交给排查”只站内跳到 `/assistant?issue=:id`，仍保留脱敏摘要确认、用户主动发送和人工确认回填，不自动发消息或写排查结果。
- 安全边界：本机网关仅绑定 `127.0.0.1:19444`，只接受经 18443 Caddy 转发的同源 HTTPS 请求，校验 `Origin`/`Referer`、`X-Forwarded-*`、`Sec-Fetch-Site` 与工作台 Bearer JWT（转至既有 `19080/api/auth/me` 校验），不向 Magpie 转发 Cookie 或登录令牌，不开放通用代理/CORS/公网端口。云端 V6 网关由 systemd `personal-workbench-steward` 以 `workbench` 用户仅监听 `127.0.0.1:19444`，Caddy 仅新增精确 `/api/steward/*` 反代，模型凭据只存云端 0600 `model-config.json`，不进入 Git、前端或日志；未配置时返回明确中文提示并保留手动能力。云服务器不访问 Mac 本机 3425/8090，未开放 frp 或公网端口。
- 验证：前端 `npm test`（V6 发布前 21 项）、本机学习/管家网关脚本 39 项（学习 11、管家 20、本地指代追踪 8）、隔离真实 Magpie 浏览器回归与确定性指代/刷新恢复回归通过；正式 18443 只读浏览器验收 22 项复验通过；V6 前本机验收未向真实业务记录发送模型、未发排查消息。V6 云端发布后，公网真实只读查询、未配置降级与 390px 双主题回归 38 项通过，18443 本机入口只读回归 22 项通过；运行与回滚见 [`docs/local-steward.md`](docs/local-steward.md) 与 [`docs/releases/2026-12-31-v6-cloud-steward.md`](docs/releases/2026-12-31-v6-cloud-steward.md)。

## 文档索引

- [现有设计文档](docs/01-设计文档.md)：原始产品与技术设计，部分规划待随增量实施修订。
- [扩展开发文档](docs/02-工作台能力扩展方案.md)：本次新增目标、数据边界、阶段与验收标准。
- [本机 Magpie 学习网关与助手自动恢复](docs/local-learning-gateway.md)：18443 受信入口的本机路由、私有配置、安全边界、验证与回滚。
- [工作台管家与本机受限 Magpie 网关](docs/local-steward.md)：`/steward`、全局抽屉、范围隔离、草稿确认、白名单 API、安全边界、验证与回滚。
- [V6 工作台管家腾讯云发布记录](docs/releases/2026-12-31-v6-cloud-steward.md)：云端管家网关、模型配置边界、备份、只读验收与回滚。
- [V7 排查助手同源代理修复与发布记录](docs/releases/2026-12-31-v7-assistant-proxy.md)：18443 同源代理、模板根治、公网静态更新、验收与回滚。

## 前端设计（UI 重做）

### 诊断与取舍

旧版导航和内容明度相近，首页摘要字号偏小，项目切换与筛选挤在同一行。长标题会挤压列宽，窄屏难找主操作。表单依赖占位文字，空白区也难以区分加载、请求失败和确实没有记录。

新版把今日行动放在首屏，项目保留高密度操作。山景插画只用于登录、总览和 404。业务页面靠排版、留白和分隔线组织信息。沿用 Vue 3、TypeScript、Pinia、Tailwind 4、Lucide 和本地字体，无新增依赖。页面通过现有 store 与 API 取数，桌面文件能力仍由授权桥接提供。

### 样式与交互规范

- `styles/tokens.css` 管理双主题和六种强调色，默认松绿（pine）。浅色画布 `#eeece6`、表面 `#fbfaf6`、侧栏 `#e7e5dd`、墨色文字 `#202722`、松绿主色 `#1f6654`；深色画布 `#101614`、表面 `#17211e`、主色 `#8fd5bb`。完成、排查、待跟进、错误分别用绿、橙、蓝、红，并配文字，不依赖颜色单独传达状态。
- Manrope 与思源黑体系列搭配。页标题 22–26px、区块标题 16px、正文 13–14px、辅助信息 12px，行高 1.35 / 1.5 / 1.7。间距以 4px 为基准，常用 8 / 12 / 16 / 20 / 24px。控件圆角 8px，卡片 12–14px，弹窗 16px，浅阴影用于内容，浮层使用更强阴影。
- `styles/workspace.css` 统一页头、操作区、筛选和双列表单。主操作实色，次操作描边或文字，危险操作需确认。沿用 `shared/ui` 下的 Button、Tag、Skeleton、EmptyState、Toaster、Dialog。加载用骨架，无数据提供入口，错误就近提示，操作结果用 Toast。
- V2 导航文字保留 12px 间距、不截断；精简首页在窄屏与双主题下保持合适留白、字号和点击热区，移动端底栏可用；桌面/平板/390px 窄屏无整页横向溢出。

### 页面清单

| 页面 | 数据和操作 |
| --- | --- |
| 登录、404、全局导航 | 登录校验、返回工作台、面包屑、搜索、可折叠侧栏与手机底栏 |
| 首页、今日、未安排 | 快速添加默认无项目、今日与逾期合并任务、完成/撤销/改期、未安排筛选与旧收件箱兼容、原有今日计划折叠 |
| 项目、表格 | 视图与操作分行，虚拟表格对齐表头和行宽，支持分组、排序、筛选、列配置、行内编辑 |
| 看板、日历、任务详情 | 分列拖动反馈、月份切换、任务抽屉、子任务、Markdown 与沉浸编辑 |
| 问题、需求 | 分页筛选、状态标签、录入与编辑、时间线、需求详情和项目任务互跳，保留 AI 录入数据展示 |
| 知识库、本地笔记、搜索 | 知识检索、浏览和打开笔记；旧资源只读兼容（不含管理/编辑入口）；目录授权、分来源结果，浏览器显示桌面能力边界 |
| 能力库、设置 | 按类型和状态检索、导入与批量操作，主题预览和侧栏偏好分组 |
| 今天、工作、知识库、学习、AI 工具箱（精简版） | 快速添加与今日任务、无项目独立任务与未安排筛选、持久工作分区导航、项目表格/看板与需求问题 CRUD、知识检索与笔记边界、一句话 AI 学习计划与旧进度兼容、能力摘要复用、`/assistant` 内嵌排查助手与人工确认回填、只读问题详情 |
| 工作台助手（V6 已发布云端，并保留本机 18443） | `/steward` 独立页与顶栏全局抽屉、自动/显式项目范围、本地确定性实体/列表追踪与显式 prompt 注入、刷新/跨路由恢复范围与关注上下文条、自然语言查询与多轮指代、可编辑草稿与人工确认写入、防重与重试、记录互链、站内交接 `/assistant` |

运行与代理见 [README](README.md)。验收覆盖 1440、1280、1024 和 390px，截图使用本机副本，留在 Git 忽略目录。

## 验证基线

- 前端：`cd frontend && npm run build`、`npm test`（23 项通过：资源通用值/敏感遮盖、TraceBot 入口迁移/同源默认/旧地址清理与非 JSON 判错、学习计划当前/下一步进度、管家明确确认词判定、管家范围/关注/tracker 跨路由恢复）。
- 本机受限网关：`node --test scripts/local/learning-gateway.test.mjs scripts/local/steward-gateway.test.mjs scripts/local/steward-reference.test.mjs`（35 项通过：学习 11、工作台管家 16、本地指代追踪 8，含来源/鉴权、白名单、防重、部分失败重试、范围隔离、项目索引/混合统计、`focusRecord` 校验、按类型序号指代、隔 5 轮以上列表记忆、歧义候选、草稿关联目标、伪造引用 ID 拒绝、交接不自动发送等）。
- 后端：`cd backend && mvn -s maven-settings.xml -Dtest=LearningPlanServiceTest,LearningPlanAiGatewayTest,LegacySchemaMigrationTest,StandaloneTaskServiceTest,V2ServiceTest,WorkbenchExtensionServiceTest,IssueAiServiceTest,RequirementAiServiceTest,ApiTokenScopeIntegrationTest test`（28 项通过）；`mvn -s maven-settings.xml -DskipTests package`。
- 桌面壳：`cd desktop && node --test connection.test.js local-index.test.js security.test.js`。
- 2026-12-30 精简版隔离验收（临时 SQLite、端口 `19573/19582`、合成数据）：首页聚焦且无收件箱/工具/知识/统计卡片；快速添加默认无项目、完成/撤销/改期；旧无日期记录在“未安排”找回并安排今天、`/inbox` 兼容重定向；知识库默认无资源管理入口、`/resources` 只读兼容已有记录；学习页在零项目零任务下用真实本机模型（`opendesign/deepseek-v4.1-flash-1214`）生成、重新生成、编辑、保存、刷新继续、完成/撤销，预览不落库且不创建项目/任务；旧 `learning_track` 显示 1/2 派生进度；生成失败与无模型配置均保留输入并可手动建计划；`/assistant` 内嵌加载、无弹窗、无强制问题关联，旧 19390 入口迁移与默认 8090 覆盖后经 Vite `/__tracebot` 同源代理连接真实 8090（只读，未发送消息）；1440/390 浅/深色无横向溢出，页面无应用控制台错误。真实 Electron 桌面桥接、云端发布与公司系统/生产数据未在本轮操作。
- 2026-12-31 腾讯云正式环境只读验收：主服务与 sidecar JAR/静态入口哈希一致；正式库 `integrity_check=ok`、旧表计数与发布前一致，`inbox_task` 幂等补三列，新增 `learning_plan/learning_plan_step` 均为空；未授权接口 401；在既有受信入口 `https://127.0.0.1:18443/` 用真实浏览器完成 47 项只读回归（1440/1024/390、双主题、五入口与工作分区、真实数据、旧路线兼容、旧 TraceBot 配置迁移与 8090 恢复、历史会话只读、无业务写请求/控制台错误/横向溢出）；公网 HTTP 可查看真实数据但助手因浏览器安全上下文限制显示离线，不开放代理或放宽限制；TraceBot 会话数保持 20，未发送真实消息或调用模型。详见发布记录。
- 2026-12-31 工作台管家验收（未发布云端）：隔离库 + 真实本机 Magpie 的浏览器回归 64 项通过（自然语言查询/多轮指代、草稿编辑取消、显式确认、跨项目隔离、防重/冲突/部分失败重试、未安排收件箱、站内交接、断连重试、双主题、1024/390）；正式 18443 仅做 27 项只读验收，确认管家在线、独立页与抽屉打开、学习/排查助手/五入口正常、无新增首页卡片、无横向溢出与控制台错误，真实 8090 会话数不变且未调用真实业务数据。云端 21 张表只读前后计数与最新时间一致，公网静态/JAR 未变。
- 2026-12-31 工作台管家首次试用优化（未发布云端）：以首次使用者视角真实试用后修复项目序号/项目名丢上下文、口述“确认”不执行现有草稿、点开原记录后追问“它”失去焦点、失败 Toast 遮挡输入框与 390px 新回复滚出视口；修复后隔离库 + 真实 Magpie 主流程 15 项、真实空查询、双主题 1440/1024/390 与抽屉/移动端流程全部通过；正式 18443 只读复验 27 项通过，未向真实数据送模、未写正式库、真实 8090 会话数不变。
- 2026-12-31 管家确定性指代与上下文恢复（未发布云端）：本地 tracker 记录最近实体与按类型区分的列表，显式注入 prompt 并校验模型引用 ID；新增“正在关注”上下文条与“清除关注”，`sessionStorage` 持久化范围/会话/关注/tracker。隔离库（`19873/19882/19893`）+ 真实 Magpie + 真实浏览器 32 项通过：隔 5 轮以上交叉问需求/待办/不同项目后“刚才第二个问题”命中正确问题，“它现在什么状态”准确，草稿显示并只写入被指代问题（同名跨项目问题时间线不变），`/today`、`/knowledge` 刷新后打开抽屉与回到 `/steward` 保持范围/关注/消息并可直接按序号指代，1440/390 双主题无溢出、控制台零错误；正式 18443 只读复验 22 项通过，正式云端 21 张表计数与最新时间一致，真实 8090 会话数保持 20。
- 2026-12-31 V6 腾讯云发布验收：前后端制品哈希 `6c50f6e8...`、前端入口 `3f566810...` 与云端主服务、sidecar、公网静态一致；正式库 `integrity_check=ok`、21 张表计数与 20 个带时间列的最新时间均与发布前基线一致，未写业务测试数据。云端管家 `configured=true`、`model=deepseek-v4.1-flash-1214`，真实模型只读查询约 `1.4–4.8s` 返回真实云端记录；公网真实浏览器 38 项通过（抽屉、独立页、混合问法、空结果、来源与原记录跳转、切范围会话保留、深色/390px、`/assistant` 友好引导、未配置横幅降级、零控制台/HTTP 错误）；本机 18443 只读回归 22 项通过，真实 8090 会话数 20 不变、学习与管家本机模型均在线。详见发布记录。
- 2026-12-31 V7 排查助手同源代理验收：前端 23 项单测、生产构建、Caddy 配置校验与 `git diff --check` 通过。真实浏览器在 18443 拦截并 abort 浏览器对 `http://127.0.0.1:8090/**` 的全部请求后仍显示“本机已连接”、Skill 2、MCP 2 并可只读加载历史会话；注入旧 19390 或失效 19399 配置后自动清理并回退同源通道；独立临时 Caddy + mock 流验证 SSE 分块约 13/358/722 ms 到达；公网 `/assistant` 显示友好本机入口引导与主按钮，不请求 8090。18443 首页、`/steward`、`/learning` 与 `/assistant` 回归通过，云端公网静态与 18443 入口哈希一致；云端 21 张表计数/最新时间未变，真实 8090 本轮只读前后均 21 条、未发送消息。
