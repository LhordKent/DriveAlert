import { useEffect, useRef, useState } from 'react'
import type { User } from 'firebase/auth'
import { ArrowLeft, Camera, ChevronRight, LogOut, UserRound } from 'lucide-react'
import { Link, Outlet, useLocation, useParams, useSearchParams } from 'react-router-dom'
import { useAuth } from '../../app/providers/authContext'
import { Brand } from '../../components/Brand'
import { Button } from '../../components/Button'
import { PageHeader } from '../../components/PageHeader'
import { EmptyState, ErrorState, InlineError, PageSkeleton } from '../../components/PageState'
import { PortalError } from '../../models/domain'
import { adminRepository } from '../../repositories/adminRepository'
import { authRepository } from '../../repositories/authRepository'

export function AdminShell() {
  const main = useRef<HTMLElement>(null)
  const { pathname, search } = useLocation()
  const [signingOut, setSigningOut] = useState(false)
  const [signOutFailed, setSignOutFailed] = useState(false)

  useEffect(() => { main.current?.focus() }, [pathname, search])
  useEffect(() => {
    const previousTitle = document.title
    document.title = 'DriveAlert Admin'
    return () => { document.title = previousTitle }
  }, [])

  async function signOut() {
    setSigningOut(true)
    setSignOutFailed(false)
    try {
      await authRepository.logout()
    } catch {
      setSignOutFailed(true)
      setSigningOut(false)
    }
  }

  return <div className="min-h-screen bg-ink text-primary">
    <header className="border-b border-border-soft bg-raised">
      <div className="mx-auto flex min-h-[4.5rem] max-w-5xl items-center justify-between gap-2 px-4 sm:px-8">
        <Brand admin />
        <Button variant="quiet" onClick={signOut} busy={signingOut}><LogOut className="size-4" aria-hidden="true" />Sign out</Button>
      </div>
    </header>
    <main ref={main} tabIndex={-1} className="mx-auto max-w-5xl px-4 py-6 focus:outline-none sm:px-8 sm:py-9">
      {signOutFailed && <div className="mb-4"><InlineError message="DriveAlert could not sign you out. Try again." /></div>}
      <Outlet />
    </main>
  </div>
}

type ReadResult<T> = { key: string; data: T } | { key: string; error: PortalError }

function useAdminRead<T>(id: string, load: (user: User, id: string, signal: AbortSignal) => Promise<T>) {
  const { user } = useAuth()
  const [attempt, setAttempt] = useState(0)
  const key = JSON.stringify([user?.uid, id, attempt])
  const [result, setResult] = useState<ReadResult<T>>()

  useEffect(() => {
    if (!user) return
    const request = new AbortController()
    void load(user, id, request.signal).then((data) => {
      if (!request.signal.aborted) setResult({ key, data })
    }).catch((error: unknown) => {
      if (!request.signal.aborted) setResult({
        key,
        error: error instanceof PortalError ? error : new PortalError('backend', 'Device information is temporarily unavailable.'),
      })
    })
    return () => request.abort()
  }, [user, id, key, load])

  return { result: result?.key === key ? result : undefined, retry: () => setAttempt((value) => value + 1) }
}

const columnLayout = 'grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 sm:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)_1.25rem]'
const navClass = 'inline-flex min-h-12 items-center gap-2 rounded-control px-2.5 text-sm font-semibold text-secondary hover:bg-control hover:text-primary'

