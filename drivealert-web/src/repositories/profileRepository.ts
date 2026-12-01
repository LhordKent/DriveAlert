import {
  deleteField,
  doc,
  onSnapshot,
  runTransaction,
  serverTimestamp,
  setDoc,
  type Unsubscribe,
} from 'firebase/firestore'
import { firestore } from '../firebase/client'
import { generateConnectionCode } from '../lib/connectionCode'
import { requiredPhoneNumberSchema } from '../lib/phoneNumber'
import { fullName, parseUserProfile, PortalError, type UserProfile } from '../models/domain'
import type { RegistrationInput } from './authRepository'
import { toPortalError } from '../lib/errors'

const MAX_CODE_ATTEMPTS = 5
export type RegistrationDraft = Required<Pick<RegistrationInput, 'firstName' | 'middleName' | 'lastName' | 'suffix' | 'phoneNumber'>>
const draftRef = (uid: string) => doc(firestore, 'pendingRegistrations', uid)

export const profileRepository = {
  observe(uid: string, onValue: (value: UserProfile | null) => void, onError: (error: PortalError) => void): Unsubscribe {
    return onSnapshot(
      doc(firestore, 'users', uid),
      (snapshot) => onValue(snapshot.exists() ? parseUserProfile(snapshot.data(), snapshot.id) : null),
      (error) => onError(toPortalError(error)),
    )
  },

  async saveRegistrationDraft(uid: string, draft: RegistrationDraft): Promise<void> {
    await setDoc(draftRef(uid), draft)
  },

  async createTrustedContact(uid: string, input: Omit<RegistrationInput, 'password'>): Promise<void> {
    for (let attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt += 1) {
      const connectionCode = generateConnectionCode()
      try {
        await runTransaction(firestore, async (transaction) => {
          const profileRef = doc(firestore, 'users', uid)
          const codeRef = doc(firestore, 'connectionCodes', connectionCode)
          const existingProfile = await transaction.get(profileRef)
          if (existingProfile.exists()) return
          const registrationRef = draftRef(uid)
          const pending = await transaction.get(registrationRef)
          const registration = pending.exists() ? pending.data() as RegistrationDraft : input
          const codeSnapshot = await transaction.get(codeRef)
          if (codeSnapshot.exists()) throw new PortalError('conflict', 'connection-code-collision')

          const profile: Record<string, unknown> = {
            uid,
            firstName: registration.firstName.trim(),
            lastName: registration.lastName.trim(),
            email: input.email.trim().toLowerCase(),
            userRole: 'TRUSTED_CONTACT',
            accountStatus: 'ACTIVE',
            registeredAt: serverTimestamp(),
            deactivatedAt: null,
            connectionCode,
          }
          if (registration.middleName?.trim()) profile.middleName = registration.middleName.trim()
          const suffix = registration.suffix?.trim()
          if (suffix) profile.suffix = suffix
          if (registration.phoneNumber?.trim()) profile.phoneNumber = registration.phoneNumber.trim()

          transaction.set(profileRef, profile)
          transaction.set(codeRef, {
            ownerUserId: uid,
            displayName: fullName({
              firstName: registration.firstName.trim(),
              middleName: registration.middleName?.trim() || null,
              lastName: registration.lastName.trim(),
              suffix,
            }),
            createdAt: serverTimestamp(),
            active: true,
          })
          if (pending.exists()) transaction.delete(registrationRef)
        })
        return
      } catch (error) {
        if (error instanceof PortalError && error.message === 'connection-code-collision') continue
        throw toPortalError(error, 'Your Trusted Contact profile could not be created.')
      }
    }
    throw new PortalError('conflict', 'A unique connection code could not be created. Please try again.')
  },

  async update(uid: string, input: { firstName: string; middleName: string; lastName: string; phoneNumber: string; suffix?: string }): Promise<void> {
    const phoneNumber = requiredPhoneNumberSchema.safeParse(input.phoneNumber)
    if (!phoneNumber.success) throw new PortalError('invalid-data', phoneNumber.error.issues[0].message)

    try {
      await runTransaction(firestore, async (transaction) => {
        const profileRef = doc(firestore, 'users', uid)
        const profileSnapshot = await transaction.get(profileRef)
        if (!profileSnapshot.exists()) throw new PortalError('not-found', 'Your DriveAlert profile could not be found.')

        const profile = parseUserProfile(profileSnapshot.data(), profileSnapshot.id)
        const firstName = input.firstName.trim()
        const middleName = input.middleName.trim()
        const lastName = input.lastName.trim()
        const suffix = input.suffix?.trim()
        if (!firstName || !lastName) throw new PortalError('invalid-data', 'First name and last name are required.')

        const codeRef = profile.connectionCode ? doc(firestore, 'connectionCodes', profile.connectionCode) : null
        const codeSnapshot = codeRef ? await transaction.get(codeRef) : null

        transaction.update(profileRef, {
          firstName,
          middleName,
          lastName,
          phoneNumber: phoneNumber.data,
          ...(suffix === undefined ? {} : { suffix: suffix || deleteField() }),
        })
        if (codeRef && codeSnapshot?.exists()) {
          transaction.update(codeRef, { displayName: fullName({ firstName, middleName, lastName, suffix: suffix ?? profile.suffix }) })
        }
      })
    } catch (error) {
      throw toPortalError(error, 'Your profile could not be updated.')
    }
  },
}
