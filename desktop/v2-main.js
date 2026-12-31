const { app, BrowserWindow, dialog, ipcMain, net, shell } = require('electron')
const crypto = require('node:crypto')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { createLocalIndex } = require('./local-index')
const { trustedOrigin, isTrustedIpc, isAllowedExternalUrl } = require('./security')
const { createLocalUiServer } = require('./v2-local-server')

const HOME = os.homedir()
const CONFIG_FILE = path.join(HOME, '.workbench-v2-desktop.json')
const LOCAL_UI_PORT = 19443
const EXISTING_FORMAL_ORIGIN = 'https://127.0.0.1:18443/'

app.setName('Personal Workbench V2')
app.setPath('userData', path.join(HOME, 'Library/Application Support/Personal Workbench V2'))

const DEFAULTS = {
  cloudUrl: EXISTING_FORMAL_ORIGIN,
  trustedOrigin: EXISTING_FORMAL_ORIGIN,
  capabilityAccessEnabled: false,
  window: { width: 1440, height: 900 },
  allowedRoots: [],
  targets: {},
  scanDirs: [],
  magpie: {
    library: '',
    hub: '',
  },
}

function loadConfig() {
  let user = {}
  try {
    user = JSON.parse(fs.readFileSync(CONFIG_FILE, 'utf8'))
  } catch {
    // 首次运行没有配置文件，使用默认值并落盘，方便用户修改路径
    user = {}
  }
  const config = {
    ...DEFAULTS,
    ...user,
    window: { ...DEFAULTS.window, ...(user.window || {}) },
    targets: { ...DEFAULTS.targets, ...(user.targets || {}) },
    allowedRoots: Array.isArray(user.allowedRoots) ? user.allowedRoots : [],
    scanDirs: user.scanDirs || DEFAULTS.scanDirs,
    magpie: { ...DEFAULTS.magpie, ...(user.magpie || {}) },
  }
  try {
    if (!fs.existsSync(CONFIG_FILE)) {
      fs.writeFileSync(CONFIG_FILE, `${JSON.stringify(config, null, 2)}\n`, 'utf8')
    }
  } catch (error) {
    console.warn('写入桌面配置失败：', error.message)
  }
  return config
}

const config = loadConfig()

function expandPath(value) {
  if (value === '~') return HOME
  if (value.startsWith('~/')) return path.join(HOME, value.slice(2))
  return value
}

function isUnder(root, target) {
  const relative = path.relative(path.resolve(expandPath(root)), path.resolve(expandPath(target)))
  return relative === '' || (!relative.startsWith('..') && !path.isAbsolute(relative))
}

function isAllowedPath(target) {
  return config.capabilityAccessEnabled === true
    && config.allowedRoots.some((root) => isUnder(root, target))
}

function assertAllowedPath(target) {
  if (!isAllowedPath(target)) {
    throw new Error(`路径不在允许范围内：${target}`)
  }
}

