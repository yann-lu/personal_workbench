# 个人工作台（Personal Workbench）

单人使用的个人工作台，用「多维表格」管理项目任务，并为每个任务提供可写 Markdown、可贴图片的独立详情页。服务可部署在本机或云端，Mac 授权目录的资料只保存在本机。

现有设计见 [`docs/01-设计文档.md`](docs/01-设计文档.md)；项目现状、约定与新版 UI 规范见 [`PROJECT.md`](PROJECT.md)。
需求、排障、本地 Markdown 索引与云端/本地数据边界见 [`docs/02-工作台能力扩展方案.md`](docs/02-工作台能力扩展方案.md)（一期阶段 0–4 已增量实现；验收状态见文档）。

## 功能

- 项目管理：新建 / 重命名 / 归档 / 删除，侧栏切换
- 任务字段：7 个内置字段（任务名、状态、优先级、负责人、开始/截止时间、备注）+ 自定义字段（文本、数字、单选、多选、日期、成员）
- 表格视图：自研虚拟滚动、行内编辑自动保存、分组（可折叠）、多条件排序/筛选、字段显隐、列宽拖拽、行拖拽排序、TSV 复制
- 看板视图：按单选字段分列，卡片拖拽改状态
- 多视图：每视图独立保存分组/筛选/排序/字段配置
- 任务详情：独立 URL，Markdown 编辑器（斜杠菜单、源码/预览切换、图片粘贴/拖拽上传、代码高亮），800ms 防抖自动保存，沉浸写作模式
- 今日、收件箱与工作台总览，集中处理到期任务、速记和跟进事项
- 能力库：统一记录 MCP / Skill / Function Calling，支持类型/标签/状态/收藏、批量删除、Markdown 笔记、本地目录导入与配置复制；Mac 桌面版可扫描本地目录、从 Magpie 同步并一键安装
- 需求与问题：需求复用现有 `task` 与项目状态；`/requirements` 默认服务端分页列表（`GET /api/requirements?page=&size=`，每页 20），点击进详情，「新增需求」/详情「编辑」显式进入表单；`/issues` 同款分页交互；`?new=1` 深链可直达新增；不带分页参数时接口仍返回数组（首页兼容）
- AI 写入：MCP/CLI + `packages/workbench-client` 调用 `/api/ai/issues` 与 `/api/ai/requirements`（`record_*` 幂等键或规范化需求链接）；`wb_` 令牌可选 `scopes`（`issues`/`requirements`，省略=全量）；见 [`docs/03-ai-assistant-mcp-cli.md`](docs/03-ai-assistant-mcp-cli.md)
- 资源与搜索：管理云端 HTTPS 资源和 Mac 本机文件/目录入口；统一搜索分源显示项目、任务、问题、资源与授权 Markdown
- 本地资料：Mac 桌面端授权工作/学习目录，目录树浏览与授权目录内编辑/新建 `.md`（保存写回原文件），增量索引与排除规则；普通浏览器显示本地不可用状态
- 深色/浅色主题、侧栏菜单自定义（排序/隐藏，仅本设备）、⌘K 命令面板、快捷键、骨架屏、空状态、404、响应式

## 环境要求

- JDK 17
- Maven 3.8+
- Node.js 18+（推荐 22）与 npm

## 1. 数据库

使用 SQLite，无需安装和初始化数据库：应用首次启动时会自动创建 `backend/data/workbench.db` 并建表（建表脚本为 `backend/src/main/resources/schema.sql`，幂等）。默认账号 `admin/admin123` 由应用启动时自动创建。

数据库文件路径可在 `backend/src/main/resources/application.yml` 中修改（`spring.datasource.url`）。

## 2. 启动

### 方式一：前后端分离开发（推荐开发时使用）

```bash
# 终端 1：后端（:8080）
cd backend
export JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home
mvn -s maven-settings.xml spring-boot:run

# 终端 2：前端（:5173，自动代理 /api 与 /uploads 到 8080）
cd frontend
npm install
npm run dev
```

