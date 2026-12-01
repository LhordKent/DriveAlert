import { randomBytes } from 'node:crypto'
import { resolve } from 'node:path'
import { expect, test, type Page } from '@playwright/test'
import AxeBuilder from '@axe-core/playwright'
import { deleteApp, initializeApp } from 'firebase/app'
import { connectAuthEmulator, createUserWithEmailAndPassword, getAuth } from 'firebase/auth'
import { clearEmulators, createEmulatorUser, disposeFixtureApps } from './firebase-fixtures'

const projectId = 'drivealert-lhordkent'
const authAddress = process.env.FIREBASE_AUTH_EMULATOR_HOST || '127.0.0.1:9099'
const first = { id: '123456789ABC', name: 'North unit', mainDriver: 'Rosa Reyes' }
const second = { id: 'AABBCCDDEEFF', name: 'South unit', mainDriver: 'Sofia Cruz' }

test.beforeEach(clearEmulators)
test.afterEach(disposeFixtureApps)

async function adminAccount() {
  const app = initializeApp({ projectId, apiKey: 'demo-key' }, 'e2e-admin-' + randomBytes(4).toString('hex'))
  try {
    const auth = getAuth(app)
    connectAuthEmulator(auth, `http://${authAddress}`, { disableWarnings: true })
    const email = process.env.DRIVEALERT_ADMIN_FIXTURE_EMAIL || `admin-${randomBytes(4).toString('hex')}@drivealert.web.app`
    const password = randomBytes(20).toString('base64url')
    const { user } = await createUserWithEmailAndPassword(auth, email, password)
    const response = await fetch(`http://${authAddress}/identitytoolkit.googleapis.com/v1/accounts:update`, {
      method: 'POST', headers: { 'content-type': 'application/json', Authorization: 'Bearer owner' },
      body: JSON.stringify({ localId: user.uid, emailVerified: true, customAttributes: JSON.stringify({ drivealertAdmin: true }) }),
    })
    expect(response.ok).toBeTruthy()
    return { email, password }
  } finally {
    await deleteApp(app)
  }
}

async function signIn(page: Page, email: string, password: string) {
  await page.goto('/auth/sign-in')
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
}

