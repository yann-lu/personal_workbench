// ego-browser acceptance: isolated localhost:5174 -> 19080, DB /tmp/wb-ui-isolated.db
const BASE = 'http://localhost:5174'
const report = []

function pass(name, detail = '') {
  report.push({ pass: true, name, detail })
  console.log('PASS', name, detail)
}
function fail(name, detail = '') {
  report.push({ pass: false, name, detail })
  console.log('FAIL', name, detail)
}

const login = await fetch(`${BASE}/api/auth/login`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ username: 'admin', password: 'admin123' }),
}).then((r) => r.json())
if (login.code !== 0) throw new Error('login failed')
const token = login.data.token

const task = await createTaskSpace(`requirements-ui-${Date.now()}`)
const page = await task.newPage()
await page.goto(`${BASE}/`)
await page.evaluate(`localStorage.setItem('workbench.token', ${JSON.stringify(token)})`)
await page.goto(`${BASE}/requirements`)
await page.waitForFunction(
  () => {
    const m = document.body.innerText.match(/共 (\d+) 条/)
    return m && Number(m[1]) >= 25
  },
  undefined,
  { timeout: 20000 },
)

const bodyText = await page.evaluate('document.body.innerText')
const totalMatch = bodyText.match(/共 (\d+) 条/)
if (bodyText.includes('需求列表') && totalMatch && Number(totalMatch[1]) >= 25) {
  pass('default_list_pagination_label', `total=${totalMatch[1]}`)
} else fail('default_list_pagination_label', 'missing list or total>=25')

if (!bodyText.includes('编辑需求') && !bodyText.includes('所属项目')) pass('no_default_create_form')
else fail('no_default_create_form', 'form visible on first screen')

if (bodyText.includes('下一页')) {
  await page.click('text=下一页')
  await page.waitForFunction(() => document.body.innerText.includes('第 2 /'), undefined, { timeout: 10000 })
  pass('pagination_next_page')
} else fail('pagination_next_page', 'no next button')

const page2Text = await page.evaluate('document.body.innerText')
if (page2Text.includes('验收需求-05') || page2Text.includes('验收需求-04')) pass('page2_has_items')
else fail('page2_has_items')

await page.fill('loc=css:input[placeholder="标题 / 下一步"]', '验收需求-25')
await page.click('loc=role:button[name="筛选"]')
await page.waitForFunction(() => document.body.innerText.includes('第 1 /'), undefined, { timeout: 10000 })
pass('filter_resets_page_one')

await page.click('text=验收需求-25')
await page.waitForFunction(() => document.body.innerText.includes('背景'), undefined, { timeout: 15000 })
const detailText = await page.evaluate('document.body.innerText')
if (detailText.includes('背景') && detailText.includes('目标') && detailText.includes('验收条件') && detailText.includes('返回列表')) {
  pass('detail_readonly_sections')
} else fail('detail_readonly_sections')

await page.click('text=返回列表')
await page.waitForFunction(() => document.body.innerText.includes('需求列表'), undefined, { timeout: 10000 })

await page.click('loc=role:button[name="新增需求"]')
await page.waitForFunction(() => document.body.innerText.includes('选择项目'), undefined, { timeout: 5000 })
const createText = await page.evaluate('document.body.innerText')
if (createText.includes('选择项目') && createText.includes('保存') && createText.includes('取消')) {
  pass('explicit_create_form')
} else fail('explicit_create_form', createText.slice(0, 200))

await page.click('loc=css:section.rounded-xl button.text-sm')
const afterCancel = await page.evaluate('document.body.innerText')
if (afterCancel.includes('需求列表')) pass('cancel_returns_list')
else fail('cancel_returns_list')

await page.click('loc=role:button[name="新增需求"]')
await page.fill('loc=css:input[aria-label="标题"]', '浏览器验收新建')
await page.fill('loc=css:textarea[aria-label="背景"]', '背')
await page.fill('loc=css:textarea[aria-label="目标"]', '目')
await page.fill('loc=css:textarea[aria-label="验收条件"]', '验')
await page.selectOption('loc=css:select[aria-label="所属项目"]', { label: 'UI验收项目' })
await page.click('text=保存')
await page.waitForFunction(() => document.body.innerText.includes('浏览器验收新建'), undefined, { timeout: 15000 })
pass('create_save_to_detail')

await page.click('text=编辑')
await page.fill('loc=css:input[aria-label="标题"]', '浏览器验收已编辑')
await page.click('text=保存')
await page.waitForFunction(() => document.body.innerText.includes('浏览器验收已编辑'), undefined, {
  timeout: 10000,
})
pass('detail_edit_save')

console.log(JSON.stringify({ report, failCount: report.filter((r) => !r.pass).length }, null, 2))
await task.finish({ keep: [] })
if (report.some((r) => !r.pass)) process.exit(1)