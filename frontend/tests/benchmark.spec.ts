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
