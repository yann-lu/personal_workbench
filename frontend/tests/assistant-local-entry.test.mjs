import test from 'node:test'
import assert from 'node:assert/strict'
import {
  ASSISTANT_LOCAL_ENTRY_KEY,
  LOOPBACK_ASSISTANT_PROXY_PATH,
  assistantFallbackBase,
  assistantDisplayUrl,
  isLoopbackAssistantPage,
  normalizeAssistantRootEntry,
  readAssistantLocalEntry,
  resolveAssistantApiBase,
  resolveAssistantRequestBase,
  saveAssistantLocalEntry,
  shouldFallbackToDefaultAssistant,
} from '../src/features/assistant/local-entry.ts'
import {
  assertAssistantEventStream,
  parseAssistantJsonEnvelope,
} from '../src/features/assistant/assistant-response.ts'
import { TRACEBOT_LOCAL_ENTRY_KEY } from '../src/shared/lib/tracebot-entry.ts'

const LOOPBACK_LOCATION = { protocol: 'https:', hostname: '127.0.0.1' }
const PUBLIC_LOCATION = { protocol: 'http:', hostname: '101.34.207.232' }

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
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19391/tracebot/',
  })
  assert.equal(readAssistantLocalEntry(storage), 'http://127.0.0.1:19391')
  assert.equal(storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY), 'http://127.0.0.1:19391')
  assert.equal(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY), null)
})

test('旧 19390 预览配置自动清理并从同源通道恢复默认', () => {
  const storage = memoryStorage({
    [ASSISTANT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390',
    [TRACEBOT_LOCAL_ENTRY_KEY]: 'http://127.0.0.1:19390/tracebot/',
  })
  assert.equal(readAssistantLocalEntry(storage), null)
  assert.equal(storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY), null)
  assert.equal(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY), null)
  assert.equal(resolveAssistantApiBase(LOOPBACK_LOCATION, storage), LOOPBACK_ASSISTANT_PROXY_PATH)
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
  assert.equal(resolveAssistantApiBase(LOOPBACK_LOCATION, storage), LOOPBACK_ASSISTANT_PROXY_PATH)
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

test('自定义本机入口仅在网络失败时回退同源通道', () => {
  assert.equal(shouldFallbackToDefaultAssistant(null, new Error('offline')), false)
  assert.equal(shouldFallbackToDefaultAssistant('http://127.0.0.1:8090', new Error('offline')), false)
  assert.equal(shouldFallbackToDefaultAssistant('http://127.0.0.1:19391', new Error('offline')), true)
  const unauthorized = Object.assign(new Error('unauthorized'), { status: 401 })
  assert.equal(shouldFallbackToDefaultAssistant('http://127.0.0.1:19391', unauthorized), false)
  assert.equal(assistantFallbackBase(LOOPBACK_LOCATION), LOOPBACK_ASSISTANT_PROXY_PATH)
  assert.equal(assistantFallbackBase(PUBLIC_LOCATION), 'http://127.0.0.1:8090')
  const custom = memoryStorage({
    [ASSISTANT_LOCAL_ENTRY_KEY]: 'http://localhost:19391',
  })
  assert.equal(resolveAssistantRequestBase(undefined, LOOPBACK_LOCATION, custom), 'http://localhost:19391')
  assert.equal(
    resolveAssistantRequestBase('http://127.0.0.1:8090', LOOPBACK_LOCATION, custom),
    LOOPBACK_ASSISTANT_PROXY_PATH,
  )
})

test('回环页面默认走同源 /__tracebot，公网页面仍保留本机入口提示边界', () => {
  const empty = memoryStorage()
  for (const hostname of ['127.0.0.1', 'localhost', '[::1]']) {
    const location = { protocol: 'https:', hostname }
    assert.equal(isLoopbackAssistantPage(location), true)
    assert.equal(resolveAssistantApiBase(location, empty), LOOPBACK_ASSISTANT_PROXY_PATH)
  }
  assert.equal(isLoopbackAssistantPage(PUBLIC_LOCATION), false)
  assert.equal(resolveAssistantApiBase(PUBLIC_LOCATION, empty), 'http://127.0.0.1:8090')
  assert.equal(resolveAssistantRequestBase(LOOPBACK_ASSISTANT_PROXY_PATH, LOOPBACK_LOCATION, empty), '/__tracebot')
})

test('同源代理返回 HTML 或非预期 JSON 时必须判错而不能当作在线', () => {
  assert.throws(
    () => parseAssistantJsonEnvelope('text/html; charset=utf-8', '<!doctype html><html></html>'),
    /非 JSON/,
  )
  assert.throws(() => parseAssistantJsonEnvelope('application/json', 'not json'), /无效的 JSON/)
  assert.throws(() => parseAssistantJsonEnvelope('application/json', '{"status":"ok"}'), /不完整/)
  assert.throws(() => parseAssistantJsonEnvelope('application/json', 'null'), /无效的响应结构/)
  assert.deepEqual(
    parseAssistantJsonEnvelope('application/json; charset=utf-8', '{"code":"00000","data":{"ok":true}}'),
    { code: '00000', data: { ok: true } },
  )
  assert.throws(() => assertAssistantEventStream('text/html'), /非 SSE/)
  assert.doesNotThrow(() => assertAssistantEventStream('text/event-stream; charset=utf-8'))
})
