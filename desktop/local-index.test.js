const test = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs/promises')
const os = require('node:os')
const path = require('node:path')
const { createLocalIndex } = require('./local-index')

test('授权范围、增删改、排除和撤销使用临时 Markdown 验证', async () => {
  const temporary = await fs.mkdtemp(path.join(os.tmpdir(), 'workbench-index-'))
  try {
    const root = path.join(temporary, 'allowed')
    const outside = path.join(temporary, 'outside.md')
    await fs.mkdir(root)
    await fs.writeFile(outside, '# 外部秘密\n不应出现')
    await fs.writeFile(path.join(root, 'a.md'), '# 样本 A\n首次内容')
    await fs.symlink(outside, path.join(root, 'escape.md'))
    await fs.mkdir(path.join(root, '.hidden'))
    await fs.writeFile(path.join(root, '.hidden', 'private.md'), '# 隐藏')
    const opened = []
    const index = createLocalIndex(path.join(temporary, 'index.json'), async (file) => {
      opened.push(file)
      return ''
    })
    await index.load()
    assert.deepEqual(index.roots(), [])
    assert.deepEqual(await index.search('首次'), [])
    await assert.rejects(() => index.openFile('nonexistent'), /未授权/)
    const grant = await index.addRoot(root, 'work')
    assert.equal(index.roots().length, 1)
    assert.equal((await index.search('首次')).length, 1)
    assert.deepEqual(await index.search('外部秘密'), [])
    assert.deepEqual(await index.search('隐藏'), [])
    const original = (await index.search('首次'))[0]
    await index.openFile(original.id)
    assert.deepEqual(opened, [await fs.realpath(path.join(root, 'a.md'))])
    await fs.writeFile(path.join(root, 'a.md'), '# 样本 A\n修改后的内容更多')
    assert.equal((await index.search('修改后')).length, 1)
    await fs.writeFile(path.join(root, 'new.md'), '# 新增\n第二个样本')
    assert.equal((await index.search('第二个')).length, 1)
    await index.setExcludes(grant.id, ['new.md'])
    assert.deepEqual(await index.search('第二个'), [])
    await fs.unlink(path.join(root, 'a.md'))
    assert.deepEqual(await index.search('修改后'), [])
    await index.removeRoot(grant.id)
    assert.deepEqual(index.roots(), [])
    await assert.rejects(() => index.openFile(original.id), /未授权/)
  } finally {
    await fs.rm(temporary, { recursive: true, force: true })
  }
})

test('拒绝绝对路径和向上越界排除规则', async () => {
  const temporary = await fs.mkdtemp(path.join(os.tmpdir(), 'workbench-index-'))
  try {
    const index = createLocalIndex(path.join(temporary, 'index.json'), async () => '')
    await index.load()
    await assert.rejects(() => index.addRoot(temporary, 'work', ['../escape']), /相对路径/)
    await assert.rejects(() => index.addRoot(temporary, 'work', ['/tmp']), /相对路径/)
    assert.deepEqual(index.roots(), [])
  } finally {
    await fs.rm(temporary, { recursive: true, force: true })
  }
})

test('打开前再次校验路径，资源入口只保存本机 ID', async () => {
  const temporary = await fs.mkdtemp(path.join(os.tmpdir(), 'workbench-index-'))
  try {
    const root = path.join(temporary, 'allowed')
    await fs.mkdir(root)
    const file = path.join(root, 'note.md')
    const outside = path.join(temporary, 'outside.md')
    await fs.writeFile(file, '# 授权样本')
    await fs.writeFile(outside, '# 越界样本')
    const opened = []
    const index = createLocalIndex(path.join(temporary, 'index.json'), async (value) => {
      opened.push(value); return ''
    })
    await index.load()
    await index.addRoot(root, 'study')
    const hit = (await index.search('授权'))[0]
    const resource = await index.addResource(outside, { name: '本地资源', tags: '测试' })
    assert.equal(index.resources()[0].fileName, 'outside.md')
    assert.equal(JSON.stringify(index.resources()).includes(temporary), false)
    await index.openResource(resource.id)
    await fs.unlink(file)
    await fs.symlink(outside, file)
    await assert.rejects(() => index.openFile(hit.id), /越出授权目录/)
    assert.equal(opened.length, 1)
    await index.removeResource(resource.id)
    await assert.rejects(() => index.openResource(resource.id), /不存在/)
  } finally {
    await fs.rm(temporary, { recursive: true, force: true })
  }
})
