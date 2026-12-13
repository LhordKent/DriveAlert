import { getApp, getApps, initializeApp } from 'firebase/app'
import { connectAuthEmulator, getAuth } from 'firebase/auth'
import { connectFirestoreEmulator, initializeFirestore, memoryLocalCache } from 'firebase/firestore'
import { firebaseConfig, usingEmulators } from './config'

const missingConfig = Object.entries(firebaseConfig).filter(([, value]) => !value).map(([key]) => key)
if (missingConfig.length > 0) {
  throw new Error(`Missing Firebase web configuration: ${missingConfig.join(', ')}. Copy .env.example to .env.local and provide the existing project's Web App values.`)
}

const app = getApps().length > 0 ? getApp() : initializeApp(firebaseConfig)

export const auth = getAuth(app)
export const firestore = initializeFirestore(app, { localCache: memoryLocalCache() })

if (usingEmulators) {
  connectAuthEmulator(auth, `http://127.0.0.1:${import.meta.env.VITE_AUTH_EMULATOR_PORT || 9099}`, { disableWarnings: true })
  connectFirestoreEmulator(firestore, '127.0.0.1', Number(import.meta.env.VITE_FIRESTORE_EMULATOR_PORT || 8080))
}
