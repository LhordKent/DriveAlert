import { useEffect, useId, useRef, useState } from 'react'
import { Bell, ChevronRight, TriangleAlert, UserRoundPlus } from 'lucide-react'
import { Link } from 'react-router-dom'
import { usePortal } from '../../app/providers/portalContext'
import { formatDateTime } from '../../lib/date'
import { isUnreadStageRecord } from '../../lib/domain'

const notificationLink = 'group flex min-h-16 items-start gap-3 rounded-control px-3 py-3 hover:bg-strong focus-visible:outline-offset-0'

export function NotificationBell() {
  const { approvedDrivers, connectionsStatus, incomingRequests, recordsByDriver } = usePortal()
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const panelId = useId()
  const headingId = useId()

  const driverAlerts = approvedDrivers.flatMap((driver) => {
    const state = recordsByDriver[driver.driverUserId]
    if (state?.status !== 'ready' || state.unreadCount === 0) return []
    const latest = state.records.find((record) => isUnreadStageRecord(record, state.lastViewedAt))
    return latest ? [{ driver, latest, count: state.unreadCount }] : []
  }).sort((a, b) => b.latest.periodStartedAt.toMillis() - a.latest.periodStartedAt.toMillis())

  const unreadAlerts = driverAlerts.reduce((total, driver) => total + driver.count, 0)
  const pendingRequests = connectionsStatus === 'ready' ? incomingRequests.length : 0
  const count = unreadAlerts + pendingRequests
  const alertLabel = `${unreadAlerts} unread alert${unreadAlerts === 1 ? '' : 's'}`
  const requestLabel = `${pendingRequests} pending request${pendingRequests === 1 ? '' : 's'}`
  const summary = [unreadAlerts > 0 ? alertLabel : '', pendingRequests > 0 ? requestLabel : ''].filter(Boolean).join(', ')
  const states = Object.values(recordsByDriver)
  const loading = connectionsStatus === 'idle' || connectionsStatus === 'loading' || states.some(({ status }) => status === 'loading')
  const error = connectionsStatus === 'error' || states.some(({ status }) => status === 'error')

  useEffect(() => {
    if (!open) return
    const dismissOnOutsidePress = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('pointerdown', dismissOnOutsidePress)
    return () => document.removeEventListener('pointerdown', dismissOnOutsidePress)
  }, [open])

  return <div ref={root} onBlur={(event) => {
    if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false)
  }} onKeyDown={(event) => {
    if (!open || event.key !== 'Escape') return
    event.stopPropagation()
    setOpen(false)
    trigger.current?.focus()
  }}>
    <button ref={trigger} type="button" aria-label={summary ? `Notifications, ${summary}` : 'Notifications'} aria-expanded={open} aria-controls={panelId}
      onClick={() => setOpen((previous) => !previous)}
      className={`relative grid size-12 place-items-center rounded-control text-primary hover:bg-control ${open ? 'bg-control' : ''}`}>
      <Bell className="size-5" aria-hidden="true" />
      {count > 0 && <span aria-hidden="true" className="absolute right-0.5 top-0.5 min-w-[1.125rem] rounded-full bg-action px-1 text-center text-[0.6875rem] font-semibold leading-[1.125rem] text-on-action tabular-nums">{count > 99 ? '99+' : count}</span>}
    </button>
    <span className="sr-only" aria-live="polite">{summary ? `Notifications, ${summary}` : ''}</span>
    <section id={panelId} aria-labelledby={headingId} hidden={!open}
      className="absolute inset-x-4 top-full mt-2 max-h-[calc(100dvh-5.5rem)] overflow-y-auto rounded-panel border border-border bg-control lg:left-5 lg:right-auto lg:top-[4.5rem] lg:w-96">
      <div className="border-b border-border-soft px-4 py-3">
        <h2 id={headingId} className="section-title">Notifications</h2>
      </div>
      {count > 0 && <ul className="divide-y divide-border-soft p-1">
        {driverAlerts.map(({ driver, latest, count }) => <li key={driver.driverUserId}>
          <Link to={`/drivers/${encodeURIComponent(driver.driverUserId)}`} onClick={() => setOpen(false)} className={notificationLink}>
            <span className="grid size-9 shrink-0 place-items-center rounded-control bg-signal-soft text-signal"><TriangleAlert className="size-[1.125rem]" aria-hidden="true" /></span>
            <span className="min-w-0 flex-1 break-words">
              <span className="block text-sm font-semibold">{driver.driverName || 'DriveAlert Driver'}</span>
              <span className="mt-0.5 block text-sm text-secondary">{count === 1 ? '1 unread shared alert' : `${count} unread shared alerts`}</span>
              <time dateTime={latest.periodStartedAt.toDate().toISOString()} className="mt-1 block text-xs text-muted">{formatDateTime(latest.periodStartedAt)}</time>
            </span>
            <ChevronRight className="mt-2 size-4 shrink-0 text-muted group-hover:text-primary" aria-hidden="true" />
          </Link>
        </li>)}
        {pendingRequests > 0 && <li>
          <Link to="/requests" onClick={() => setOpen(false)} className={notificationLink}>
            <span className="grid size-9 shrink-0 place-items-center rounded-control bg-strong text-secondary"><UserRoundPlus className="size-[1.125rem]" aria-hidden="true" /></span>
            <span className="min-w-0 flex-1 break-words">
              <span className="block text-sm font-semibold">Connection requests</span>
              <span className="mt-0.5 block text-sm text-secondary">{pendingRequests} waiting for your response</span>
            </span>
            <ChevronRight className="mt-2 size-4 shrink-0 text-muted group-hover:text-primary" aria-hidden="true" />
          </Link>
        </li>}
      </ul>}
      {error && <p className="px-4 py-4 text-sm text-secondary">Some notifications couldn’t be loaded. Try refreshing the page.</p>}
      {loading && !error && <p className="px-4 py-4 text-sm text-secondary">Loading notifications…</p>}
      {count === 0 && !loading && !error && <p className="px-4 py-4 text-sm text-secondary">You have no unread alerts or pending requests.</p>}
    </section>
  </div>
}
