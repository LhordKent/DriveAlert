import { useState } from 'react'
import { useAuth } from '../../app/providers/authContext'
import { authRepository } from '../../repositories/authRepository'
import { AuthLayout } from './AuthLayout'
import { Button } from '../../components/Button'
import { InlineError } from '../../components/PageState'

export function VerifyEmailPage() {
  const { user, verificationError } = useAuth()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [email, setEmail] = useState('')
  async function run(action: () => Promise<void>, success = '') {
    if (busy) return
    setBusy(true); setError(''); setMessage('')
    try { await action(); setMessage(success) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Could not complete this request. Please try again.') }
    finally { setBusy(false) }
  }
  if (!user) return null
  const displayedError = error || verificationError
  return <AuthLayout title="Verify your email" description={`Open the link sent to ${user.email}, then return here. DriveAlert will continue automatically. Check your spam folder if you can't find the email.`} footer={<Button variant="quiet" disabled={busy} onClick={() => run(() => authRepository.logout())}>Sign out</Button>}>
    <div className="space-y-5">
      {displayedError && <InlineError message={displayedError} />}
      {message && <p role="status" className="text-sm text-secondary">{message}</p>}
      <Button className="w-full" variant="secondary" disabled={busy} onClick={() => run(() => authRepository.sendVerification(user), 'Verification email sent. Check your inbox and spam folder.')}>Resend verification email</Button>
      <form className="space-y-3" onSubmit={(event) => { event.preventDefault(); void run(() => authRepository.sendVerification(user, email), `Open the link sent to ${email}, then return to DriveAlert.`) }}>
        <label htmlFor="verification-email" className="block text-sm font-semibold">Correct email address</label>
        <input id="verification-email" type="email" autoComplete="email" required value={email} disabled={busy} onChange={(event) => setEmail(event.target.value)} className="w-full rounded-control border border-border bg-control px-4 py-3 text-primary" />
        <Button type="submit" variant="quiet" disabled={busy}>Send link to this address</Button>
      </form>
    </div>
  </AuthLayout>
}
