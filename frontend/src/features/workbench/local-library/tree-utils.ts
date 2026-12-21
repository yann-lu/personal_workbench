import type { LocalTreeNode } from '@/shared/lib/desktop'

export function flattenFiles(nodes: LocalTreeNode[], out: LocalTreeNode[] = []) {
  for (const node of nodes) {
    if (node.type === 'file' && node.id) out.push(node)
    else if (node.children) flattenFiles(node.children, out)
  }
  return out
}

export function filterTree(nodes: LocalTreeNode[], query: string): LocalTreeNode[] {
  const term = query.trim().toLowerCase()
  if (!term) return nodes
  const walk = (list: LocalTreeNode[]): LocalTreeNode[] => {
    const next: LocalTreeNode[] = []
    for (const node of list) {
      if (node.type === 'file') {
        const hay = `${node.title ?? ''} ${node.name} ${node.relativePath}`.toLowerCase()
        if (hay.includes(term)) next.push(node)
      } else if (node.children) {
        const children = walk(node.children)
        if (children.length) next.push({ ...node, children })
      }
    }
    return next
  }
  return walk(nodes)
}

export function dirname(relativePath: string) {
  const parts = relativePath.split('/')
  parts.pop()
  return parts.join('/')
}

export function resolveRelativeLink(currentRelative: string, href: string) {
  const clean = href.split('#')[0].split('?')[0]
  if (!clean || clean.startsWith('http://') || clean.startsWith('https://')) return null
  if (clean.startsWith('/')) return null
  const baseParts = dirname(currentRelative).split('/').filter(Boolean)
  const linkParts = clean.split('/')
  for (const part of linkParts) {
    if (part === '..') baseParts.pop()
    else if (part !== '.' && part) baseParts.push(part)
  }
  const joined = baseParts.join('/')
  if (!joined.toLowerCase().endsWith('.md')) return `${joined}.md`
  return joined
}

export function parseOutline(content: string) {
  const lines = content.split('\n')
  const items: { level: number; text: string }[] = []
  for (const line of lines) {
    const match = line.match(/^(#{1,6})\s+(.+)$/)
    if (match) items.push({ level: match[1].length, text: match[2].trim() })
  }
  return items
}