访问 http://localhost:5173 或 http://127.0.0.1:5173（开发服务请用 `--host 127.0.0.1` 时后端须放行 `127.0.0.1` 来源，默认 CORS 模式已含 `http://127.0.0.1:*`）

使用独立端口联调时，在 frontend 目录运行以下命令。后端需包含需求、问题、资源、搜索和能力库接口。仅检出前端快照并配合旧后端会出现 404。代理同时覆盖 /api 和 /uploads。

```bash
WORKBENCH_DEV_API_TARGET=http://127.0.0.1:18683 npm run dev -- --host 127.0.0.1 --port 15374 --strictPort
npm run build  # 在另一终端执行类型检查和生产构建
```

> 说明：本机全局 Maven 配置中的镜像已失效，仓库内置 `backend/maven-settings.xml`（阿里云镜像），执行 mvn 时需加 `-s maven-settings.xml`。

### 方式二：一体化部署（Spring Boot 托管前端产物）

```bash
bash scripts/build-frontend.sh          # 前端构建并复制到后端 static
cd backend
export JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home
mvn -s maven-settings.xml -DskipTests package
java -jar target/personal-workbench-backend-1.0.0.jar
```

访问 http://localhost:8080 ，刷新任意前端路由不会 404。

### 方式三：Mac 桌面版（可选）

```bash
cd desktop
npm install
npm start        # 直接运行
npm run dist     # 生成 .dmg
```

桌面版仅在本机配置固定的 HTTPS 来源后加载云端工作台。Markdown 目录默认零授权；能力库旧扫描和安装也需单独显式启用。配置与安全边界见 [`desktop/README.md`](desktop/README.md)。

## 一期数据边界与验证

- 工作/学习 Markdown 正文、绝对路径、索引和本地资源路径只保存在 Mac 桌面端；云端关联仅使用不透明 UUID。桌面统一搜索默认仅查本机，勾选“搜索云端”才发送关键词。
- 问题记录和任务详情属于云端结构化数据。填写时勿放入令牌、客户资料、完整日志或本地路径。
- 前端类型检查与构建：`cd frontend && npm run build`。后端编译及测试：`cd backend && JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home mvn -s maven-settings.xml -DskipTests compile`，`mvn -s maven-settings.xml -Dtest=WorkbenchExtensionServiceTest,IssueAiServiceTest test`。AI 包：`packages/workbench-{client,mcp,cli}` 内 `npm install && npm run build`。桌面本地索引样本测试：`cd desktop && node --test local-index.test.js`；打包：`npm run pack`。

## 3. 登录

默认账号：`admin` / `admin123`（首次启动若用户不存在会自动创建）。

## 4. 备份

```bash
bash scripts/backup.sh
```

生成 `backup/yyyyMMdd/workbench-yyyyMMdd.db`（SQLite 数据库文件副本）与 `uploads-yyyyMMdd.tar.gz`。可用环境变量 `DB_FILE` 覆盖数据库文件路径。

## 常用快捷键

- `⌘K` / `Ctrl+K`：命令面板（跳转项目/任务、快捷动作）
- `Enter`（选中单行时）：编辑任务名
- `C`（表格未选中时）：新建任务
- `⌘E`（任务详情）：聚焦标题；`⌘S`：立即保存
- `Esc`：关闭弹层 / 退出沉浸模式

## 目录结构

```
docs/sql/          建库与演示数据脚本
backend/           Spring Boot 3（controller/service/mapper/entity/dto/config/common）
frontend/src/
  app/             入口、路由
  styles/          design tokens 与全局样式
  entities/        project / task / field / view（types、api、store）
  features/        table-view、board-view、view-toolbar、task-editor、command、shell
  shared/          ui 基础组件、lib（http、虚拟滚动、查询、日期等）
scripts/           前端构建、后端启动、备份脚本
uploads/           本地图片附件（运行时生成，按 yyyy/MM 分目录）
```
