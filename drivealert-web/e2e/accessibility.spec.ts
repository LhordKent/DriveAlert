import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'
import { clearEmulators, createEmulatorUser, disposeFixtureApps } from './firebase-fixtures'

test.beforeEach(async () => clearEmulators())
test.afterEach(async () => disposeFixtureApps())

test('sign-in has no automatically detectable WCAG A or AA violations', async ({ page }) => {
  await page.goto('/auth/sign-in')
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  expect(results.violations).toEqual([])
})

test('authenticated dashboard has no automatically detectable WCAG A or AA violations', async ({ page }) => {
  const trusted = await createEmulatorUser('Accessible', 'TRUSTED_CONTACT', 'DA3456789ABCDEFGHJKLMNPQRSTU')
  await page.goto('/auth/sign-in')
  await page.getByLabel('Email').fill(trusted.email)
  await page.getByLabel('Password').fill(trusted.password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  expect(results.violations).toEqual([])
})

test('light appearance survives reload and applies to both the portal and sign-in', async ({ page }) => {
  const contact = await createEmulatorUser('Appearance', 'TRUSTED_CONTACT', 'DA3456789ABCDEFGHJKLMNPQRSTU')
  await page.goto('/auth/sign-in')
  const root = page.locator('html')
  await expect(root).toHaveCSS('color-scheme', 'dark')
  await page.getByLabel('Email').fill(contact.email)
  await page.getByLabel('Password').fill(contact.password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()

  await page.goto('/settings')
  const light = page.getByRole('radio', { name: 'Light', exact: true })
  const dark = page.getByRole('radio', { name: 'Dark', exact: true })
  await expect(dark).toBeChecked()
  await light.check()
  await expect(root).toHaveCSS('color-scheme', 'light')
  await page.reload()
  await expect(light).toBeChecked()
  const settings = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  expect(settings.violations).toEqual([])
  await dark.check()
  await expect(root).toHaveCSS('color-scheme', 'dark')
  await light.check()
  await page.getByRole('main').getByRole('button', { name: 'Log out' }).click()
  await expect(page).toHaveURL(/\/auth\/sign-in/)
  await page.reload()
  await expect(root).toHaveCSS('color-scheme', 'light')
  const signIn = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  expect(signIn.violations).toEqual([])
})