function slugify(name) {
  return (
    String(name)
      .trim()
      .replace(/[\\/:*?"<>|]+/g, '-')
      .replace(/\s+/g, '-')
      .replace(/^-+|-+$/g, '') || 'capability'
  )
}

function timestamp() {
  const now = new Date()
  const pad = (value) => String(value).padStart(2, '0')
  return `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
}

/* ---------- 扫描本地 ---------- */

const MAX_DEPTH = 5
const MAX_FILES = 500
const MAX_FILE_SIZE = 512 * 1024

async function scanAll() {
  if (!config.capabilityAccessEnabled) return []
  const out = []
  const visited = new Set()
  for (const dir of config.scanDirs) {
    await walk(expandPath(dir), 0, out, visited)
  }
  const seen = new Set()
  return out.filter((item) => {
    const key = `${item.type}|${item.name}|${item.sourcePath}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

async function walk(dir, depth, out, visited) {
  if (depth > MAX_DEPTH || out.length >= MAX_FILES) return
  let real
  try {
    real = await fs.promises.realpath(dir)
  } catch {
    return
  }
  // 同一真实目录只扫一次，避免 symlink 成环或重复
  if (visited.has(real)) return
  visited.add(real)

  let entries
  try {
    entries = await fs.promises.readdir(dir, { withFileTypes: true })
  } catch {
    return
  }
  for (const entry of entries) {
    if (out.length >= MAX_FILES) return
    if (entry.name === 'node_modules' || entry.name === '.git') continue
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      // 跳过 .git / .backup-* 等隐藏目录，避免把历史备份也扫进来
      if (entry.name.startsWith('.')) continue
      await walk(full, depth + 1, out, visited)
    } else if (entry.isSymbolicLink()) {
      // Magpie 的技能目录大多是 symlink，需要跟随；stat 会解引用
      let stat
      try {
        stat = await fs.promises.stat(full)
      } catch {
        continue
      }
      if (stat.isDirectory()) {
        if (entry.name.startsWith('.')) continue
        await walk(full, depth + 1, out, visited)
      } else if (stat.isFile()) {
        await inspectFile(full, out)
      }
    } else if (entry.isFile()) {
      await inspectFile(full, out)
    }
  }
}

async function inspectFile(file, out) {
  let realFile = file
  try {
    realFile = await fs.promises.realpath(file)
  } catch {
    // 保留原路径
  }
  const lower = path.basename(file).toLowerCase()
  try {
    const stat = await fs.promises.stat(file)
    if (stat.size > MAX_FILE_SIZE) return
    if (lower === 'skill.md') {
      const text = await fs.promises.readFile(realFile, 'utf8')
      out.push(parseSkill(text, realFile))
      return
    }
    if (lower.endsWith('.json')) {
      const text = await fs.promises.readFile(realFile, 'utf8')
      out.push(...parseJsonFile(text, realFile))
    }
  } catch {
    // 单个文件读取失败不影响整体扫描
  }
}

function parseSkill(text, file) {
  let name = ''
  let summary = ''
  let body = text
  const frontmatter = text.match(/^---\r?\n([\s\S]*?)\r?\n---\r?\n?/)
  if (frontmatter) {
    body = text.slice(frontmatter[0].length)
    for (const line of frontmatter[1].split(/\r?\n/)) {
      const match = line.match(/^([A-Za-z0-9_-]+):\s*(.*)$/)
      if (!match) continue
      const key = match[1].toLowerCase()
      const value = match[2].trim().replace(/^["']|["']$/g, '')
      if (key === 'name') name = value
      else if (key === 'description') summary = value
    }
  }
  if (!name) {
    name = path.basename(path.dirname(file)) || '未命名 Skill'
  }
  return {
    type: 'skill',
    name,
    summary,
    content: body.trim(),
    sourcePath: file,
    meta: {},
  }
}

function parseJsonFile(text, file) {
  let json
  try {
    json = JSON.parse(text)
  } catch {
    return []
  }
  const result = []
  const servers = extractMcpServers(json)
  if (servers) {
    for (const [name, server] of Object.entries(servers)) {
      if (!server || typeof server !== 'object') continue
      const command = typeof server.command === 'string' ? server.command : ''
      const args = Array.isArray(server.args) ? server.args.map(String) : []
      const url = typeof server.url === 'string' ? server.url : ''
      result.push({
        type: 'mcp',
        name,
        summary: url || [command, ...args].filter(Boolean).join(' '),
        content: JSON.stringify(server, null, 2),
        sourcePath: file,
        meta: {
          transport: typeof server.type === 'string' ? server.type : url ? 'http' : 'stdio',
          ...(command ? { command } : {}),
          ...(url ? { url } : {}),
          tools: [],
        },
      })
    }
    return result
  }
  const fn = parseFunctionObject(json)
  if (fn) result.push({ ...fn, sourcePath: file })
  return result
}

function extractMcpServers(json) {
  if (!json || typeof json !== 'object') return null
  if (json.mcpServers && typeof json.mcpServers === 'object') return json.mcpServers
  if (json.mcp && typeof json.mcp === 'object' && json.mcp.servers && typeof json.mcp.servers === 'object') {
    return json.mcp.servers
  }
  return null
}

function parseFunctionObject(json) {
  if (!json || typeof json !== 'object') return null
  const fn = json.function && typeof json.function === 'object' ? json.function : json
  if (typeof fn.name !== 'string') return null
  if (!('parameters' in fn) && !('input_schema' in fn)) return null
  return {
    type: 'function',
    name: fn.name,
    summary: typeof fn.description === 'string' ? fn.description : '',
    content: JSON.stringify(fn, null, 2),
    meta: { signature: fn.name, provider: '' },
  }
}

/* ---------- Magpie 库同步 ---------- */

function magpieLibraryPath() {
  return config.magpie.library ? path.resolve(expandPath(config.magpie.library)) : ''
}

function magpieAvailable() {
  return Boolean(magpieLibraryPath() && isAllowedPath(magpieLibraryPath())
    && fs.existsSync(magpieLibraryPath()))
}

async function scanMagpie() {
  const libraryPath = magpieLibraryPath()
  if (!magpieAvailable()) return []

  let library
  try {
    library = JSON.parse(await fs.promises.readFile(libraryPath, 'utf8'))
  } catch {
    return []
  }

  let hub = {}
  try {
    if (config.magpie.hub && isAllowedPath(config.magpie.hub)) {
      hub = JSON.parse(await fs.promises.readFile(path.resolve(expandPath(config.magpie.hub)), 'utf8'))
    }
  } catch {
    hub = {}
  }

  const out = []

  // Skill：按 library.json 的 home/source 目录找 SKILL.md（大多是 symlink）
  for (const skill of Array.isArray(library.skills) ? library.skills : []) {
    const name = typeof skill.name === 'string' ? skill.name : ''
    if (!name) continue
    const dirs = []
    if (skill.home && typeof skill.home.dir === 'string') dirs.push(skill.home.dir)
    if (skill.source && typeof skill.source.dir === 'string') dirs.push(skill.source.dir)
    dirs.push(path.join(HOME, '.config/magpie/library/skills', name))

    let file = null
    for (const dir of dirs) {
      const candidate = path.join(expandPath(dir), 'SKILL.md')
      if (fs.existsSync(candidate)) {
        file = candidate
        break
      }
    }
    if (!file) continue

    let text
    let realFile = file
    try {
      realFile = await fs.promises.realpath(file)
      text = await fs.promises.readFile(realFile, 'utf8')
    } catch {
      continue
    }
    const parsed = parseSkill(text, realFile)
    out.push({
      type: 'skill',
      name,
      summary: parsed.summary,
      content: parsed.content,
      sourcePath: realFile,
      tags: ['Magpie'],
      meta: {
        magpie: true,
        home: path.dirname(realFile),
        agents: Array.isArray(skill.agents) ? skill.agents : [],
      },
    })
  }

  // MCP：library.json 里有完整的 command/args/transport
  for (const server of Array.isArray(library.mcp) ? library.mcp : []) {
    const name = typeof server.name === 'string' ? server.name : ''
    if (!name) continue
    const transport = typeof server.transport === 'string' ? server.transport : ''
    const serverConfig = {}
    if (transport && transport !== 'stdio') serverConfig.type = transport
    if (typeof server.command === 'string') {
      serverConfig.command = server.command
      if (Array.isArray(server.args) && server.args.length > 0) serverConfig.args = server.args
      if (server.env && typeof server.env === 'object') serverConfig.env = server.env
      if (typeof server.cwd === 'string' && server.cwd) serverConfig.cwd = server.cwd
    } else if (typeof server.url === 'string') {
      serverConfig.url = server.url
      if (server.headers && typeof server.headers === 'object') serverConfig.headers = server.headers
    }
    if (!serverConfig.command && !serverConfig.url) continue

    const hubEntry = hub && typeof hub === 'object' ? hub[name] : null
    const tools = hubEntry && Array.isArray(hubEntry.tools)
      ? hubEntry.tools
          .map((tool) => (tool && typeof tool === 'object' ? tool.name : tool))
          .filter((tool) => typeof tool === 'string')
      : []
    const rawSummary = hubEntry && (hubEntry.says || hubEntry.title)
      ? String(hubEntry.says || hubEntry.title)
      : serverConfig.command || serverConfig.url || ''

    out.push({
      type: 'mcp',
      name,
      summary: rawSummary.slice(0, 240),
      content: JSON.stringify(serverConfig, null, 2),
      sourcePath: libraryPath,
      tags: ['Magpie'],
      meta: {
        transport: transport || (serverConfig.url ? 'http' : 'stdio'),
        ...(serverConfig.command
          ? { command: [serverConfig.command, ...(serverConfig.args || [])].join(' ') }
          : {}),
        ...(serverConfig.url ? { url: serverConfig.url } : {}),
        tools,
        magpie: true,
        agents: Array.isArray(server.agents) ? server.agents : [],
      },
    })
  }

  const seen = new Set()
  return out.filter((item) => {
    const key = `${item.type}|${item.name}|${item.sourcePath}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

/* ---------- 安装到本地 ---------- */

async function install(request) {
  if (!request || typeof request !== 'object') throw new Error('安装参数无效')
  const { type, name, targetKey, content, sourcePath, dryRun } = request
  if (!['mcp', 'skill', 'function'].includes(type)) throw new Error('未知能力类型')
  if (!name || typeof name !== 'string') throw new Error('名称不能为空')
  if (typeof content !== 'string') throw new Error('安装内容无效')
  if (content.length > 1024 * 1024) throw new Error('安装内容超过 1MB 限制')
  const target = config.targets[targetKey]
  if (!target) throw new Error('未知安装目标')
  if (!Array.isArray(target.types) || !target.types.includes(type)) {
    throw new Error('该目标不支持此类型')
  }
  const targetPath = path.resolve(expandPath(target.path))
  assertAllowedPath(targetPath)

  let plan
  if (type === 'mcp') {
    plan = await planMcp(targetPath, name, content)
  } else if (type === 'skill') {
    plan = await planSkill(targetPath, name, content, sourcePath)
  } else {
    plan = await planFunction(targetPath, name, content)
  }

  const wouldBackup = plan.backupTargets.filter((item) => fs.existsSync(item))
  if (dryRun) {
    return {
      targetPath: plan.targetPath,
      files: plan.files,
      preview: plan.preview,
      backupPaths: wouldBackup.map((item) => `${item}.bak-*`),
      written: false,
    }
  }

  const mainWindow = BrowserWindow.getAllWindows()[0] || null
  const confirm = await dialog.showMessageBox(mainWindow, {
    type: 'question',
    title: '安装到本地',
    message: `将写入 ${plan.targetPath}`,
    detail: plan.preview.slice(0, 2200),
    buttons: ['取消', '确认安装'],
    defaultId: 1,
    cancelId: 0,
    noLink: true,
  })
  if (confirm.response !== 1) {
    return {
      targetPath: plan.targetPath,
      files: plan.files,
      preview: plan.preview,
      backupPaths: [],
      written: false,
    }
  }

  const backupPaths = []
  for (const item of wouldBackup) {
    const backup = `${item}.bak-${timestamp()}`
    await copyIfExists(item, backup)
    backupPaths.push(backup)
  }

  if (type === 'mcp') {
    await fs.promises.mkdir(path.dirname(plan.targetPath), { recursive: true })
    await fs.promises.writeFile(plan.targetPath, plan.content, 'utf8')
  } else if (type === 'skill') {
    await installSkill(plan)
  } else {
    await fs.promises.mkdir(path.dirname(plan.targetPath), { recursive: true })
    await fs.promises.writeFile(plan.targetPath, plan.content, 'utf8')
  }

  return {
    targetPath: plan.targetPath,
    files: plan.files,
    preview: plan.preview,
    backupPaths,
    written: true,
  }
}

async function planMcp(targetPath, name, content) {
  let incoming
  try {
    incoming = JSON.parse(content)
  } catch {
    throw new Error('MCP 配置不是合法 JSON')
  }
  if (!incoming || typeof incoming !== 'object' || Array.isArray(incoming)) {
    throw new Error('MCP 配置必须是一个 JSON 对象')
  }
  let before = ''
  let existing = {}
  if (fs.existsSync(targetPath)) {
    before = await fs.promises.readFile(targetPath, 'utf8')
    try {
      existing = before.trim() ? JSON.parse(before) : {}
    } catch {
      throw new Error('目标配置文件不是合法 JSON，已中止')
    }
    if (!existing || typeof existing !== 'object' || Array.isArray(existing)) {
      throw new Error('目标配置文件不是 JSON 对象，已中止（避免覆盖）')
    }
  }
  if (!existing.mcpServers || typeof existing.mcpServers !== 'object' || Array.isArray(existing.mcpServers)) {
    existing.mcpServers = {}
  }

  if (incoming.mcpServers !== undefined) {
    if (
      !incoming.mcpServers ||
      typeof incoming.mcpServers !== 'object' ||
      Array.isArray(incoming.mcpServers)
    ) {
      throw new Error('mcpServers 必须是一个 JSON 对象')
    }
    Object.assign(existing.mcpServers, incoming.mcpServers)
  } else {
    existing.mcpServers[name] = incoming
  }

  const after = `${JSON.stringify(existing, null, 2)}\n`
  const preview = [
    `目标文件: ${targetPath}`,
    before ? `\n--- 现有内容（节选）---\n${before.slice(0, 800)}` : '',
    `\n--- 写入后（节选）---\n${after.slice(0, 1600)}`,
  ].join('')
  return { targetPath, files: [targetPath], backupTargets: [targetPath], content: after, preview }
}

async function planSkill(targetPath, name, content, sourcePath) {
  const dir = path.join(targetPath, slugify(name))
  const file = path.join(dir, 'SKILL.md')
  let text = content
  let copySource = null

  if (sourcePath && typeof sourcePath === 'string') {
    const source = path.resolve(expandPath(sourcePath))
    const skillFile = path.join(source, 'SKILL.md')
    if (isAllowedPath(source) && fs.existsSync(skillFile)) {
      copySource = source
      text = await fs.promises.readFile(skillFile, 'utf8')
    }
  }
  if (!text || !text.trim()) throw new Error('SKILL.md 内容为空')

  const preview = [
    `目标目录: ${dir}`,
    copySource ? `复制来源: ${copySource}` : '写入方式: 仅写 SKILL.md',
    `\n--- SKILL.md（节选）---\n${text.slice(0, 1600)}`,
  ].join('\n')
  return {
    targetPath: dir,
    files: [copySource ? dir : file],
    backupTargets: [dir],
    content: text,
    copySource,
    preview,
  }
}

async function planFunction(targetPath, name, content) {
  let parsed
  try {
    parsed = JSON.parse(content)
  } catch {
    throw new Error('Function Schema 不是合法 JSON')
  }
  const file = path.join(targetPath, `${slugify(name)}.json`)
  const after = `${JSON.stringify(parsed, null, 2)}\n`
  return {
    targetPath: file,
    files: [file],
    backupTargets: [file],
    content: after,
    preview: `目标文件: ${file}\n\n--- 写入内容（节选）---\n${after.slice(0, 1600)}`,
  }
}

async function installSkill(plan) {
  const { targetPath, copySource, content } = plan
  // 来源就是目标目录：已经是安装态，不再删除重建
  if (copySource && path.resolve(copySource) === path.resolve(targetPath)) return
  if (copySource) {
    if (fs.existsSync(targetPath)) {
      await fs.promises.rm(targetPath, { recursive: true, force: true })
    }
    await fs.promises.cp(copySource, targetPath, { recursive: true })
  } else {
    // 仅写 SKILL.md 时保留目录里已有的脚本等文件
    await fs.promises.mkdir(targetPath, { recursive: true })
    await fs.promises.writeFile(path.join(targetPath, 'SKILL.md'), content, 'utf8')
  }
}

async function copyIfExists(source, backup) {
  if (!fs.existsSync(source)) return
  const stat = await fs.promises.stat(source)
  if (stat.isDirectory()) {
    await fs.promises.cp(source, backup, { recursive: true, force: true })
  } else {
    await fs.promises.copyFile(source, backup)
  }
}

/* ---------- Electron 窗口 ---------- */

let mainWindow = null
let localIndex = null
let localUi = null

function assertTrusted(event) {
  if (!localUi || !isTrustedIpc(event, mainWindow, localUi.origin)) {
    throw new Error('桌面桥接仅允许本机 V2 工作台页面使用')
  }
}

function rendererRoot() {
  return app.isPackaged
    ? path.join(process.resourcesPath, 'v2-renderer')
    : path.join(__dirname, '..', 'frontend', 'dist')
}

function certificateMatches(certificate) {
  if (!localUi || !certificate) return false
  const expected = new Set([localUi.fingerprint, localUi.electronFingerprint])
  if (typeof certificate.fingerprint === 'string' && expected.has(certificate.fingerprint)) return true
  try {
    if (typeof certificate?.data === 'string') {
      const raw = certificate.data.includes('BEGIN CERTIFICATE')
        ? certificate.data
        : Buffer.from(certificate.data, 'base64')
      return expected.has(new crypto.X509Certificate(raw).fingerprint256)
    }
  } catch {
    // 继续尝试 Electron 提供的指纹字符串。
  }
  return false
}

function allowLocalCertificate(event, webContents, url, _error, certificate, callback) {
  try {
    const exactOrigin = localUi && new URL(url).origin === localUi.origin
    const exactPage = Boolean(mainWindow && webContents === mainWindow.webContents)
    const exactCertificate = certificateMatches(certificate)
    if (exactOrigin && exactPage && exactCertificate) {
      event.preventDefault()
      callback(true)
      return
    }
  } catch {
    // 下方统一拒绝。
  }
  callback(false)
}

function configurationErrorWindow() {
  mainWindow = new BrowserWindow({
    width: 720,
    height: 420,
    title: 'Personal Workbench V2',
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true },
  })
  mainWindow.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(
    '<meta charset="utf-8"><h2>Personal Workbench V2 未启用</h2>'
    + '<p>请在本机 ~/.workbench-v2-desktop.json 配置固定的 HTTPS cloudUrl 和 trustedOrigin。</p>'))
  mainWindow.on('closed', () => { mainWindow = null })
}

async function createWindow() {
  const upstream = trustedOrigin(config)
  if (!upstream) {
    configurationErrorWindow()
    return
  }
  localUi = await createLocalUiServer({
    rendererRoot: rendererRoot(),
    certificateDirectory: path.join(app.getPath('userData'), 'local-ui-tls'),
    upstreamOrigin: upstream,
    fetchImpl: (url, init) => net.fetch(url, init),
    port: LOCAL_UI_PORT,
  })
  app.on('certificate-error', allowLocalCertificate)

  mainWindow = new BrowserWindow({
    width: config.window.width,
    height: config.window.height,
    minWidth: 960,
    minHeight: 640,
    title: 'Personal Workbench V2',
    backgroundColor: '#f7f6f2',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  })

  // 本机 V2 资源更新后不沿用旧 hash 资源缓存。
  await mainWindow.webContents.session.clearCache().catch(() => {})
  await mainWindow.loadURL(`${localUi.origin}/`)
  mainWindow.webContents.on('render-process-gone', () => {
    if (!mainWindow || mainWindow.isDestroyed()) return
    mainWindow.loadURL(`${localUi.origin}/`)
  })
  mainWindow.webContents.on('will-navigate', (event, url) => {
    try {
      if (new URL(url).origin !== localUi.origin) {
        event.preventDefault()
        if (url.startsWith('https://')) shell.openExternal(url)
      }
    } catch {
      event.preventDefault()
    }
  })
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (isAllowedExternalUrl(url)) {
      shell.openExternal(url)
    }
    return { action: 'deny' }
  })

  mainWindow.on('closed', () => {
    mainWindow = null
  })
}

ipcMain.handle('desktop:info', (event) => {
  assertTrusted(event)
  return {
  version: app.getVersion(),
  platform: process.platform,
  magpieAvailable: magpieAvailable(),
  scanDirs: [],
  targets: config.capabilityAccessEnabled ? Object.entries(config.targets).map(([key, target]) => ({
    key,
    name: target.name,
    path: '',
    types: target.types,
  })) : [],
  }
})

ipcMain.handle('desktop:scan', (event) => { assertTrusted(event); return scanAll() })

ipcMain.handle('desktop:scan-magpie', (event) => { assertTrusted(event); return scanMagpie() })

ipcMain.handle('desktop:install', (event, request) => { assertTrusted(event); return install(request) })

ipcMain.handle('desktop:local-roots', (event) => { assertTrusted(event); return localIndex.roots() })
ipcMain.handle('desktop:local-add-root', async (event, kind, excludes) => {
  assertTrusted(event)
  const choice = await dialog.showOpenDialog(mainWindow, {
    title: '授权 Markdown 目录', properties: ['openDirectory'],
  })
  if (choice.canceled || choice.filePaths.length !== 1) return null
  return localIndex.addRoot(choice.filePaths[0], kind, excludes)
})
ipcMain.handle('desktop:local-excludes', (event, id, excludes) => {
  assertTrusted(event)
  return localIndex.setExcludes(id, excludes)
})
ipcMain.handle('desktop:local-remove-root', (event, id) => {
  assertTrusted(event)
  return localIndex.removeRoot(id)
})
ipcMain.handle('desktop:local-search', (event, query, kind) => {
  assertTrusted(event)
  return localIndex.search(query, kind)
})
ipcMain.handle('desktop:local-recent', (event) => { assertTrusted(event); return localIndex.recent() })
ipcMain.handle('desktop:local-open', (event, id) => { assertTrusted(event); return localIndex.openFile(id) })
ipcMain.handle('desktop:local-tree', (event, rootId) => {
  assertTrusted(event)
  if (typeof rootId !== 'string' || !rootId) throw new Error('目录无效')
  return localIndex.fileTree(rootId)
})
ipcMain.handle('desktop:local-read', (event, id) => {
  assertTrusted(event)
  if (typeof id !== 'string' || !id) throw new Error('文件无效')
  return localIndex.readNote(id)
})
ipcMain.handle('desktop:local-save', (event, id, content, expectedMtimeMs) => {
  assertTrusted(event)
  if (typeof id !== 'string' || !id) throw new Error('文件无效')
  if (typeof content !== 'string') throw new Error('内容无效')
  const mtime = expectedMtimeMs === undefined || expectedMtimeMs === null
    ? undefined
    : Number(expectedMtimeMs)
  if (mtime !== undefined && Number.isNaN(mtime)) throw new Error('mtime 无效')
  return localIndex.saveNote(id, content, mtime)
})
ipcMain.handle('desktop:local-create-note', (event, rootId, relativeDir, title, content) => {
  assertTrusted(event)
  if (typeof rootId !== 'string' || !rootId) throw new Error('目录无效')
  if (typeof title !== 'string') throw new Error('标题无效')
  const dir = typeof relativeDir === 'string' ? relativeDir : ''
  const body = typeof content === 'string' ? content : undefined
  return localIndex.createNote(rootId, dir, title, body)
})
ipcMain.handle('desktop:local-create-folder', (event, rootId, relativePath) => {
  assertTrusted(event)
  if (typeof rootId !== 'string' || !rootId) throw new Error('目录无效')
  if (typeof relativePath !== 'string' || !relativePath) throw new Error('路径无效')
  return localIndex.createFolder(rootId, relativePath)
})
ipcMain.handle('desktop:local-resources', (event) => { assertTrusted(event); return localIndex.resources() })
ipcMain.handle('desktop:local-add-resource', async (event, details) => {
  assertTrusted(event)
  const choice = await dialog.showOpenDialog(mainWindow, {
    title: '选择本地资源', properties: ['openFile', 'openDirectory'],
  })
  if (choice.canceled || choice.filePaths.length !== 1) return null
  return localIndex.addResource(choice.filePaths[0], details)
})
ipcMain.handle('desktop:local-remove-resource', (event, id) => {
  assertTrusted(event)
  return localIndex.removeResource(id)
})
ipcMain.handle('desktop:local-open-resource', (event, id) => {
  assertTrusted(event)
  return localIndex.openResource(id)
})

if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (!mainWindow) return
    if (mainWindow.isMinimized()) mainWindow.restore()
    mainWindow.focus()
  })
  app.whenReady().then(async () => {
    app.on('web-contents-created', (_event, contents) => {
      contents.session.setPermissionRequestHandler((_webContents, _permission, callback) => callback(false))
    })
    localIndex = createLocalIndex(path.join(app.getPath('userData'), 'local-markdown-index.json'),
      (file) => shell.openPath(file))
    await localIndex.load()
    await createWindow()
  }).catch((error) => {
    console.error('V2 初始化失败', error?.code || error?.name || 'unknown')
    dialog.showErrorBox('Personal Workbench V2 无法启动', '本机 V2 页面或本地 HTTPS 服务初始化失败，原有客户端与数据未受影响。')
    app.quit()
  })
}

app.on('before-quit', () => {
  if (!localUi) return
  localUi.server.closeAllConnections?.()
  void localUi.close()
  localUi = null
})

app.on('window-all-closed', () => {
  app.quit()
})
