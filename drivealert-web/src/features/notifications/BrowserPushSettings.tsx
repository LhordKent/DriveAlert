import { useEffect, useState } from 'react'
import { Button } from '../../components/Button'
import { useAuth } from '../../app/providers/authContext'
import { browserPushChanged, browserPushConfigured, browserPushSupported, disableBrowserPush, enableBrowserPush, isBrowserPushEnabled } from '../../lib/browserPush'

export function BrowserPushSettings() {
  const { user } = useAuth()
  const supported = browserPushSupported()
  const [permission, setPermission] = useState(() => supported ? Notification.permission : 'default')
  const [enabled, setEnabled] = useState(false)
  const [checking, setChecking] = useState(browserPushConfigured && supported)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const isAppleMobile = /iPhone|iPad|iPod/.test(navigator.userAgent) ||
    (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)

  useEffect(() => {
    if (!user || !browserPushConfigured || !supported) return
    let current = true
    const sync = () => {
      setPermission(Notification.permission)
      void isBrowserPushEnabled(user.uid).then((value) => {
        if (current) setEnabled(value)
      }).catch(() => {
        if (current) setError('DriveAlert couldn’t read your notification setting.')
      }).finally(() => {
        if (current) setChecking(false)
      })
    }
    sync()
    window.addEventListener('focus', sync)
    window.addEventListener(browserPushChanged, sync)
    return () => {
      current = false
      window.removeEventListener('focus', sync)
      window.removeEventListener(browserPushChanged, sync)
    }
  }, [supported, user])

  async function toggle() {
    if (!user) return
    setError('')
    setBusy(true)
    try {
      if (enabled) {
        await disableBrowserPush(user)
        setEnabled(false)
      } else {
        setEnabled(await enableBrowserPush(user))
      }
    } catch {
      setError(enabled ? 'DriveAlert couldn’t turn off browser notifications. Try again.' : 'DriveAlert couldn’t enable browser notifications. Try again.')
    } finally {
      setPermission(Notification.permission)
      setBusy(false)
    }
  }

  return (
    <div className="border-t border-border-soft pt-4">
      <h3 className="text-sm font-semibold text-primary">Browser push notifications</h3>
      <p className="mt-1 text-sm leading-6 text-secondary">Get shared Stage 3 alerts and new Trusted Contact requests even when the portal is closed.</p>
      <p role="status" className="mt-2 text-sm text-secondary">
        {!browserPushConfigured ? 'Browser push is unavailable on this site right now.'
          : !supported ? (isAppleMobile
            ? 'On iPhone or iPad, add DriveAlert to your Home Screen, then open it there to enable notifications.'
            : 'This browser or browsing mode doesn’t support push notifications.')
            : permission === 'denied' ? 'Notifications are blocked. Allow them in your browser’s site settings.'
              : checking ? 'Checking notification status…'
                : enabled ? 'Enabled on this device.' : 'Off on this device.'}
      </p>
      {error && <p role="alert" className="mt-2 text-sm text-warning">{error}</p>}
      {browserPushConfigured && supported && (permission !== 'denied' || enabled) && (
        <Button type="button" variant="secondary" className="mt-3" disabled={checking} busy={busy} onClick={() => { void toggle() }}>
          {enabled ? 'Turn off browser notifications' : 'Enable browser notifications'}
        </Button>
      )}
    </div>
  )
}
