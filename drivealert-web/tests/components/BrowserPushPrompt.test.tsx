import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { User } from 'firebase/auth'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { AuthContext } from '../../src/app/providers/authContext'
import { BrowserPushPrompt } from '../../src/features/notifications/BrowserPushPrompt'
import { enableBrowserPush, isBrowserPushEnabled } from '../../src/lib/browserPush'

vi.mock('../../src/lib/browserPush', () => ({
  browserPushChanged: 'drivealert-browser-push-changed',
  browserPushSupported: () => true,
  enableBrowserPush: vi.fn(),
  isBrowserPushEnabled: vi.fn(),
  startBrowserPush: vi.fn(),
}))

const contact = { uid: 'test-contact' } as User
function view(user: User | null) {
  return <AuthContext.Provider value={{ user, loading: false, verified: true, isAdmin: false, verificationError: null }}>
    <BrowserPushPrompt />
  </AuthContext.Provider>
}

beforeEach(() => {
  localStorage.clear()
  vi.stubGlobal('Notification', { permission: 'default' })
  vi.mocked(isBrowserPushEnabled).mockResolvedValue(false)
  vi.mocked(enableBrowserPush).mockResolvedValue(true)
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})

it('offers browser push after sign-in and requests permission only on the enable click', async () => {
  const screenView = render(view(null))
  const enable = { name: 'Enable notifications' }
  expect(screen.queryByRole('button', enable)).not.toBeInTheDocument()
  screenView.rerender(view(contact))
  const button = await screen.findByRole('button', enable)
  expect(enableBrowserPush).not.toHaveBeenCalled()
  await userEvent.click(button)
  expect(enableBrowserPush).toHaveBeenCalledWith(contact)
  expect(screen.queryByRole('button', enable)).not.toBeInTheDocument()
})

it('remembers Not now for this contact across sign-ins in the same browser', async () => {
  const screenView = render(view(contact))
  await userEvent.click(await screen.findByRole('button', { name: 'Not now' }))
  screenView.rerender(view(null))
  screenView.rerender(view(contact))
  expect(screen.queryByRole('button', { name: 'Enable notifications' })).not.toBeInTheDocument()
  screenView.rerender(view({ uid: 'another-contact' } as User))
  await waitFor(() => expect(screen.getByRole('button', { name: 'Enable notifications' })).toBeVisible())
  expect(enableBrowserPush).not.toHaveBeenCalled()
})
