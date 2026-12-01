import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ChevronRight, CircleUserRound, History, Info, LogOut } from 'lucide-react'
import { PageHeader } from '../../components/PageHeader'
import { authRepository } from '../../repositories/authRepository'

const rows = [
  { to: '/settings/history', title: 'History & Storage', detail: 'Retention and personal history removals in this browser', icon: History },
  { to: '/account', title: 'Account', detail: 'Profile and connection code', icon: CircleUserRound },
  { to: '/about', title: 'About DriveAlert', detail: 'Purpose, alert sharing, privacy, and limitations', icon: Info },
]

export function SettingsPage() {
  const [appearance, setAppearance] = useState(() =>
    document.documentElement.dataset.appearance === 'light' ? 'light' : 'dark',
  )
  function changeAppearance(next: 'light' | 'dark') {
    const root = document.documentElement
    root.dataset.appearance = next
    document.querySelector('meta[name="theme-color"]')
      ?.setAttribute('content', getComputedStyle(root).backgroundColor)
    setAppearance(next)
    try {
      localStorage.setItem('drivealert.appearance', next)
    } catch {
      // The selected appearance still works for this page when browser storage is unavailable.
    }
  }

  return (
    <>
      <PageHeader title="Settings" description="Only settings backed by the current DriveAlert product are shown." />
      <div className="max-w-3xl space-y-6">
        <section className="surface px-5 py-4">
          <h2 id="appearance-heading" className="section-title">Appearance</h2>
          <fieldset aria-labelledby="appearance-heading" className="mt-2 flex flex-wrap gap-x-6">
            {([{ value: 'light', label: 'Light' }, { value: 'dark', label: 'Dark' }] as const).map(({ value, label }) => (
              <label key={value} className="inline-flex min-h-12 cursor-pointer items-center gap-2 text-sm font-medium text-primary">
                <input
                  type="radio"
                  name="appearance"
                  value={value}
                  checked={appearance === value}
                  onChange={() => changeAppearance(value)}
                  className="size-4 accent-signal"
                />
                <span>{label}</span>
              </label>
            ))}
          </fieldset>
        </section>
        <section className="surface divide-y divide-border-soft">
          {rows.map(({ to, title, detail, icon: Icon }) => (
            <Link key={to} to={to} className="grid min-h-20 grid-cols-[auto_1fr_auto] items-center gap-4 px-5 py-3 hover:bg-strong">
              <Icon className="size-5 text-muted" aria-hidden="true" />
              <span>
                <span className="block font-semibold text-primary">{title}</span>
                <span className="mt-1 block text-sm text-secondary">{detail}</span>
              </span>
              <ChevronRight className="size-5 text-muted" aria-hidden="true" />
            </Link>
          ))}
        </section>
        <section>
          <h2 className="section-title">Notifications</h2>
          <div className="mt-3 rounded-panel border border-border-soft bg-raised p-5">
            <p className="text-sm font-semibold text-primary">Remote notifications are not available</p>
            <p className="mt-2 text-sm leading-6 text-secondary">DriveAlert does not currently have a Trusted Contact push-notification backend. No switch is shown because it would imply delivery that does not exist.</p>
          </div>
        </section>
        <button type="button" onClick={() => authRepository.logout()} className="inline-flex min-h-12 items-center gap-2 rounded-control border border-signal/40 bg-signal-soft px-4 text-sm font-semibold text-primary hover:bg-signal/30">
          <LogOut className="size-4" aria-hidden="true" />Log out
        </button>
      </div>
    </>
  )
}