test('verified admin opens a branded device directory and drills into each roster', async ({ page }) => {
  const credentials = await adminAccount()
  let paymentFailure = true
  await page.route('**/v1/admin/devices**', async (route) => {
    const headers = {
      'access-control-allow-origin': 'http://127.0.0.1:4173',
      'access-control-allow-headers': 'Authorization',
      'access-control-allow-methods': 'GET',
      'cache-control': 'no-store',
    }
    if (route.request().method() === 'OPTIONS') {
      await route.fulfill({ status: 204, headers })
      return
    }
    expect(route.request().headers()['authorization']?.startsWith('Bearer ')).toBe(true)
    const url = new URL(route.request().url())
    if (url.pathname.endsWith('/sandbox-payments')) {
      if (url.pathname.includes(first.id) && paymentFailure) {
        paymentFailure = false
        await route.fulfill({ status: 503, json: { status: 'UNAVAILABLE' }, headers })
        return
      }
      const payments = url.pathname.includes(first.id) ? [{
        reference: 'sandbox-reference-500', driverName: 'Alex Reyes', amountCentavos: 50000, currency: 'PHP',
        confirmedAtMs: Date.UTC(2026, 10, 29, 8, 15), needsAttention: false,
      }] : []
      await route.fulfill({ json: { payments, nextPageToken: null }, headers })
      return
    }
    const id = url.pathname.split('/').at(-1)
    const body = id === 'devices' ? { devices: [first, second], nextPageToken: null } :
      id === first.id ? { device: first, drivers: [{ name: 'Alex Reyes', status: 'ACTIVE' }, { name: 'Mara Santos', status: 'PENDING' }] } :
        { device: second, drivers: [] }
    await route.fulfill({ json: body, headers })
  })
  await signIn(page, credentials.email, credentials.password)
  await expect(page).toHaveURL(/\/admin$/)
  await expect(page).toHaveTitle('DriveAlert Admin')
  await expect(page.getByRole('link', { name: 'DriveAlert admin' }).locator('img')).toHaveAttribute('src', '/drivealert-logo.png')
  await expect(page.getByRole('heading', { name: 'DriveAlert devices' })).toBeVisible()
  await expect(page.getByText(credentials.email)).toHaveCount(0)
  await expect(page.getByText(/demo|payment|trusted contact/i)).toHaveCount(0)
  const output = process.env.DRIVEALERT_ADMIN_SCREENSHOTS
  if (output) await page.screenshot({ path: resolve(output, 'admin-devices-desktop.png') })
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze()).violations).toEqual([])

  await page.getByRole('link', { name: /North unit.*Rosa Reyes/ }).click()
  await expect(page.getByRole('heading', { name: 'Additional drivers' })).toBeVisible()
  await expect(page.getByText('Alex Reyes')).toBeVisible()
  await expect(page.getByText('Mara Santos')).toBeVisible()
  await expect(page.getByText('Pending', { exact: true })).toBeVisible()
  const payments = page.getByRole('region', { name: 'Payment history' })
  await expect(payments.getByText('Payment history is temporarily unavailable.')).toBeVisible()
  await expect(page.getByRole('region', { name: 'Main driver' })).toBeVisible()
  await payments.getByRole('button', { name: 'Retry payments' }).click()
  await expect(payments.getByText('₱500.00')).toBeVisible()
  await expect(payments.getByText('Sandbox only. No real money is charged.')).toBeVisible()
  await expect(payments.getByText('sandbox-reference-500', { exact: false })).toHaveCount(0)
  await expect(payments.getByText('Driver access for Alex Reyes')).toBeVisible()
  await expect(payments.getByText('Checkout started by Rosa Reyes')).toBeVisible()
  await expect(payments.getByText('Payment successful', { exact: true })).toBeVisible()
  await expect(payments.locator('time')).toHaveText(/4:15.*Manila time/i)
  if (output) await page.screenshot({ path: resolve(output, 'admin-device-desktop.png') })

  await page.setViewportSize({ width: 360, height: 790 })
  await expect(payments.getByText('Checkout started by Rosa Reyes')).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  if (output) await payments.screenshot({ path: resolve(output, 'admin-payment-mobile.png') })
  await page.getByRole('link', { name: 'All devices' }).click()
  await expect(page.getByText('Sofia Cruz')).toBeVisible()
  if (output) await page.screenshot({ path: resolve(output, 'admin-devices-mobile.png') })
  await page.getByRole('link', { name: /South unit.*Sofia Cruz/ }).click()
  await expect(page.getByText('No additional drivers have been added.')).toBeVisible()
  await expect(page.getByText('No successful payments yet.')).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  if (output) await page.screenshot({ path: resolve(output, 'admin-device-mobile.png') })
  await page.getByRole('button', { name: 'Sign out' }).click()
  await expect(page).toHaveURL(/\/auth\/sign-in$/)
})

test('a verified ordinary account cannot open direct admin links', async ({ page }) => {
  const user = await createEmulatorUser('Alicia', 'TRUSTED_CONTACT', 'DA' + 'A'.repeat(26))
  const requests: string[] = []
  page.on('request', (request) => {
    if (request.url().includes('/v1/admin/devices')) requests.push(request.url())
  })
  await signIn(page, user.email, user.password)
  await expect(page).toHaveURL(/\/dashboard$/)
  await page.goto('/admin/devices/' + first.id)
  await expect(page.getByRole('heading', { name: 'Admin access required' })).toBeVisible()
  expect(requests).toEqual([])
})

test('Maya return opens the app through an opaque checkout reference', async ({ page }) => {
  const order = '892282f0-0f5f-4e2b-9e83-beaaa598b629'
  await page.goto('/sandbox-payment/return?order=' + order)
  await expect(page.getByRole('heading', { name: 'Return to DriveAlert' })).toBeVisible()
  await expect(page.getByText('Sandbox only. No real money is charged.')).toBeVisible()
  await expect(page.getByRole('link', { name: 'Open DriveAlert' })).toHaveAttribute('href', 'drivealert://payments/return/' + order)
  await page.goto('/sandbox-payment/return?order=unexpected')
  await expect(page.getByRole('link', { name: 'Open DriveAlert' })).toHaveCount(0)
})
