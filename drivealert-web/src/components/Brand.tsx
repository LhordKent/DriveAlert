import { Link } from 'react-router-dom'

export function Brand({ compact = false, admin = false }: { compact?: boolean; admin?: boolean }) {
  return <Link to={admin ? '/admin' : '/dashboard'} className="inline-flex min-h-12 items-center gap-3 rounded-control text-primary" aria-label={admin ? 'DriveAlert admin' : 'DriveAlert dashboard'}>
    <img src="/drivealert-logo.png" alt="" className="size-10 object-contain" />
    {!compact && <span className="leading-none"><span className="block text-lg font-bold tracking-tight">DriveAlert</span><span className="mt-1 block text-[0.68rem] font-semibold uppercase tracking-[0.16em] text-muted">{admin ? 'Admin' : 'Trusted Contact'}</span></span>}
  </Link>
}
