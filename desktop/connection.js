function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, (ch) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  })[ch])
}

function isRetryableLoad(errorCode, httpResponseCode) {
  if (typeof errorCode === 'number' && errorCode !== 0 && errorCode !== -3) return true
  return typeof httpResponseCode === 'number' && httpResponseCode >= 500
}

function statusPageHtml(origin) {
  const safeOrigin = escapeHtml(origin)
  return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<title>Personal Workbench · 正在连接</title>
<style>
  html, body { height: 100%; margin: 0; }
  body { display: flex; align-items: center; justify-content: center; background: #f4f7f9; color: #142c38;
    font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Helvetica Neue", sans-serif; }
  .card { max-width: 520px; padding: 32px 36px; border-radius: 14px; background: #fff;
    box-shadow: 0 12px 40px rgba(20, 44, 56, 0.12); }
  h1 { margin: 0 0 12px; font-size: 20px; }
  p { margin: 8px 0; font-size: 14px; line-height: 1.7; color: #48606c; }
  .origin { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 13px; color: #007b70;
    word-break: break-all; }
  .spinner { width: 28px; height: 28px; margin-bottom: 16px; border: 3px solid #d9e4e8;
    border-top-color: #007b70; border-radius: 50%; animation: spin 1s linear infinite; }
  @keyframes spin { to { transform: rotate(360deg); } }
</style>
</head>
<body>
  <div class="card">
    <div class="spinner"></div>
    <h1>正在连接工作台</h1>
    <p>本机入口暂时不可用（SSH 隧道或网络可能已中断），正在自动重试，恢复后会自动进入。</p>
    <p class="origin">${safeOrigin}</p>
    <p>无需手动刷新。若长时间未恢复，请检查网络连接，或运行安装包里的 <code>bin/start-desktop.sh</code>。</p>
  </div>
</body>
</html>`
}

module.exports = { isRetryableLoad, statusPageHtml }
