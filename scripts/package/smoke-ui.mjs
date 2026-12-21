const BASE = process.env.WORKBENCH_BASE_URL || 'http://127.0.0.1:19080'
const loginRes = await fetch(BASE + '/api/auth/login', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'admin', password: 'admin123' }),
})
const login = await loginRes.json()
if (login.code !== 0) throw new Error('login failed')
const token = login.data.token
const task = await createTaskSpace('wb-pkg-smoke-' + Date.now())
const page = await task.newPage()
await page.goto(BASE + '/')
await page.evaluate('localStorage.setItem("workbench.token", ' + JSON.stringify(token) + ')')
await page.goto(BASE + '/issues')
await page.waitForFunction('document.body.innerText.includes("问题")', undefined, { timeout: 20000 })
await page.goto(BASE + '/requirements')
await page.waitForFunction('document.body.innerText.includes("需求")', undefined, { timeout: 20000 })
console.log('PASS smoke_ui base=' + BASE)
await task.finish({ keep: [] })