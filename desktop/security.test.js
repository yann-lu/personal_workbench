const test = require('node:test')
const assert = require('node:assert/strict')
const { trustedOrigin, isTrustedIpc } = require('./security')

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
