const BASE = 'http://127.0.0.1:19080'
const OUT = '/Users/luyan/workspace/luyan_workspace/personal-workbench/dist/personal-workbench-1.0.0-macos-20261221/logs/verify-screenshots'
await (await import('node:fs/promises')).mkdir(OUT, { recursive: true })

const loginRes = await fetch(BASE + '/api/auth/login', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'admin', password: 'admin123' }),
})
const login = await loginRes.json()
if (login.code !== 0) throw new Error('login failed')
const token = login.data.token

const routes = [
  { path: '/', name: 'home', wait: '工作台' },
  { path: '/issues', name: 'issues', wait: '问题' },
  { path: '/requirements', name: 'requirements', wait: '需求' },
  { path: '/resources', name: 'resources', wait: '资源' },
  { path: '/local-library', name: 'local-library', wait: '本地' },
  { path: '/settings', name: 'settings', wait: '设置' },
  { path: '/capabilities', name: 'capabilities', wait: '能力' },
  { path: '/search', name: 'search', wait: '搜索' },
]

const task = await createTaskSpace('wb-ui-merge-verify-' + Date.now())
const page = await task.newPage()
await page.goto(BASE + '/login')
await page.evaluate((t) => localStorage.setItem('workbench.token', t), token)

for (const r of routes) {
  await page.goto(BASE + r.path)
  await page.waitForFunction(
    'document.body && document.body.innerText.includes(' + JSON.stringify(r.wait) + ')',
    undefined,
    { timeout: 25000 },
  )
  await page.screenshot({ path: OUT + '/http-' + r.name + '.png', fullPage: false })
}

await page.goto(BASE + '/issues')
await page.waitForFunction('document.body.innerText.includes("问题")', undefined, { timeout: 20000 })
try {
  await page.click('css=button:has-text("2")')
  await page.waitForTimeout(1000)
  await page.screenshot({ path: OUT + '/http-issues-page2.png', fullPage: false })
} catch {
  console.log('issues page2: skipped')
}

console.log('PASS verify_merge_ui')
await task.finish({ keep: [] })