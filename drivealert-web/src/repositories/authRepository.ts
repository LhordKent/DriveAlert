import {
  createUserWithEmailAndPassword,
  sendEmailVerification,
  verifyBeforeUpdateEmail,
  reload,
  onAuthStateChanged,
  sendPasswordResetEmail,
  signInWithEmailAndPassword,
  signOut,
  updateProfile,
  type User,
} from 'firebase/auth'
import { disableBrowserPush } from '../lib/browserPush'
import { auth } from '../firebase/client'
import { profileRepository, type RegistrationDraft } from './profileRepository'
import { requiredPhoneNumberSchema } from '../lib/phoneNumber'
import { newPasswordSchema } from '../lib/password'
import { fullName, removeNameNumbers } from '../models/domain'

export interface RegistrationInput {
  firstName: string
  middleName?: string
  lastName: string
  suffix?: string
  phoneNumber?: string
  email: string
  password: string
}

/** Profile details recoverable from the Firebase account when the browser's sign-up record is missing. */
export function fallbackRegistration(user: Pick<User, 'displayName' | 'email'>): RegistrationInput {
  const email = user.email ?? ''
  const fromEmail = email.split('@')[0].replace(/[._-]+/g, ' ').trim()
  const words = (user.displayName?.trim() || fromEmail || 'DriveAlert user').split(/\s+/)
  return {
    firstName: words.length > 1 ? words.slice(0, -1).join(' ') : words[0],
    lastName: words.length > 1 ? words[words.length - 1] : '',
    email,
    password: '',
  }
}

let lastEmailSentAt = 0
const pendingKey = (uid: string) => 'drivealert.pending-registration.' + uid

type LocalRegistration = Omit<RegistrationInput, 'email' | 'password'> & { needsCloudDraft?: boolean }

function localRegistration(uid: string): LocalRegistration | null {
  try {
    const value = localStorage.getItem(pendingKey(uid))
    const pending = value ? JSON.parse(value) as LocalRegistration | null : null
    return typeof pending?.firstName === 'string' && typeof pending.lastName === 'string' ? pending : null
  } catch {
    return null
  }
}

function removeLocalRegistration(uid: string) {
  try { localStorage.removeItem(pendingKey(uid)) } catch { /* Browser storage may be disabled. */ }
}

async function savePendingDraft(uid: string, draft: RegistrationDraft) {
  await profileRepository.saveRegistrationDraft(uid, draft)
  removeLocalRegistration(uid)
}

export const authRepository = {
  async finishPendingRegistration(user: User) {
    if (!user.emailVerified) return
    // Keep the same-browser fallback for accounts registered before cloud drafts were introduced.
    const pending = localRegistration(user.uid)
    const input = pending ? { ...pending, email: user.email ?? '' } : fallbackRegistration(user)
    await profileRepository.createTrustedContact(user.uid, input)
    removeLocalRegistration(user.uid)
  },
  async checkVerification(user: User) {
    await reload(user)
    if (!user.emailVerified || auth.currentUser !== user) return null
    const token = await user.getIdTokenResult(true)
    if (auth.currentUser !== user) return null
    const isAdmin = token.claims.drivealertAdmin === true
    if (!isAdmin) await this.finishPendingRegistration(user)
    return isAdmin
  },
  async sendVerification(user: User, newEmail?: string) {
    if (Date.now() - lastEmailSentAt < 60_000) throw new Error('Please wait a minute before requesting another email.')
    const pending = localRegistration(user.uid)
    if (pending?.needsCloudDraft && !user.emailVerified) {
      const { firstName, lastName, middleName = '', suffix = '' } = pending
      const phoneNumber = requiredPhoneNumberSchema.parse(pending.phoneNumber)
      await savePendingDraft(user.uid, { firstName, lastName, middleName, suffix, phoneNumber })
    }
    if (newEmail) await verifyBeforeUpdateEmail(user, newEmail.trim())
    else await sendEmailVerification(user)
    lastEmailSentAt = Date.now()
  },
  observe(callback: (user: User | null) => void) {
    return onAuthStateChanged(auth, callback)
  },
  async signIn(email: string, password: string) {
    return signInWithEmailAndPassword(auth, email.trim().toLowerCase(), password)
  },
  async register(input: RegistrationInput & { phoneNumber: string }) {
    if ([input.firstName, input.middleName ?? '', input.lastName].some((name) => name !== removeNameNumbers(name))) {
      throw new Error('Names cannot contain numbers.')
    }
    const phone = requiredPhoneNumberSchema.safeParse(input.phoneNumber)
    if (!phone.success) throw new Error(phone.error.issues[0].message)
    const password = newPasswordSchema.safeParse(input.password)
    if (!password.success) throw new Error(password.error.issues[0].message)
    const firstName = input.firstName.trim()
    const lastName = input.lastName.trim()
    if (!firstName || !lastName) throw new Error('First name and last name are required.')
    const draft: RegistrationDraft = {
      firstName, lastName, middleName: input.middleName?.trim() ?? '', suffix: input.suffix?.trim() ?? '', phoneNumber: phone.data,
    }
    const credential = await createUserWithEmailAndPassword(auth, input.email.trim().toLowerCase(), input.password)
    // Retain a local copy only until Firestore confirms the draft, so Resend can recover a failed write.
    try {
      localStorage.setItem(pendingKey(credential.user.uid), JSON.stringify({ ...draft, needsCloudDraft: true }))
    } catch { /* The cloud draft also works when browser storage is disabled. */ }
    await savePendingDraft(credential.user.uid, draft)
    await updateProfile(credential.user, { displayName: fullName(draft) })
    await sendEmailVerification(credential.user)
    lastEmailSentAt = Date.now()
    return credential.user
  },
  async resetPassword(email: string) {
    await sendPasswordResetEmail(auth, email.trim().toLowerCase())
  },
  async logout() {
    const user = auth.currentUser
    if (user) await disableBrowserPush(user).catch(() => {})
    await signOut(auth)
  },
}
