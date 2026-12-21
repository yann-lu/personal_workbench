// Desktop acceptance helper: create temp note under authorized root via HTTP shell can't do bridge.
// Run inside Electron via ego-browser only when bridge exists — fallback documents manual steps.
const OUT = '/Users/luyan/workspace/luyan_workspace/personal-workbench/dist/personal-workbench-1.0.0-macos-20261221/logs/local-notes-verify'
await (await import('node:fs/promises')).mkdir(OUT, { recursive: true })
const BASE = 'https://127.0.0.1:18443'
const loginRes = await fetch(BASE + '/api/auth/login', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'admin', password: 'admin123' }),
})
const login = await loginRes.json()
if (login.code !== 0) throw new Error('login failed')
const token = login.data.token
const task = await createTaskSpace('local-notes-ui-' + Date.now())
const page = await task.newPage()
await page.goto(BASE + '/login')
await page.evaluate((t) => localStorage.setItem('workbench.token', t), token)
await page.goto(BASE + '/local-library')
await page.waitForLoadState('networkidle', { timeout: 25000 }).catch(() => {})
await page.waitForTimeout(1500)
await page.screenshot({ path: OUT + '/local-library-loaded.png', fullPage: false })
const text = await page.evaluate(() => document.body.innerText)
const hasBridge = !text.includes('请在桌面端打开本地笔记')
console.log(JSON.stringify({ hasBridge, snippet: text.slice(0, 400) }))
await task.finish({ keep: [] })