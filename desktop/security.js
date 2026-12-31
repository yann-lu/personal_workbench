function trustedOrigin(config) {
  try {
    const url = new URL(config.cloudUrl)
    const origin = new URL(config.trustedOrigin)
    if (url.protocol !== 'https:' || origin.protocol !== 'https:' || url.origin !== origin.origin
        || origin.pathname !== '/' || origin.search || origin.hash || url.username || url.password) {
      return null
    }
    return origin.origin
  } catch {
    return null
  }
}

function isTrustedIpc(event, window, origin) {
  try {
    return Boolean(origin && window && event.sender === window.webContents
      && event.senderFrame === window.webContents.mainFrame
      && new URL(event.senderFrame.url).origin === origin)
  } catch {
    return false
  }
}

const LOOPBACK_HTTP_AUTHORITY = /^(?:localhost|127\.0\.0\.1|\[::1\])(?::[1-9]\d{0,4})?$/i

function isAllowedExternalUrl(value) {
  if (typeof value !== 'string') return false
  const raw = value.trim()
  if (raw !== value || !raw || /[\s\u0000-\u001f\u007f\\]/.test(raw)) return false
  try {
    const url = new URL(raw)
    if (url.username || url.password) return false
    if (url.protocol === 'https:') return true
    if (url.protocol !== 'http:') return false
    const authority = /^http:\/\/([^/?#]*)(?:[/?#]|$)/i.exec(raw)?.[1] ?? ''
    return !authority.includes('@') && LOOPBACK_HTTP_AUTHORITY.test(authority)
  } catch {
    return false
  }
}

module.exports = { trustedOrigin, isTrustedIpc, isAllowedExternalUrl }
