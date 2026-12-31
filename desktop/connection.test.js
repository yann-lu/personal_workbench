const test = require('node:test')
const assert = require('node:assert/strict')
const { isRetryableLoad, statusPageHtml } = require('./connection')

test('仅主框架网络错误与 5xx 触发重试页', () => {
  assert.equal(isRetryableLoad(-106, 0), true)
  assert.equal(isRetryableLoad(-3, 0), false)
  assert.equal(isRetryableLoad(0, 502), true)
  assert.equal(isRetryableLoad(0, 504), true)
  assert.equal(isRetryableLoad(0, 200), false)
  assert.equal(isRetryableLoad(0, 404), false)
})

test('重试页展示来源并转义特殊字符', () => {
  const html = statusPageHtml('https://127.0.0.1:18443/')
  assert.match(html, /正在连接工作台/)
  assert.match(html, /https:\/\/127\.0\.0\.1:18443\//)
  assert.ok(!statusPageHtml('<script>').includes('<script>'))
})
