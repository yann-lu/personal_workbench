const assert = require('node:assert/strict')
const crypto = require('node:crypto')
const fs = require('node:fs')
const https = require('node:https')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')
const {
  buildUpstreamUrl,
  createLocalUiServer,
  ensureLocalCertificate,
  filterRequestHeaders,
  filterResponseHeaders,
  isValidCertificate,
  resolveStaticFile,
} = require('./v2-local-server')

function requestLocal(origin, pathname, options = {}) {
  const body = options.body === undefined ? null : Buffer.from(options.body)
  return new Promise((resolve, reject) => {
    const req = https.request(new URL(pathname, origin), {
      method: options.method || 'GET',
      headers: options.headers || {},
      rejectUnauthorized: false,
      agent: false,
    }, (res) => {
      const chunks = []
      res.on('data', (chunk) => chunks.push(chunk))
      res.on('end', () => resolve({
        status: res.statusCode,
        headers: res.headers,
        body: Buffer.concat(chunks).toString('utf8'),
      }))
    })
    req.on('error', reject)
    if (body) req.write(body)
    req.end()
  })
}

test('static resolver only serves bundled files and SPA routes', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'pwb-v2-static-'))
  try {
    fs.mkdirSync(path.join(root, 'assets'))
    fs.writeFileSync(path.join(root, 'index.html'), '<div id="app"></div>')
    fs.writeFileSync(path.join(root, 'assets', 'app.js'), 'console.log(1)')
    fs.writeFileSync(path.join(path.dirname(root), 'secret.txt'), 'not-for-renderer')
    assert.equal(resolveStaticFile(root, '/'), path.join(root, 'index.html'))
    assert.equal(resolveStaticFile(root, '/learning?track=1'), path.join(root, 'index.html'))
    assert.equal(resolveStaticFile(root, '/assets/app.js'), path.join(root, 'assets', 'app.js'))
    assert.equal(resolveStaticFile(root, '/assets/missing.js'), null)
    assert.equal(resolveStaticFile(root, '/../secret.txt'), null)
    assert.equal(resolveStaticFile(root, '/%2e%2e/secret.txt'), null)
    assert.equal(resolveStaticFile(root, '//example.com/x'), null)
  } finally {
    fs.rmSync(root, { recursive: true, force: true })
  }
})

test('proxy URL and headers stay on the configured upstream origin and never forward cookies or referer', () => {
  const upstream = 'https://127.0.0.1:18443'
  assert.equal(buildUpstreamUrl(upstream, '/api/projects?archived=false'),
    'https://127.0.0.1:18443/api/projects?archived=false')
  assert.equal(buildUpstreamUrl(upstream, '/uploads/2026/01/a.png'), 'https://127.0.0.1:18443/uploads/2026/01/a.png')
  assert.equal(buildUpstreamUrl(upstream, '/'), null)
  assert.equal(buildUpstreamUrl(upstream, 'https://evil.example/api/projects'), null)
  assert.equal(buildUpstreamUrl('http://127.0.0.1:18443', '/api/projects'), null)
  assert.deepEqual(filterRequestHeaders({
    Authorization: 'Bearer test-only',
    Cookie: 'secret=1',
    Referer: 'https://127.0.0.1:19443/issues/1',
    Origin: 'https://127.0.0.1:19443',
    'Content-Type': 'application/json',
    'X-Forwarded-Host': 'evil.example',
  }), {
    Authorization: 'Bearer test-only',
    'Content-Type': 'application/json',
  })
  const responseHeaders = filterResponseHeaders(new Headers({
    'Content-Type': 'application/json',
    'Set-Cookie': 'secret=1',
    Location: 'https://evil.example/',
  }))
  assert.deepEqual(responseHeaders, { 'content-type': 'application/json' })
})

