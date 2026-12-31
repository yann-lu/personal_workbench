import test from 'node:test'
import assert from 'node:assert/strict'
import { parseTraceBotEntry } from '../src/shared/lib/tracebot-entry.ts'

test('TraceBot 接受显式本机回环 HTTP/HTTPS 和公开 HTTPS', () => {
  const cases = [
    ['http://localhost', 'local', 'http://localhost/'],
    ['http://localhost:8777/chat', 'local', 'http://localhost:8777/chat'],
    ['https://localhost:8443/workspace?tab=recent', 'local', 'https://localhost:8443/workspace?tab=recent'],
    ['http://127.0.0.1:8777/', 'local', 'http://127.0.0.1:8777/'],
    ['https://127.0.0.1:8443/path', 'local', 'https://127.0.0.1:8443/path'],
    ['http://[::1]:8777/trace', 'local', 'http://[::1]:8777/trace'],
    ['https://[::1]/workspace', 'local', 'https://[::1]/workspace'],
    ['https://tracebot.example.test/workspace', 'server', 'https://tracebot.example.test/workspace'],
    ['  https://tracebot.example.test  ', 'server', 'https://tracebot.example.test/'],
  ]
  for (const [input, scope, url] of cases) {
    assert.deepEqual(parseTraceBotEntry(input), { url, scope })
  }
})

test('TraceBot 拒绝非回环 HTTP、仿冒域名、凭据和危险协议', () => {
  const invalid = [
    '',
    'http://tracebot.example.test',
    'http://localhost.example.test',
    'http://127.0.0.1.example.test',
    'http://evil-localhost.test',
    'http://localhost.evil.test:8080/path',
    'http://127.0.0.1.evil.test/path',
    'http://localhost@evil.test',
    'http://user:secret@localhost:8777',
    'https://user:secret@tracebot.example.test',
    'https://localhost:8443@evil.test',
    'http://localhost\\@evil.test',
    'http://localhost./path',
    'http://127.000.0.1/path',
    'http://127.1/path',
    'http://2130706433/path',
    'http://0x7f000001/path',
    'http://[0:0:0:0:0:0:0:1]/path',
    'http://[::ffff:127.0.0.1]/path',
    'http://localhost:0/path',
    'http://localhost:99999/path',
    'ftp://localhost/path',
    'file:///tmp/tracebot',
    'javascript:alert(1)',
    'data:text/html,hello',
    'http://localhost:8777/white space',
    `https://tracebot.example.test/${'a'.repeat(512)}`,
  ]
  for (const input of invalid) {
    assert.equal(parseTraceBotEntry(input), null, input)
  }
})
