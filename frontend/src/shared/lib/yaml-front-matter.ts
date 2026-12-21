/** 剥离 Obsidian/常见笔记顶部的 YAML front matter，仅用于展示解析 */
export function stripYamlFrontMatter(source: string): string {
  if (!source.startsWith('---')) return source
  const matched = source.match(/^---\r?\n[\s\S]*?\r?\n---\r?\n?/)
  if (!matched) return source
  return source.slice(matched[0].length)
}

/** 取正文首个 Markdown 标题（跳过 front matter） */
export function titleAfterFrontMatter(source: string): string | null {
  const body = stripYamlFrontMatter(source)
  const line = body.match(/^#\s+(.+)$/m)?.[1]?.trim()
  return line || null
}