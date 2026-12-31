const crypto = require('node:crypto')
const fs = require('node:fs')
const https = require('node:https')
const path = require('node:path')
const { spawnSync } = require('node:child_process')

const MAX_PROXY_BODY = 32 * 1024 * 1024
const LOCAL_HOST = '127.0.0.1'
const REQUEST_HEADERS = new Set([
  'accept',
  'authorization',
  'cache-control',
  'content-length',
  'content-type',
  'if-modified-since',
  'if-none-match',
  'range',
])
const RESPONSE_HEADERS = new Set([
  'cache-control',
  'content-disposition',
  'content-type',
  'etag',
  'last-modified',
  'x-total-count',
])
const MIME_TYPES = {
  '.css': 'text/css; charset=utf-8',
  '.gif': 'image/gif',
  '.html': 'text/html; charset=utf-8',
  '.ico': 'image/x-icon',
  '.jpeg': 'image/jpeg',
  '.jpg': 'image/jpeg',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.txt': 'text/plain; charset=utf-8',
  '.webp': 'image/webp',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
}

function isValidCertificate(cert, key, now = Date.now()) {
  try {
    const parsed = new crypto.X509Certificate(cert)
    parsed.checkPrivateKey(crypto.createPrivateKey(key))
    if (!/IP Address:127\.0\.0\.1(?:,|$|\s)/.test(parsed.subjectAltName || '')) return false
    const from = Date.parse(parsed.validFrom)
    const to = Date.parse(parsed.validTo)
    return Number.isFinite(from) && Number.isFinite(to) && from <= now && to > now + 30 * 86400000
  } catch {
    return false
  }
}

function ensureLocalCertificate(directory) {
  fs.mkdirSync(directory, { recursive: true, mode: 0o700 })
  const keyPath = path.join(directory, 'local-ui-key.pem')
  const certPath = path.join(directory, 'local-ui-cert.pem')
  let cert = ''
  let key = ''
  try {
    cert = fs.readFileSync(certPath, 'utf8')
    key = fs.readFileSync(keyPath, 'utf8')
  } catch {
    cert = ''
    key = ''
  }
  if (!isValidCertificate(cert, key)) {
    const result = spawnSync('/usr/bin/openssl', [
      'req',
      '-x509',
      '-newkey',
      'rsa:2048',
      '-nodes',
      '-sha256',
      '-days',
      '3650',
      '-subj',
      '/CN=127.0.0.1',
      '-addext',
      'subjectAltName=IP:127.0.0.1,DNS:localhost',
      '-keyout',
      keyPath,
      '-out',
      certPath,
    ], { stdio: 'ignore' })
    if (result.status !== 0) {
      throw new Error('无法生成本机工作台页面证书')
    }
    cert = fs.readFileSync(certPath, 'utf8')
    key = fs.readFileSync(keyPath, 'utf8')
  }
  fs.chmodSync(keyPath, 0o600)
  fs.chmodSync(certPath, 0o644)
  const parsed = new crypto.X509Certificate(cert)
  const electronFingerprint = `sha256/${crypto.createHash('sha256').update(parsed.raw).digest('base64')}`
  return { key, cert, fingerprint: parsed.fingerprint256, electronFingerprint }
}

function parseLocalRequest(rawUrl) {
  if (typeof rawUrl !== 'string' || !rawUrl.startsWith('/') || rawUrl.startsWith('//')
      || /[\\\u0000-\u001f\u007f]/.test(rawUrl)) {
    return null
  }
  try {
    const url = new URL(rawUrl, 'https://local.invalid')
    if (url.origin !== 'https://local.invalid') return null
    return url
  } catch {
    return null
  }
}

function isProxyPath(pathname) {
  return pathname.startsWith('/api/') || pathname.startsWith('/uploads/')
}

function buildUpstreamUrl(upstreamOrigin, rawUrl) {
  const parsed = parseLocalRequest(rawUrl)
  if (!parsed || !isProxyPath(parsed.pathname)) return null
  try {
    const upstream = new URL(upstreamOrigin)
    if (upstream.protocol !== 'https:' || upstream.origin !== upstreamOrigin
        || upstream.username || upstream.password) return null
    return new URL(`${parsed.pathname}${parsed.search}`, upstream.origin).href
  } catch {
    return null
  }
}

function resolveStaticFile(rendererRoot, rawUrl) {
  const parsed = parseLocalRequest(rawUrl)
  if (!parsed) return null
  let decoded
  try {
    decoded = decodeURIComponent(parsed.pathname)
  } catch {
    return null
  }
  if (!decoded || /[\\\u0000-\u001f\u007f]/.test(decoded) || decoded.split('/').includes('..')) return null
  const normalized = path.posix.normalize(`/${decoded}`).replace(/^\/+/, '')
  if (normalized === '.' || normalized.startsWith('..')) return null
  const root = path.resolve(rendererRoot)
  const candidate = path.resolve(root, normalized)
  if (candidate !== root && !candidate.startsWith(`${root}${path.sep}`)) return null
  try {
    if (fs.statSync(candidate).isFile()) return candidate
  } catch {
    // 路由回退仅在请求路径没有文件扩展名时使用 index.html。
  }
  if (path.posix.extname(parsed.pathname)) return null
  const indexFile = path.join(root, 'index.html')
  try {
    return fs.statSync(indexFile).isFile() ? indexFile : null
  } catch {
    return null
  }
}

function filterRequestHeaders(headers) {
  const result = {}
  for (const [key, value] of Object.entries(headers || {})) {
    if (REQUEST_HEADERS.has(key.toLowerCase()) && value !== undefined) result[key] = value
  }
  return result
}

