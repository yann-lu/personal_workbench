#!/usr/bin/env node
/** 在已授权目录内用临时路径验证读写；不删除用户既有笔记。 */
const fs = require('node:fs/promises')
const os = require('node:os')
const path = require('node:path')
const { createLocalIndex } = require('../../desktop/local-index')

const stateFile = path.join(
  os.homedir(),
  'Library/Application Support/personal-workbench-desktop/local-markdown-index.json',
)

async function main() {
  const index = createLocalIndex(stateFile, async () => '')
  await index.load()
  const roots = index.roots()
  const work = roots.find((r) => r.kind === 'work')
  if (!work) {
    console.log(JSON.stringify({ ok: false, reason: 'no_work_root' }))
    process.exit(1)
  }
  const tree = await index.fileTree(work.id)
  const countFiles = (nodes) => {
    let n = 0
    for (const node of nodes) {
      if (node.type === 'file') n++
      else if (node.children) n += countFiles(node.children)
    }
    return n
  }
  const fileCount = countFiles(tree.children)
  const tempDir = '_wb-verify-temp'
  const stamp = Date.now()
  const title = `wb-verify-${stamp}`
  await index.createFolder(work.id, tempDir).catch(() => {})
  const created = await index.createNote(work.id, tempDir, title, `# ${title}\n\n验收写入`)
  const read = await index.readNote(created.id)
  const saved = await index.saveNote(created.id, `# ${title}\n\n验收保存`, read.mtimeMs)
  if (saved.stale) throw new Error('unexpected stale')
  const relFile = created.relativePath
  const rootEntry = JSON.parse(await fs.readFile(stateFile, 'utf8')).roots.find((r) => r.id === work.id)
  const absFile = path.join(rootEntry.path, relFile)
  const disk = await fs.readFile(absFile, 'utf8')
  await fs.unlink(absFile)
  await index.fileTree(work.id)
  console.log(
    JSON.stringify({
      ok: true,
      fileCount,
      tempRelative: relFile,
      diskIncludes: disk.includes('验收保存'),
    }),
  )
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})