export function AdminDevicesPage() {
  const [params] = useSearchParams()
  const pageToken = params.get('pageToken') ?? ''
  const { result, retry } = useAdminRead(pageToken, adminRepository.list)

  return <>
    <PageHeader title="DriveAlert devices" />
    {!result ? <PageSkeleton /> : 'error' in result ? <>
      <ErrorState error={result.error} onRetry={retry} />
      {!!pageToken && <Link className={navClass + ' mt-4'} to="/admin">First page</Link>}
    </> : <>
      {result.data.devices.length === 0 ? <EmptyState title="No devices on this page" message="Registered DriveAlert devices and their main drivers will appear here." /> :
        <section aria-label="Registered devices" className="surface overflow-hidden">
          <div aria-hidden="true" className={columnLayout + ' hidden border-b border-border-soft bg-raised px-5 py-3 text-xs font-semibold text-secondary sm:grid'}>
            <span>Device</span><span>Main driver</span>
          </div>
          <ul className="divide-y divide-border-soft">
            {result.data.devices.map((device) => <li key={device.id}>
              <Link to={`/admin/devices/${device.id}`} state={{ from: pageToken ? `/admin?${params.toString()}` : '/admin' }}
                className={columnLayout + ' group grid min-h-[4.5rem] px-4 py-3 transition-colors hover:bg-strong focus-visible:outline-offset-[-3px] sm:px-5'}>
                <div className="flex min-w-0 items-center gap-3.5">
                  <span className="grid size-10 shrink-0 place-items-center rounded-control bg-raised text-secondary"><Camera className="size-5" aria-hidden="true" /></span>
                  <span className="min-w-0">
                    <span className="block text-sm font-semibold [overflow-wrap:anywhere]">{device.name}</span>
                    <span className="mt-0.5 block text-xs text-muted">{device.id}</span>
                  </span>
                </div>
                <span className="col-start-1 row-start-2 pl-[3.375rem] text-sm text-secondary [overflow-wrap:anywhere] sm:col-start-2 sm:row-start-1 sm:pl-0">
                  <span className="mr-1.5 text-xs font-medium text-muted sm:sr-only">Main driver</span>{device.mainDriver}
                </span>
                <ChevronRight className="col-start-2 row-span-2 row-start-1 size-5 text-muted group-hover:text-primary sm:col-start-3 sm:row-span-1" aria-hidden="true" />
              </Link>
            </li>)}
          </ul>
        </section>}
      {(pageToken || result.data.nextPageToken) && <nav aria-label="Device pages" className="mt-4 flex items-center justify-between gap-3">
        {pageToken ? <Link className={navClass} to="/admin"><ArrowLeft className="size-4" aria-hidden="true" />First page</Link> : <span />}
        {result.data.nextPageToken && <Link className={navClass} to={`/admin?pageToken=${encodeURIComponent(result.data.nextPageToken)}`}>Next page<ChevronRight className="size-4" aria-hidden="true" /></Link>}
      </nav>}
    </>}
  </>
}

export function AdminDevicePage() {
  const { deviceId = '' } = useParams()
  const { state } = useLocation()
  const back = typeof state?.from === 'string' && state.from.startsWith('/admin?') ? state.from : '/admin'
  const { result, retry } = useAdminRead(deviceId, adminRepository.detail)

  return <>
    <Link className={navClass + ' -ml-2.5 mb-3'} to={back}><ArrowLeft className="size-4" aria-hidden="true" />All devices</Link>
    {!result ? <PageSkeleton rows={2} /> : 'error' in result ? <ErrorState error={result.error} onRetry={retry} /> : <>
      <PageHeader title={result.data.device.name} description={`Device ID ${result.data.device.id}`} />
      <section className="surface flex items-center gap-3.5 p-4 sm:p-5" aria-label="Main driver">
        <span className="grid size-11 shrink-0 place-items-center rounded-control bg-raised text-secondary"><UserRound className="size-5" aria-hidden="true" /></span>
        <div className="min-w-0">
          <p className="text-xs font-semibold text-muted">Main driver</p>
          <p className="mt-0.5 font-semibold [overflow-wrap:anywhere]">{result.data.device.mainDriver}</p>
        </div>
      </section>
      <section className="mt-7" aria-labelledby="additional-drivers">
        <h2 id="additional-drivers" className="section-title mb-3">Additional drivers</h2>
        {result.data.drivers.length === 0 ? <div className="surface px-5 py-5 text-sm text-secondary">No additional drivers have been added.</div> :
          <ul className="surface divide-y divide-border-soft">
            {result.data.drivers.map((driver, index) => <li key={index} className="flex min-h-14 flex-wrap items-center justify-between gap-x-4 gap-y-2 px-5 py-3">
              <span className="min-w-0 text-sm font-medium [overflow-wrap:anywhere]">{driver.name}</span>
              {driver.status === 'PENDING' && <span className="rounded-full bg-warning-soft px-2.5 py-1 text-xs font-semibold text-warning">Pending</span>}
            </li>)}
          </ul>}
      </section>
    </>}
  </>
}
