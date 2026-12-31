const test = require('node:test')
const assert = require('node:assert/strict')
const { trustedOrigin, isTrustedIpc, isAllowedExternalUrl } = require('./security')

test('默认、HTTP 与不匹配来源均不开放桌面桥接', () => {
  assert.equal(trustedOrigin({ cloudUrl: '', trustedOrigin: '' }), null)
  assert.equal(trustedOrigin({ cloudUrl: 'http://example.com', trustedOrigin: 'http://example.com' }), null)
  assert.equal(trustedOrigin({ cloudUrl: 'https://a.example/', trustedOrigin: 'https://b.example/' }), null)
  assert.equal(trustedOrigin({ cloudUrl: 'https://a.example/', trustedOrigin: 'https://a.example/path' }), null)
  assert.equal(trustedOrigin({ cloudUrl: 'https://a.example/', trustedOrigin: 'https://a.example/' }),
    'https://a.example')
})

test('仅固定来源的主页面可调用 IPC', () => {
  const mainFrame = { url: 'https://a.example/requirements' }
  const window = { webContents: { mainFrame } }
  const event = { sender: window.webContents, senderFrame: mainFrame }
  assert.equal(isTrustedIpc(event, window, 'https://a.example'), true)
  assert.equal(isTrustedIpc({ ...event, senderFrame: { url: mainFrame.url } }, window,
    'https://a.example'), false)
  mainFrame.url = 'https://b.example/'
  assert.equal(isTrustedIpc(event, window, 'https://a.example'), false)
})

test('桌面外链保留 HTTPS 并仅增加显式本机回环 HTTP', () => {
  for (const url of [
    'https://tracebot.example.test/workspace',
    'http://localhost:8777/chat',
    'https://localhost:8443/workspace',
    'http://127.0.0.1:8777/path',
    'https://127.0.0.1:8443/path',
    'http://[::1]:8777/trace',
    'https://[::1]/workspace',
  ]) {
    assert.equal(isAllowedExternalUrl(url), true, url)
  }
})

test('桌面外链拒绝非回环 HTTP、仿冒地址、凭据和危险协议', () => {
  for (const url of [
    '',
    'http://tracebot.example.test',
    'http://localhost.example.test',
    'http://127.0.0.1.example.test',
    'http://localhost@evil.test',
    'http://user:secret@localhost:8777',
    'https://user:secret@tracebot.example.test',
    'http://localhost\\@evil.test',
    'http://0x7f000001:8777',
    'http://127.1:8777',
    'http://[0:0:0:0:0:0:0:1]:8777',
    'http://localhost:0',
    'http://localhost:99999',
    'ftp://localhost/path',
    'file:///tmp/tracebot',
    'javascript:alert(1)',
    'data:text/html,hello',
    'http://localhost:8777/white space',
  ]) {
    assert.equal(isAllowedExternalUrl(url), false, url)
  }
})
