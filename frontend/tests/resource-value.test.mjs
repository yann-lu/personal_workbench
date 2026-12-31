import test from 'node:test'
import assert from 'node:assert/strict'
import { isHttpLink, isSensitiveResource, maskResourceValue } from '../src/shared/lib/resource-value.ts'

test('isHttpLink accepts http/https links and rejects other text', () => {
  assert.equal(isHttpLink('https://example.com/docs'), true)
  assert.equal(isHttpLink('  http://127.0.0.1:8080/tool '), true)
  assert.equal(isHttpLink('apifox-token-value'), false)
  assert.equal(isHttpLink('Bearer sample-token'), false)
  assert.equal(isHttpLink('ftp://example.com/file'), false)
  assert.equal(isHttpLink('javascript:alert(1)'), false)
  assert.equal(isHttpLink('file:///tmp/secret'), false)
  assert.equal(isHttpLink(''), false)
})

test('isSensitiveResource masks tokens by metadata, prefix or opaque value', () => {
  assert.equal(isSensitiveResource({ name: 'apifox访问令牌', url: 'sample-token-value' }), true)
  assert.equal(isSensitiveResource({ name: '发布命令', url: 'npm run build' }), false)
  assert.equal(isSensitiveResource({ name: '接口凭证', url: 'opaque' }), true)
  assert.equal(isSensitiveResource({ name: '普通文本', url: 'Bearer abc123' }), true)
  assert.equal(isSensitiveResource({ name: '普通文本', url: 'a1b2c3d4e5f6g7h8i9j0k1l2m3n4o5p6' }), true)
  assert.equal(isSensitiveResource({ name: '接口令牌', url: 'https://example.com/token' }), false)
})

test('maskResourceValue hides the full value', () => {
  const masked = maskResourceValue('sample-token-value')
  assert.notEqual(masked, 'sample-token-value')
  assert.equal(masked.includes('sample'), false)
  assert.ok(masked.length >= 8 && masked.length <= 24)
})
