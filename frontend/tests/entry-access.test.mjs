import test from 'node:test'
import assert from 'node:assert/strict'
import {
  PUBLIC_HTTP_ASSISTANT_NOTICE,
  isPublicHttpOrigin,
} from '../src/features/assistant/entry-access.ts'

test('公网 HTTP 入口识别且引导受信 HTTPS 本机入口', () => {
  assert.equal(isPublicHttpOrigin({ protocol: 'http:', hostname: '101.34.207.232' }), true)
  assert.equal(isPublicHttpOrigin({ protocol: 'http:', hostname: 'workbench.example.test' }), true)
  assert.match(PUBLIC_HTTP_ASSISTANT_NOTICE, /https:\/\/127\.0\.0\.1:18443\/assistant/)
  assert.equal(PUBLIC_HTTP_ASSISTANT_NOTICE.includes('8090'), false)
})

test('本机与 HTTPS 入口不误判为公网 HTTP', () => {
  for (const origin of [
    { protocol: 'https:', hostname: '127.0.0.1' },
    { protocol: 'http:', hostname: '127.0.0.1' },
    { protocol: 'http:', hostname: 'localhost' },
    { protocol: 'http:', hostname: '[::1]' },
    { protocol: 'https:', hostname: 'workbench.example.test' },
  ]) {
    assert.equal(isPublicHttpOrigin(origin), false)
  }
  assert.equal(isPublicHttpOrigin(null), false)
})
