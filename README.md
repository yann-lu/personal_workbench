# 个人工作台（Personal Workbench）

本地部署的个人工作台，用「多维表格」管理项目任务，并为每个任务提供可写 Markdown、可贴图片的独立详情页。对标飞书多维表格 / Airtable 的核心体验，只服务单人。

详细设计见 [`docs/01-设计文档.md`](docs/01-设计文档.md)。

## 功能

- 项目管理：新建 / 重命名 / 归档 / 删除，侧栏切换
- 任务字段：7 个内置字段（任务名、状态、优先级、负责人、开始/截止时间、备注）+ 自定义字段（文本、数字、单选、多选、日期、成员）
- 表格视图：自研虚拟滚动、行内编辑自动保存、分组（可折叠）、多条件排序/筛选、字段显隐、列宽拖拽、行拖拽排序、TSV 复制
- 看板视图：按单选字段分列，卡片拖拽改状态
- 多视图：每视图独立保存分组/筛选/排序/字段配置
- 任务详情：独立 URL，Markdown 编辑器（斜杠菜单、源码/预览切换、图片粘贴/拖拽上传、代码高亮），800ms 防抖自动保存，沉浸写作模式
- 任务转盘：可保存多组参与任务（复用/改名/删除），一键随机抽取并自动留痕（结果 + 参与快照），转盘动画指向抽中的任务
- 番茄钟：服务端计时口径的正/倒计时与暂停，支持手动补录历史专注（同口径进统计与任务明细）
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

访问 http://localhost:5173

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
