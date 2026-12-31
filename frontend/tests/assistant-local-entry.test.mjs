import test from 'node:test'
import assert from 'node:assert/strict'
import {
  ASSISTANT_LOCAL_ENTRY_KEY,
  assistantDisplayUrl,
  normalizeAssistantRootEntry,
  readAssistantLocalEntry,
  saveAssistantLocalEntry,
  shouldFallbackToDefaultAssistant,
} from '../src/features/assistant/local-entry.ts'
import { TRACEBOT_LOCAL_ENTRY_KEY } from '../src/shared/lib/tracebot-entry.ts'

function memoryStorage(initial = {}) {
  const values = new Map(Object.entries(initial))
  return {
    values,
    getItem(key) {
      return values.has(key) ? values.get(key) : null
    },
    setItem(key, value) {
      values.set(key, String(value))
    },
    removeItem(key) {
      values.delete(key)
    },
  }
}

test('助手根地址拒绝子路径、公网地址和凭据', () => {
  assert.equal(normalizeAssistantRootEntry('http://127.0.0.1:8090/'), 'http://127.0.0.1:8090')
  assert.equal(normalizeAssistantRootEntry('http://localhost:8090/?x=1'), 'http://localhost:8090')
  assert.equal(normalizeAssistantRootEntry('http://[::1]:8090'), 'http://[::1]:8090')
  for (const value of [
    'http://127.0.0.1:8090/tracebot/',
    'http://127.0.0.1:8090/other',
    'https://tracebot.example.test/',
    'http://user:secret@127.0.0.1:8090',
    'http://127.0.0.1.example.test:8090',
  ]) {
    assert.equal(normalizeAssistantRootEntry(value), null, value)
  }
})

test('V3 页面 URL 迁移为根地址且不保留 /tracebot API 前缀', () => {
  const storage = memoryStorage({
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390/tracebot/',
  })
  assert.equal(readAssistantLocalEntry(storage), 'http://127.0.0.1:19390')
  assert.equal(storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY), 'http://127.0.0.1:19390')
  assert.equal(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY), null)
})

test('曾被旧迁移污染的当前键也归一到根地址', () => {
  const storage = memoryStorage({
    [ASSISTANT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390/tracebot',
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390/tracebot/',
  })
  assert.equal(readAssistantLocalEntry(storage), 'http://127.0.0.1:19390')
  assert.equal(storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY), 'http://127.0.0.1:19390')
  assert.equal(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY), null)
})

test('恢复默认持久覆盖旧键且后续刷新不再回退', () => {
  const storage = memoryStorage({
    [ASSISTANT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390',
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390/tracebot/',
  })
  assert.equal(saveAssistantLocalEntry('http://127.0.0.1:8090', storage), 'http://127.0.0.1:8090')
  assert.equal(storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY), 'http://127.0.0.1:8090')
  assert.equal(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY), null)
  assert.equal(readAssistantLocalEntry(storage), 'http://127.0.0.1:8090')
  assert.equal(assistantDisplayUrl(storage), 'http://127.0.0.1:8090')
})

test('旧公网地址或任意子路径不作为 API 根', () => {
  const publicStorage = memoryStorage({
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'https://tracebot.example.test/tracebot/',
  })
  assert.equal(readAssistantLocalEntry(publicStorage), null)
  assert.equal(assistantDisplayUrl(publicStorage), 'http://127.0.0.1:8090')

  const pathStorage = memoryStorage({
    [ASSISTANT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:8090/other',
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:8090/tracebot/',
  })
  assert.equal(readAssistantLocalEntry(pathStorage), null)
  assert.equal(saveAssistantLocalEntry('https://tracebot.example.test/', pathStorage), null)
  assert.equal(saveAssistantLocalEntry('http://127.0.0.1:8090/other', pathStorage), null)
})

test('自定义本机入口仅在网络失败时可回退默认 8090', () => {
  assert.equal(shouldFallbackToDefaultAssistant(null, new Error('offline')), false)
  assert.equal(shouldFallbackToDefaultAssistant('http://127.0.0.1:8090', new Error('offline')), false)
  assert.equal(shouldFallbackToDefaultAssistant('http://127.0.0.1:19390', new Error('offline')), true)
  const unauthorized = Object.assign(new Error('unauthorized'), { status: 401 })
  assert.equal(shouldFallbackToDefaultAssistant('http://127.0.0.1:19390', unauthorized), false)
})
