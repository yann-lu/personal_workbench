#!/usr/bin/env node
import { Command } from 'commander'
import { WorkbenchClient } from '@personalworkbench/client'
import { activeToken, configPath, loadConfig, saveConfig } from './config.js'
import { printIssue, printJson } from './format.js'

const program = new Command()
program.name('workbench-cli').description('Personal Workbench AI 问题写入 CLI')

program
  .command('login')
  .description('使用用户名密码登录并保存会话 JWT（仅本机配置文件）')
  .requiredOption('-u, --username <name>', '用户名')
  .requiredOption('-p, --password <secret>', '密码')
  .option('--base-url <url>', '工作台地址', loadConfig().baseUrl)
  .action(async (opts) => {
    const login = await WorkbenchClient.login(opts.baseUrl, opts.username, opts.password)
    const config = loadConfig()
    config.baseUrl = opts.baseUrl
    config.sessionToken = login.token
    saveConfig(config)
    console.log(`已登录 ${login.user.username}，会话已写入 ${configPath()}`)
  })

const tokenCmd = program.command('token').description('管理 AI 专用 API 令牌（需先 login）')
tokenCmd
  .command('create')
  .description('创建 API 令牌（明文仅显示一次）')
  .requiredOption('-n, --name <name>', '令牌名称')
  .option('--json', 'JSON 输出')
  .option('--scopes <scopes>', 'issues,requirements 逗号分隔；留空=全部')
  .action(async (opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: config.sessionToken! })
    const created = await client.createAiToken(opts.name, opts.scopes)
    config.apiToken = created.token
    saveConfig(config)
    if (opts.json) {
      printJson(created)
    } else {
      console.log(`API 令牌（仅显示一次，请保存到 MCP 环境变量 WORKBENCH_API_TOKEN）：\n${created.token}`)
      console.log(`已写入 ${configPath()} 的 apiToken 字段`)
    }
  })

const issues = program.command('issues').description('问题记录')

issues
  .command('record')
  .description('幂等记录问题')
  .requiredOption('-k, --idempotency-key <key>', '幂等键')
  .requiredOption('-t, --title <title>', '标题')
  .option('--system <name>', '系统')
  .option('--note <text>', '时间线备注')
  .option('--json', 'JSON 输出')
  .action(async (opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const result = await client.recordIssue({
      idempotencyKey: opts.idempotencyKey,
      title: opts.title,
      systemName: opts.system,
      timelineNote: opts.note,
    })
    opts.json ? printJson(result) : printIssue(result.issue, result.created)
  })

issues
  .command('get')
  .argument('<id>', '问题 ID', (v) => Number(v))
  .option('--json', 'JSON 输出')
  .action(async (id, opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const detail = await client.getIssue(id)
    opts.json ? printJson(detail) : printIssue(detail)
  })

issues
  .command('search')
  .option('-q, --query <text>', '关键词')
  .option('--json', 'JSON 输出')
  .action(async (opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const rows = await client.searchIssues({ q: opts.query })
    opts.json ? printJson(rows) : rows.forEach((row) => printIssue(row))
  })

const requirements = program.command('requirements').description('需求任务（复用现有 project/task）')

requirements
  .command('record')
  .description('幂等记录需求；需提供 --idempotency-key 或 --url')
  .option('-k, --idempotency-key <key>', '幂等键')
  .option('-t, --title <title>', '标题')
  .option('--url <url>', '公司需求链接（仅存链接，不抓取）')
  .option('--project-id <id>', '所属项目 ID', (v) => Number(v))
  .option('--project-name <name>', '所属项目名称')
  .option('--note <text>', '写入下一步（简写）')
  .option('--json', 'JSON 输出')
  .action(async (opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const result = await client.recordRequirement({
      idempotencyKey: opts.idempotencyKey,
      title: opts.title,
      requirementUrl: opts.url,
      nextStep: opts.note,
      projectId: opts.projectId,
      projectName: opts.projectName,
    })
    opts.json ? printJson(result) : console.log(`需求 taskId=${result.requirement.taskId} created=${result.created}`)
  })

requirements
  .command('get')
  .argument('<taskId>', '需求任务 ID', (v) => Number(v))
  .option('--json', 'JSON 输出')
  .action(async (taskId, opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const detail = await client.getRequirement(taskId)
    opts.json ? printJson(detail) : printJson(detail)
  })

requirements
  .command('search')
  .option('-q, --query <text>', '关键词')
  .option('--project-id <id>', '项目 ID', (v) => Number(v))
  .option('--json', 'JSON 输出')
  .action(async (opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const rows = await client.searchRequirements({ q: opts.query, projectId: opts.projectId })
    opts.json ? printJson(rows) : rows.forEach((r) => console.log(`${r.taskId}\t${r.title}\t${r.statusName ?? ''}`))
  })

requirements
  .command('update')
  .argument('<taskId>', '需求任务 ID', (v) => Number(v))
  .option('-t, --title <title>', '标题')
  .option('--url <url>', '需求链接')
  .option('--note <text>', '下一步')
  .option('--status <optionId>', '状态选项 id')
  .option('--json', 'JSON 输出')
  .action(async (taskId, opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const detail = await client.updateRequirement(taskId, {
      title: opts.title,
      requirementUrl: opts.url,
      nextStep: opts.note,
      statusOptionId: opts.status,
    })
    opts.json ? printJson(detail) : printJson(detail)
  })

program.command('projects').description('列出项目（AI 解析归属）').option('--json', 'JSON 输出').action(async (opts) => {
  const config = loadConfig()
  const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
  const rows = await client.listProjects()
  opts.json ? printJson(rows) : rows.forEach((p) => console.log(`${p.id}\t${p.name}`))
})

issues
  .command('update')
  .argument('<id>', '问题 ID', (v) => Number(v))
  .option('--note <text>', '追加时间线')
  .option('--occurrence', '标记再次发生')
  .option('--json', 'JSON 输出')
  .action(async (id, opts) => {
    const config = loadConfig()
    const client = new WorkbenchClient({ baseUrl: config.baseUrl, token: activeToken(config) })
    const detail = await client.updateIssue(id, {
      timelineNote: opts.note,
      recordOccurrence: opts.occurrence || undefined,
    })
    opts.json ? printJson(detail) : printIssue(detail)
  })

program.parseAsync(process.argv)