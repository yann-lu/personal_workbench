const fs = require('node:fs/promises')
const path = require('node:path')
const crypto = require('node:crypto')

const MAX_DEPTH = 12
const MAX_FILES = 5000
const MAX_FILE_SIZE = 2 * 1024 * 1024

function slugifyTitle(title) {
  const slug = String(title)
    .trim()
    .replace(/[\\/:*?"<>|]+/g, '-')
    .replace(/\s+/g, '-')
    .replace(/^-+|-+$/g, '')
  return slug || 'note'
}

/** 授权目录内 Markdown 索引与读写。只有系统目录选择器可新增根目录，页面只使用不透明 ID。 */
function createLocalIndex(stateFile, openPath) {
  let state = { roots: [], files: {}, resources: {} }

  async function load() {
    try {
      const stored = JSON.parse(await fs.readFile(stateFile, 'utf8'))
      if (Array.isArray(stored.roots) && stored.files && typeof stored.files === 'object') {
        state = { roots: stored.roots, files: stored.files, resources: stored.resources || {} }
      }
    } catch (error) {
      if (error.code !== 'ENOENT') throw error
    }
  }

  async function save() {
    await fs.mkdir(path.dirname(stateFile), { recursive: true, mode: 0o700 })
    const tmp = `${stateFile}.${crypto.randomUUID()}.tmp`
    await fs.writeFile(tmp, JSON.stringify(state), { mode: 0o600 })
    await fs.rename(tmp, stateFile)
  }

  function publicRoot(root) {
    return { id: root.id, name: root.name, kind: root.kind, excludes: root.excludes }
  }

  function roots() {
    return state.roots.map(publicRoot)
  }

  async function addRoot(selectedPath, kind, excludes = []) {
    if (!['work', 'study'].includes(kind)) throw new Error('目录类型无效')
    const stat = await fs.lstat(selectedPath)
    if (!stat.isDirectory() || stat.isSymbolicLink()) throw new Error('仅支持真实目录')
    const real = await fs.realpath(selectedPath)
    if (state.roots.some((root) => root.path === real)) throw new Error('目录已授权')
    const root = {
      id: crypto.randomUUID(), path: real, name: path.basename(real), kind, excludes: validateExcludes(excludes),
    }
    state.roots.push(root)
    await save()
    await refreshRoot(root)
    return publicRoot(root)
  }

  function validateExcludes(excludes) {
    if (!Array.isArray(excludes) || excludes.length > 100) throw new Error('排除规则无效')
    return excludes.map((entry) => {
      if (typeof entry !== 'string' || !entry || entry.length > 200 || path.isAbsolute(entry)
          || entry.split(/[\\/]/).some((part) => part === '..' || part === '.')) {
        throw new Error('排除规则须为目录内相对路径')
      }
      return entry.replaceAll('\\', '/')
    })
  }

  async function setExcludes(rootId, excludes) {
    const root = state.roots.find((item) => item.id === rootId)
    if (!root) throw new Error('目录未授权')
    root.excludes = validateExcludes(excludes)
    await refreshRoot(root)
    await save()
    return publicRoot(root)
  }

  async function removeRoot(rootId) {
    const size = state.roots.length
    state.roots = state.roots.filter((root) => root.id !== rootId)
    if (state.roots.length === size) throw new Error('目录未授权')
    for (const [id, file] of Object.entries(state.files)) {
      if (file.rootId === rootId) delete state.files[id]
    }
    await save()
  }

  function excluded(root, relative) {
    const normalized = relative.split(path.sep).join('/')
    return root.excludes.some((entry) => normalized === entry || normalized.startsWith(`${entry}/`))
  }

  function rootById(rootId) {
    const root = state.roots.find((item) => item.id === rootId)
    if (!root) throw new Error('目录未授权')
    return root
  }

  function normalizeRelative(relative, { allowEmpty = false } = {}) {
    if (typeof relative !== 'string') throw new Error('路径无效')
    const cleaned = relative.replaceAll('\\', '/').replace(/^\/+|\/+$/g, '')
    if (!cleaned && !allowEmpty) throw new Error('路径无效')
    if (path.isAbsolute(relative)) throw new Error('路径须为目录内相对路径')
    for (const part of cleaned.split('/').filter(Boolean)) {
      if (part === '..' || part === '.' || part.startsWith('.')) throw new Error('路径非法')
    }
    return cleaned
  }

  function stripYamlFrontMatter(source) {
    if (!source.startsWith('---')) return source
    const matched = source.match(/^---\r?\n[\s\S]*?\r?\n---\r?\n?/)
    return matched ? source.slice(matched[0].length) : source
  }

  function titleFromContent(content, relative) {
    const body = stripYamlFrontMatter(content)
    return body.match(/^#\s+(.+)$/m)?.[1]?.trim() || path.basename(relative, '.md')
  }

  async function assertMarkdownInRoot(root, relative) {
    if (!relative || !relative.toLowerCase().endsWith('.md')) throw new Error('仅支持 Markdown 文件')
    if (excluded(root, relative)) throw new Error('路径已排除')
    const absolute = path.join(root.path, relative)
    let stat
    try {
      stat = await fs.lstat(absolute)
    } catch (error) {
      if (error.code === 'ENOENT') throw new Error('文件不存在')
      throw error
    }
    if (!stat.isFile() || stat.isSymbolicLink()) throw new Error('路径不是普通文件')
    const real = await fs.realpath(absolute)
    const inside = path.relative(root.path, real)
    if (!inside || inside.startsWith('..') || path.isAbsolute(inside)) throw new Error('文件已越出授权目录')
    if (!real.toLowerCase().endsWith('.md')) throw new Error('仅支持 Markdown 文件')
    return { absolute, real, stat }
  }

  async function atomicWriteFile(target, content) {
    const tmp = `${target}.${crypto.randomUUID()}.tmp`
    await fs.writeFile(tmp, content, { encoding: 'utf8', mode: 0o644 })
    await fs.rename(tmp, target)
  }

  function compareNodes(a, b) {
    if (a.type !== b.type) return a.type === 'folder' ? -1 : 1
    return a.name.localeCompare(b.name, 'zh-CN')
  }

  function mergeTreeFolder(children, folderName, folderRel) {
    let folder = children.find((item) => item.type === 'folder' && item.name === folderName)
    if (!folder) {
      folder = { type: 'folder', name: folderName, relativePath: folderRel, children: [] }
      children.push(folder)
    }
    return folder.children
  }

  async function fileTree(rootId) {
    const root = rootById(rootId)
    await refreshRoot(root)
    const children = []
    for (const [id, file] of Object.entries(state.files)) {
      if (file.rootId !== root.id) continue
      const rel = file.relative.split(path.sep).join('/')
      const parts = rel.split('/')
      const fileName = parts.pop()
      let bucket = children
      let prefix = ''
      for (const part of parts) {
        prefix = prefix ? `${prefix}/${part}` : part
        bucket = mergeTreeFolder(bucket, part, prefix)
      }
      bucket.push({
        type: 'file',
        name: fileName,
        relativePath: rel,
        title: file.title,
        mtimeMs: file.mtimeMs,
        mtime: file.updatedAt,
        id,
      })
    }
    function sortTree(nodes) {
      nodes.sort(compareNodes)
      for (const node of nodes) {
        if (node.type === 'folder' && node.children) sortTree(node.children)
      }
    }
    sortTree(children)
    return {
      rootId: root.id,
      rootName: root.name,
      kind: root.kind,
      children,
    }
  }

  async function readNote(id) {
    const file = state.files[id]
    const root = file && state.roots.find((item) => item.id === file.rootId)
    if (!root) throw new Error('文件未授权')
    const { real, stat } = await assertMarkdownInRoot(root, file.relative)
    const content = await fs.readFile(real, 'utf8')
    const title = titleFromContent(content, file.relative)
    state.files[id] = {
      ...file,
      title,
      content,
      mtimeMs: stat.mtimeMs,
      size: stat.size,
      updatedAt: stat.mtime.toISOString(),
    }
    await save()
    return {
      id,
      content,
      title,
      relativePath: file.relative.split(path.sep).join('/'),
      root: root.name,
      rootId: root.id,
      mtimeMs: stat.mtimeMs,
      size: stat.size,
      updatedAt: stat.mtime.toISOString(),
    }
  }

  async function saveNote(id, content, expectedMtimeMs) {
    if (typeof content !== 'string') throw new Error('内容无效')
    if (Buffer.byteLength(content, 'utf8') > MAX_FILE_SIZE) throw new Error('文件过大')
    const file = state.files[id]
    const root = file && state.roots.find((item) => item.id === file.rootId)
    if (!root) throw new Error('文件未授权')
    const { real, stat } = await assertMarkdownInRoot(root, file.relative)
    if (expectedMtimeMs != null && Number(expectedMtimeMs) !== stat.mtimeMs) {
      return {
        stale: true,
        mtimeMs: stat.mtimeMs,
        updatedAt: stat.mtime.toISOString(),
      }
    }
    await atomicWriteFile(real, content)
    const next = await fs.stat(real)
    const title = titleFromContent(content, file.relative)
    state.files[id] = {
      ...file,
      title,
      content,
      mtimeMs: next.mtimeMs,
      size: next.size,
      updatedAt: next.mtime.toISOString(),
    }
    await save()
    return {
      stale: false,
      mtimeMs: next.mtimeMs,
      updatedAt: next.mtime.toISOString(),
      title,
    }
  }

  async function createFolder(rootId, relativePath) {
    const root = rootById(rootId)
    const rel = normalizeRelative(relativePath, { allowEmpty: false })
    if (rel.toLowerCase().endsWith('.md')) throw new Error('文件夹路径无效')
    if (excluded(root, rel)) throw new Error('路径已排除')
    const absolute = path.join(root.path, ...rel.split('/'))
    if (await fs.stat(absolute).catch(() => null)) throw new Error('路径已存在')
    const parent = path.dirname(absolute)
    await fs.mkdir(parent, { recursive: true })
    const parentReal = await fs.realpath(parent)
    const inside = path.relative(root.path, parentReal)
    if (!inside || inside.startsWith('..') || path.isAbsolute(inside)) throw new Error('路径越界')
    await fs.mkdir(absolute, { recursive: false })
    return { relativePath: rel }
  }

  async function createNote(rootId, relativeDir, title, content) {
    const root = rootById(rootId)
    if (typeof title !== 'string' || !title.trim() || title.length > 200) throw new Error('标题无效')
    const dir = normalizeRelative(relativeDir || '', { allowEmpty: true })
    const name = `${slugifyTitle(title)}.md`
    const relative = dir ? `${dir}/${name}` : name
    normalizeRelative(relative)
    const absolute = path.join(root.path, ...relative.split('/'))
    if (excluded(root, relative)) throw new Error('路径已排除')
    try {
      await fs.access(absolute)
      throw new Error('文件已存在')
    } catch (error) {
      if (error.code !== 'ENOENT') throw error
    }
    if (dir) await fs.mkdir(path.dirname(absolute), { recursive: true })
    const body = typeof content === 'string' && content.trim()
      ? content
      : `# ${title.trim()}\n\n`
    if (Buffer.byteLength(body, 'utf8') > MAX_FILE_SIZE) throw new Error('文件过大')
    await atomicWriteFile(absolute, body)
    await refreshRoot(root)
    const key = `${root.id}:${relative}`
    const entry = Object.entries(state.files).find(([, item]) => item.key === key)
    if (!entry) throw new Error('创建后索引失败')
    return { id: entry[0], relativePath: relative, title: titleFromContent(body, relative) }
  }

  async function refreshRoot(root) {
    const seen = new Set()
    let count = 0
    async function walk(dir, depth) {
      if (depth > MAX_DEPTH || count >= MAX_FILES) return
      let entries
      try {
        entries = await fs.readdir(dir, { withFileTypes: true })
      } catch (error) {
        if (error.code === 'ENOENT' || error.code === 'EACCES') return
        throw error
      }
      for (const entry of entries) {
        if (count >= MAX_FILES) break
        if (entry.name.startsWith('.') || entry.isSymbolicLink()) continue
        const absolute = path.join(dir, entry.name)
        const relative = path.relative(root.path, absolute)
        if (excluded(root, relative)) continue
        if (entry.isDirectory()) {
          await walk(absolute, depth + 1)
        } else if (entry.isFile() && entry.name.toLowerCase().endsWith('.md')) {
          count++
          const stat = await fs.lstat(absolute)
          if (!stat.isFile() || stat.size > MAX_FILE_SIZE) continue
          const real = await fs.realpath(absolute)
          const inside = path.relative(root.path, real)
          if (!inside || inside.startsWith('..') || path.isAbsolute(inside)) continue
          const key = `${root.id}:${relative}`
          seen.add(key)
          const existing = Object.entries(state.files).find(([, file]) => file.key === key)
          if (existing && existing[1].mtimeMs === stat.mtimeMs && existing[1].size === stat.size) continue
          const content = await fs.readFile(absolute, 'utf8')
          const title = content.match(/^#\s+(.+)$/m)?.[1]?.trim() || path.basename(relative, '.md')
          const id = existing?.[0] || crypto.randomUUID()
          state.files[id] = { key, rootId: root.id, relative, title, content,
            mtimeMs: stat.mtimeMs, size: stat.size, updatedAt: stat.mtime.toISOString() }
        }
      }
    }
    const rootStat = await fs.lstat(root.path).catch(() => null)
    if (rootStat?.isDirectory() && !rootStat.isSymbolicLink()
        && await fs.realpath(root.path) === root.path) {
      await walk(root.path, 0)
    }
    for (const [id, file] of Object.entries(state.files)) {
      if (file.rootId === root.id && !seen.has(file.key)) delete state.files[id]
    }
    await save()
  }

  async function refreshAll() {
    for (const root of state.roots) await refreshRoot(root)
  }

  async function search(query, kind) {
    if (typeof query !== 'string' || query.length > 100) throw new Error('搜索词无效')
    await refreshAll()
    const term = query.trim().toLowerCase()
    if (!term) return []
    const out = []
    for (const [id, file] of Object.entries(state.files)) {
      const root = state.roots.find((item) => item.id === file.rootId)
      if (!root || (kind && root.kind !== kind)) continue
      const body = file.content.toLowerCase()
      const offset = body.indexOf(term)
      if (offset < 0 && !file.title.toLowerCase().includes(term)) continue
      out.push({ id, kind: root.kind, title: file.title, root: root.name,
        relativePath: file.relative, updatedAt: file.updatedAt,
        excerpt: offset < 0 ? '' : file.content.slice(Math.max(0, offset - 50), offset + term.length + 110) })
      if (out.length >= 100) break
    }
    return out
  }

  async function recent() {
    await refreshAll()
    return Object.entries(state.files).map(([id, file]) => {
      const root = state.roots.find((item) => item.id === file.rootId)
      return root ? { id, kind: root.kind, title: file.title, root: root.name,
        relativePath: file.relative, updatedAt: file.updatedAt } : null
    }).filter(Boolean).sort((a, b) => b.updatedAt.localeCompare(a.updatedAt)).slice(0, 8)
  }

  async function openFile(id) {
    const file = state.files[id]
    const root = file && state.roots.find((item) => item.id === file.rootId)
    if (!root) throw new Error('文件未授权')
    const absolute = path.join(root.path, file.relative)
    const real = await fs.realpath(absolute)
    const relative = path.relative(root.path, real)
    if (!relative || relative.startsWith('..') || path.isAbsolute(relative)
        || !real.toLowerCase().endsWith('.md') || excluded(root, file.relative)) {
      throw new Error('文件已越出授权目录')
    }
    const error = await openPath(real)
    if (error) throw new Error('无法打开本地文件')
  }

  function resources() {
    return Object.entries(state.resources).map(([id, item]) => ({ id, name: item.name,
      category: item.category, tags: item.tags, description: item.description,
      projectId: item.projectId, fileName: path.basename(item.path) }))
  }

  async function addResource(selectedPath, details) {
    const stat = await fs.lstat(selectedPath)
    if ((!stat.isFile() && !stat.isDirectory()) || stat.isSymbolicLink()) {
      throw new Error('仅支持真实文件或目录')
    }
    const real = await fs.realpath(selectedPath)
    const name = String(details?.name || path.basename(real)).trim()
    if (!name || name.length > 128) throw new Error('资源名称无效')
    const id = crypto.randomUUID()
    state.resources[id] = { path: real, name,
      category: String(details?.category || '').slice(0, 64),
      tags: String(details?.tags || '').slice(0, 256),
      description: String(details?.description || '').slice(0, 512),
      projectId: details?.projectId || null }
    await save()
    return resources().find((item) => item.id === id)
  }

  async function removeResource(id) {
    if (!state.resources[id]) throw new Error('本地资源不存在')
    delete state.resources[id]
    await save()
  }

  async function openResource(id) {
    const item = state.resources[id]
    if (!item) throw new Error('本地资源不存在')
    const stat = await fs.lstat(item.path)
    if (stat.isSymbolicLink() || await fs.realpath(item.path) !== item.path) {
      throw new Error('本地资源路径已变化')
    }
    const error = await openPath(item.path)
    if (error) throw new Error('无法打开本地资源')
  }

  return {
    load,
    roots,
    addRoot,
    setExcludes,
    removeRoot,
    refreshAll,
    search,
    recent,
    openFile,
    fileTree,
    readNote,
    saveNote,
    createNote,
    createFolder,
    resources,
    addResource,
    removeResource,
    openResource,
  }
}

module.exports = { createLocalIndex }