test('local HTTPS server serves V2 static files and proxies only API paths', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pwb-v2-server-'))
  const renderer = path.join(dir, 'renderer')
  fs.mkdirSync(path.join(renderer, 'assets'), { recursive: true })
  fs.writeFileSync(path.join(renderer, 'index.html'), '<title>V2</title>')
  fs.writeFileSync(path.join(renderer, 'assets', 'v2.js'), 'window.v2=1')
  let upstreamUrl = ''
  let upstreamInit = null
  const instance = await createLocalUiServer({
    rendererRoot: renderer,
    certificateDirectory: path.join(dir, 'tls'),
    upstreamOrigin: 'https://127.0.0.1:18443',
    fetchImpl: async (url, init) => {
      upstreamUrl = url
      upstreamInit = init
      return new Response('{"code":0,"data":{"ok":true}}', {
        status: 200,
        headers: {
          'Content-Type': 'application/json',
          'Set-Cookie': 'secret=1',
        },
      })
    },
  })
  try {
    assert.match(instance.origin, /^https:\/\/127\.0\.0\.1:\d+$/)
    assert.equal(isValidCertificate(
      fs.readFileSync(path.join(dir, 'tls', 'local-ui-cert.pem'), 'utf8'),
      fs.readFileSync(path.join(dir, 'tls', 'local-ui-key.pem'), 'utf8'),
    ), true)
    assert.equal((fs.statSync(path.join(dir, 'tls', 'local-ui-key.pem')).mode & 0o777), 0o600)

    const page = await requestLocal(instance.origin, '/learning')
    assert.equal(page.status, 200)
    assert.match(page.body, /<title>V2<\/title>/)
    assert.equal((await requestLocal(instance.origin, '/assets/v2.js')).body, 'window.v2=1')
    assert.equal((await requestLocal(instance.origin, '/assets/missing.js')).status, 404)
    assert.equal((await requestLocal(instance.origin, '/..%2fsecret')).status, 404)
    assert.equal((await requestLocal(instance.origin, '/favicon.ico', { method: 'POST' })).status, 405)

    const proxied = await requestLocal(instance.origin, '/api/projects?size=7', {
      method: 'PUT',
      headers: {
        Authorization: 'Bearer test-only',
        'Content-Type': 'application/json',
        Origin: instance.origin,
        Referer: instance.origin + '/work',
        Cookie: 'secret=1',
      },
      body: '{"name":"sample"}',
    })
    assert.equal(proxied.status, 200)
    assert.match(proxied.body, /"ok":true/)
    assert.equal(proxied.headers['set-cookie'], undefined)
    assert.equal(upstreamUrl, 'https://127.0.0.1:18443/api/projects?size=7')
    assert.equal(upstreamInit.method, 'PUT')
    assert.equal(upstreamInit.redirect, 'manual')
    assert.equal(upstreamInit.headers.Referer, undefined)
    assert.equal(upstreamInit.headers.Cookie, undefined)
    assert.equal(upstreamInit.headers.Origin, undefined)
    assert.equal(upstreamInit.headers.authorization, 'Bearer test-only')
    assert.equal(upstreamInit.body.toString(), '{"name":"sample"}')

    const externalOrigin = await requestLocal(instance.origin, '/api/projects', {
      headers: { Origin: 'https://evil.example' },
    })
    assert.equal(externalOrigin.status, 403)
  } finally {
    await instance.close()
    fs.rmSync(dir, { recursive: true, force: true })
  }
})

test('local certificate is isolated, reusable, and replaced if damaged', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pwb-v2-cert-'))
  try {
    const first = ensureLocalCertificate(dir)
    const second = ensureLocalCertificate(dir)
    assert.equal(first.fingerprint, second.fingerprint)
    assert.match(new crypto.X509Certificate(second.cert).subjectAltName, /IP Address:127\.0\.0\.1/)
    fs.writeFileSync(path.join(dir, 'local-ui-key.pem'), 'damaged')
    const repaired = ensureLocalCertificate(dir)
    assert.notEqual(first.fingerprint, repaired.fingerprint)
    assert.equal(isValidCertificate(repaired.cert, repaired.key), true)
  } finally {
    fs.rmSync(dir, { recursive: true, force: true })
  }
})
