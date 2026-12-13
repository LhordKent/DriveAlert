import { useEffect, useState } from 'react'
import type { User } from 'firebase/auth'
import { useAuth } from '../../app/providers/authContext'
import { Button } from '../../components/Button'
import { browserPushChanged, browserPushSupported, enableBrowserPush, isBrowserPushEnabled, startBrowserPush } from '../../lib/browserPush'

export function BrowserPushPrompt() {
  const { user } = useAuth()
  return user && browserPushSupported() ? <AccountPrompt key={user.uid} user={user} /> : null
}

function AccountPrompt({ user }: { user: User }) {
  const dismissalKey = 'drivealert.browserPushPrompt.' + user.uid
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(false)

  useEffect(() => {
    let current = true
    const stopPush = startBrowserPush(user)
    const hideIfEnabled = () => {
      void isBrowserPushEnabled(user.uid).then((enabled) => {
        if (current && enabled) setVisible(false)
      }).catch(() => {})
    }
    window.addEventListener(browserPushChanged, hideIfEnabled)
    try {
      if (localStorage.getItem(dismissalKey) !== 'dismissed' && Notification.permission !== 'denied') {
        void isBrowserPushEnabled(user.uid).then((enabled) => {
          if (current && !enabled) setVisible(true)
        }).catch(() => {})
      }
    } catch {
      // Settings remains available if the browser blocks local storage.
    }
    return () => {
      current = false
      window.removeEventListener(browserPushChanged, hideIfEnabled)
      stopPush?.()
    }
  }, [dismissalKey, user])

  function dismiss() {
    setVisible(false)
    try { localStorage.setItem(dismissalKey, 'dismissed') } catch { /* Close for this visit. */ }
  }

  async function enable() {
    setBusy(true)
    setError(false)
    try {
      if (await enableBrowserPush(user)) setVisible(false)
      else if (Notification.permission !== 'granted') dismiss()
      else setError(true)
    } catch {
      setError(true)
    } finally {
      setBusy(false)
    }
  }

  if (!visible) return null
  return (
    <section aria-labelledby="browser-push-prompt" className="surface mb-6 flex flex-wrap items-center justify-between gap-x-6 gap-y-3 px-5 py-4">
      <div>
        <h2 id="browser-push-prompt" className="section-title">Get DriveAlert notifications on this device</h2>
        <p className="mt-1 text-sm leading-6 text-secondary">Get shared Stage 3 alerts and new Trusted Contact requests even when the portal is closed.</p>
        {error && <p role="alert" className="mt-2 text-sm text-warning">DriveAlert couldn’t enable notifications. Try again.</p>}
      </div>
      <div className="flex flex-wrap gap-2">
        <Button type="button" onClick={() => { void enable() }} busy={busy}>Enable notifications</Button>
        <Button type="button" variant="quiet" onClick={dismiss} disabled={busy}>Not now</Button>
      </div>
    </section>
  )
}
