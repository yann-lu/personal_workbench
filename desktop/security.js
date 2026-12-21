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

module.exports = { trustedOrigin, isTrustedIpc }
