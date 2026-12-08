import { useEffect, useMemo, useState, type ReactNode } from 'react'
import type { User } from 'firebase/auth'
import { authRepository } from '../../repositories/authRepository'
import { AuthContext } from './authContext'

const VERIFICATION_CHECK_INTERVAL_MS = 5_000

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)
  const [verified, setVerified] = useState(false)
  const [isAdmin, setIsAdmin] = useState(false)
  const [verificationError, setVerificationError] = useState<string | null>(null)
  useEffect(() => {
    let stopChecking = () => {}
    const unsubscribe = authRepository.observe((nextUser) => {
      stopChecking()
      setVerified(false)
      setIsAdmin(false)
      setVerificationError(null)
      setUser(nextUser)
      setLoading(nextUser?.emailVerified === true)
      if (!nextUser) return

      let waiting = true
      let checking = false
      let timer: number | undefined
      const check = async (initial = false) => {
        window.clearTimeout(timer)
        if (!waiting || checking || (!initial && document.hidden)) return
        checking = true
        try {
          const admin = await authRepository.checkVerification(nextUser)
          if (!waiting) return
          setVerificationError(null)
          if (admin !== null) {
            setIsAdmin(admin)
            setVerified(true)
            stopChecking()
            setLoading(false)
          }
        } catch {
          if (waiting) setVerificationError('Could not check email verification. DriveAlert will try again automatically.')
        } finally {
          checking = false
          if (waiting) {
            setLoading(false)
            if (!document.hidden) timer = window.setTimeout(() => { void check() }, VERIFICATION_CHECK_INTERVAL_MS)
          }
        }
      }
      const checkOnReturn = () => { void check() }
      window.addEventListener('focus', checkOnReturn)
      document.addEventListener('visibilitychange', checkOnReturn)
      stopChecking = () => {
        waiting = false
        window.clearTimeout(timer)
        window.removeEventListener('focus', checkOnReturn)
        document.removeEventListener('visibilitychange', checkOnReturn)
      }
      void check(nextUser.emailVerified)
    })
    return () => { unsubscribe(); stopChecking() }
  }, [])
  const value = useMemo(() => ({ user, loading, verified, isAdmin, verificationError }), [user, loading, verified, isAdmin, verificationError])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
