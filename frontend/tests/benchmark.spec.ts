import { test, expect } from '@playwright/test'

test('benchmark is explicit and challenge selection does not submit SQL work', async ({ page }) => {
  let compareRequests = 0
  page.on('request', (request) => {
    if (request.method() === 'POST' && request.url().includes('/api/challenges/') && request.url().endsWith('/compare')) {
      compareRequests += 1
    }
  })

  await page.goto('/')
  await expect(page.getByRole('navigation', { name: 'Query challenges' }).getByRole('button').first()).toBeVisible()
  await page.waitForTimeout(500)
  expect(compareRequests).toBe(0)

  await page.getByRole('navigation', { name: 'Query challenges' }).getByRole('button').nth(1).click()
  await page.waitForTimeout(200)
  expect(compareRequests).toBe(0)

  const responsePromise = page.waitForResponse((response) =>
    response.request().method() === 'POST' && response.url().endsWith('/compare'))
  await page.getByRole('button', { name: 'Run comparison' }).click()
  const response = await responsePromise
  expect(response.status()).toBe(200)
  await expect(page.getByText(/Speedup:/)).toBeVisible()
  await expect(page.getByRole("region", { name: "Index advisor" })).toBeVisible()
  const baseline = page.getByRole("region", { name: "BASELINE plan" })
  const operation = baseline.getByRole("button").last()
  await operation.click()
  await expect(operation).toHaveAttribute("aria-pressed", "true")
  await expect(baseline.getByText(/Rows and times per loop/)).toBeVisible()
  await expect(page.getByRole("region", { name: "INDEX ADDED plan" })).toBeVisible()
  await page.screenshot({ path: test.info().outputPath('queryforge-plans.png'), fullPage: true })
})

test('ignores a stale busy response after the visitor switches challenges', async ({ page }) => {
  await page.route('**/api/challenges/*/compare', async (route) => {
    await new Promise((resolve) => setTimeout(resolve, 700))
    await route.fulfill({
      status: 409,
      contentType: 'application/json',
      body: JSON.stringify({ code: 'BENCHMARK_BUSY', message: 'Another benchmark is running.' }),
    })
  })
  await page.goto('/')
  const navigation = page.getByRole('navigation', { name: 'Query challenges' })
  await expect(navigation.getByRole('button').first()).toBeVisible()
  await page.getByRole('button', { name: 'Run comparison' }).click()
  await navigation.getByRole('button').nth(1).click()
  await page.waitForTimeout(900)
  await expect(page.getByText('Benchmark unavailable')).toHaveCount(0)
  await expect(page.getByRole('heading', { name: 'Find orders needing review' })).toBeVisible()
})

test('compare alternative indexes, follow schema links and inspect scaling', async ({ page }) => {
  test.setTimeout(120000)
  await page.goto('/')
  const click = async (name: string) => page.getByRole('button', { name, exact: true }).click()
  await click('Index strategies')
  await click('Compare strategies')
  await expect(page.getByText('Fastest median').first()).toBeVisible({ timeout: 50000 })
  await click('Covering')
  await expect(page.getByRole('region', { name: 'Covering plan' })).toBeVisible()
  await expect(page.getByText('Plan changes')).toBeVisible()
  await click('Schema')
  await click('Load schema')
  await page.getByRole('button', { name: /→ customers.id/ }).first().click()
  await expect(page.getByRole('heading', { name: 'customers', exact: true })).toBeVisible()
  await click('Scaling')
  await click('Run scaling test')
  await expect(page.getByRole('img', {name: /execution times by row count/})).toBeVisible({ timeout: 50000 })
  await click('1,000 rows')
  await expect(page.getByRole('button', {name: '1,000 rows', exact: true})).toHaveAttribute('aria-pressed','true')
})

test('history detects a slowdown only after comparable runs and clears on confirmation', async ({page}) => {
  await page.goto('/')
  await expect(page.getByRole('button', { name: 'Run comparison' })).toBeVisible()
  const challenge = await page.request.get('/api/challenges/customer-orders').then(r => r.json())
  let runs = 0
  await page.route('**/api/challenges/*/compare', async route => {
    const time = ++runs === 4 ? 2 : 1
    const plan = {
      executionTimeMs: time, planningTimeMs: 0, scanTypes: ['Seq Scan'], indexNames: [],
      sampleTimesMs: [time,time,time], rowsReturned: 10, rowsExamined: 100, sharedReadBlocks: 0,
      sharedHitBlocks: 1, rootNodeType: 'Seq Scan',
      planTree: { nodeType: 'Seq Scan', actualRows: 10, estimatedRows: 11, actualTotalTimeMs: time,
        rowsRemovedByFilter: 90, actualLoops: 1, children: [] },
    }
    await route.fulfill({json: {challenge, before:plan, after:plan, changePercent:0, speedupRatio:1,
      measuredRunsPerPhase:3, executionTimeReductionMs:0, indexSizeBytes:1024, indexBuildTimeMs:5 }})
  })
  for (let i = 0; i < 4; i++) {
    await page.getByRole('button', { name: i ? 'Run again' : 'Run comparison' }).click()
    if (i < 3) await expect(page.getByText(new RegExp((i + 1) + '/4 comparable'))).toBeVisible()
  }
  await expect(page.getByText(/Possible regression/)).toBeVisible()
  await page.reload()
  await page.getByRole('button', {name: 'History', exact:true}).click()
  await expect(page.getByText(/Possible regression/)).toBeVisible()
  await page.getByRole('button', {name: 'Clear all history'}).click()
  await page.getByRole('button', {name: 'Confirm clear all'}).click()
  await expect(page.getByText('Run a comparison to save a result here.')).toBeVisible()
})