function filterResponseHeaders(headers) {
  const result = {}
  if (headers && typeof headers.forEach === 'function') {
    headers.forEach((value, key) => {
      if (RESPONSE_HEADERS.has(key.toLowerCase())) result[key] = value
    })
  }
  return result
}

function writeResponse(res, status, headers, body) {
  res.writeHead(status, headers)
  res.end(body)
}

function writeJsonError(res, status, message) {
  const body = Buffer.from(JSON.stringify({ code: status, message }))
  writeResponse(res, status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': body.length,
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
  }, body)
}

async function readRequestBody(req) {
  const chunks = []
  let size = 0
  for await (const chunk of req) {
    size += chunk.length
    if (size > MAX_PROXY_BODY) {
      const error = new Error('request body too large')
      error.code = 'BODY_TOO_LARGE'
      throw error
    }
    chunks.push(chunk)
  }
  return Buffer.concat(chunks)
}

function createLocalUiServer({ rendererRoot, certificateDirectory, upstreamOrigin, fetchImpl, port = 0 }) {
  if (typeof fetchImpl !== 'function') throw new Error('fetchImpl 必须可调用')
  const root = path.resolve(rendererRoot)
  if (typeof certificateDirectory !== 'string' || !certificateDirectory) {
    throw new Error('certificateDirectory 不能为空')
  }
  const certificate = ensureLocalCertificate(path.resolve(certificateDirectory))
  let localOrigin = ''
  let expectedHost = ''

  const server = https.createServer({ key: certificate.key, cert: certificate.cert }, async (req, res) => {
    if (!expectedHost || req.headers.host !== expectedHost) {
      writeJsonError(res, 403, '仅允许本机工作台页面访问')
      return
    }
    const originHeader = req.headers.origin
    if (originHeader && originHeader !== localOrigin) {
      writeJsonError(res, 403, '仅允许本机工作台页面访问')
      return
    }
    if (req.headers['sec-fetch-site'] === 'cross-site') {
      writeJsonError(res, 403, '仅允许本机工作台页面访问')
      return
    }
    const parsed = parseLocalRequest(req.url)
    if (!parsed) {
      writeJsonError(res, 400, '请求路径无效')
      return
    }

    if (isProxyPath(parsed.pathname)) {
      const target = buildUpstreamUrl(upstreamOrigin, req.url)
      if (!target) {
        writeJsonError(res, 502, '未配置有效的云端 HTTPS 来源')
        return
      }
      let body
      try {
        body = req.method === 'GET' || req.method === 'HEAD' ? undefined : await readRequestBody(req)
      } catch (error) {
        if (error.code === 'BODY_TOO_LARGE') {
          writeJsonError(res, 413, '请求内容过大')
        } else {
          writeJsonError(res, 400, '请求内容读取失败')
        }
        return
      }
      try {
        const init = {
          method: req.method,
          headers: filterRequestHeaders(req.headers),
          redirect: 'manual',
          cache: 'no-store',
        }
        if (body) init.body = body
        const upstream = await fetchImpl(target, init)
        if (upstream.status >= 300 && upstream.status < 400) {
          writeJsonError(res, 502, '云端接口返回了未授权的重定向')
          return
        }
        const headers = filterResponseHeaders(upstream.headers)
        headers['Cache-Control'] = headers['Cache-Control'] || 'no-store'
        headers['X-Content-Type-Options'] = 'nosniff'
        const responseBody = req.method === 'HEAD' ? null : Buffer.from(await upstream.arrayBuffer())
        if (responseBody) headers['Content-Length'] = responseBody.length
        res.writeHead(upstream.status, headers)
        res.end(responseBody)
      } catch {
        writeJsonError(res, 502, '云端工作台暂时不可用')
      }
      return
    }

    if (req.method !== 'GET' && req.method !== 'HEAD') {
      writeJsonError(res, 405, '本地静态页面仅支持只读请求')
      return
    }
    const file = resolveStaticFile(root, req.url)
    if (!file) {
      writeJsonError(res, 404, '页面资源不存在')
      return
    }
    try {
      const stat = fs.statSync(file)
      const contentType = MIME_TYPES[path.extname(file).toLowerCase()] || 'application/octet-stream'
      const immutable = file.startsWith(path.join(root, 'assets') + path.sep)
      const headers = {
        'Content-Type': contentType,
        'Content-Length': stat.size,
        'Cache-Control': immutable ? 'public, max-age=31536000, immutable' : 'no-cache',
        'X-Content-Type-Options': 'nosniff',
      }
      res.writeHead(200, headers)
      if (req.method === 'HEAD') res.end()
      else fs.createReadStream(file).pipe(res)
    } catch {
      writeJsonError(res, 404, '页面资源不存在')
    }
  })

  return new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(port, LOCAL_HOST, () => {
      server.off('error', reject)
      const port = server.address().port
      expectedHost = `${LOCAL_HOST}:${port}`
      localOrigin = `https://${expectedHost}`
      resolve({
        server,
        origin: localOrigin,
        fingerprint: certificate.fingerprint,
        electronFingerprint: certificate.electronFingerprint,
        close: () => new Promise((done) => server.close(() => done())),
      })
    })
  })
}

module.exports = {
  MAX_PROXY_BODY,
  buildUpstreamUrl,
  createLocalUiServer,
  ensureLocalCertificate,
  filterRequestHeaders,
  filterResponseHeaders,
  isProxyPath,
  isValidCertificate,
  parseLocalRequest,
  resolveStaticFile,
}
