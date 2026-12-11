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
})
