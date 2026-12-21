import type { ImportCandidate } from '@/entities/capability/types'

const MAX_FILES = 300
const MAX_FILE_SIZE = 512 * 1024

/**
 * 浏览器本地解析：把用户选择的文件/目录解析成能力库导入候选。
 * 只读取文本类文件（SKILL.md、JSON），不修改源文件。
 */
export async function parseLocalFiles(files: File[]): Promise<ImportCandidate[]> {
  const candidates: ImportCandidate[] = []
  for (const file of files.slice(0, MAX_FILES)) {
    if (file.size > MAX_FILE_SIZE) continue
    const path = (file as File & { webkitRelativePath?: string }).webkitRelativePath || file.name
    if (path.includes('node_modules/') || path.includes('/.git/')) continue
    const lower = file.name.toLowerCase()
    if (lower === 'skill.md') {
      const parsed = parseSkill(await file.text(), path)
      if (parsed) candidates.push(parsed)
      continue
    }
    if (lower.endsWith('.json')) {
      candidates.push(...parseJsonFile(await file.text(), path))
    }
  }
  return dedupe(candidates)
}

function parseSkill(text: string, path: string): ImportCandidate | null {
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
    const parts = path.split('/')
    name = parts.length >= 2 ? parts[parts.length - 2] : '未命名 Skill'
  }
  return {
    type: 'skill',
    name,
    summary,
    content: body.trim(),
    sourcePath: path,
    meta: {},
  }
}

function parseJsonFile(text: string, path: string): ImportCandidate[] {
  let json: unknown
  try {
    json = JSON.parse(text)
  } catch {
    return []
  }
  const result: ImportCandidate[] = []
  const servers = extractMcpServers(json)
  if (servers) {
    for (const [name, server] of Object.entries(servers)) {
      if (!server || typeof server !== 'object') continue
      const entry = server as Record<string, unknown>
      const command = typeof entry.command === 'string' ? entry.command : ''
      const args = Array.isArray(entry.args) ? entry.args.map(String) : []
      const url = typeof entry.url === 'string' ? entry.url : ''
      result.push({
        type: 'mcp',
        name,
        summary: url || [command, ...args].filter(Boolean).join(' '),
        content: JSON.stringify(entry, null, 2),
        sourcePath: path,
        meta: {
          transport: typeof entry.type === 'string' ? entry.type : url ? 'http' : 'stdio',
          ...(command ? { command } : {}),
          ...(url ? { url } : {}),
          tools: [],
        },
      })
    }
    return result
  }
  const fn = parseFunctionObject(json)
  if (fn) {
    result.push({ ...fn, sourcePath: path })
  }
  return result
}

function extractMcpServers(json: unknown): Record<string, unknown> | null {
  if (!json || typeof json !== 'object') return null
  const root = json as Record<string, unknown>
  if (root.mcpServers && typeof root.mcpServers === 'object') {
    return root.mcpServers as Record<string, unknown>
  }
  if (root.mcp && typeof root.mcp === 'object') {
    const servers = (root.mcp as Record<string, unknown>).servers
    if (servers && typeof servers === 'object') return servers as Record<string, unknown>
  }
  return null
}

function parseFunctionObject(json: unknown): ImportCandidate | null {
  if (!json || typeof json !== 'object') return null
  const root = json as Record<string, unknown>
  const fn = root.function && typeof root.function === 'object'
    ? (root.function as Record<string, unknown>)
    : root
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

function dedupe(items: ImportCandidate[]): ImportCandidate[] {
  const seen = new Set<string>()
  return items.filter((item) => {
    const key = `${item.type}|${item.name}|${item.sourcePath ?? ''}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}
