export const usingEmulators = import.meta.env.VITE_USE_FIREBASE_EMULATORS === 'true' || import.meta.env.MODE === 'test'

export const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY || (usingEmulators ? 'demo-key' : ''),
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || (usingEmulators ? 'drivealert-lhordkent.firebaseapp.com' : ''),
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID || (usingEmulators ? 'drivealert-lhordkent' : ''),
  storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET || (usingEmulators ? 'drivealert-lhordkent.firebasestorage.app' : ''),
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID || (usingEmulators ? 'demo-sender' : ''),
  appId: import.meta.env.VITE_FIREBASE_APP_ID || (usingEmulators ? 'demo-web-app' : ''),
}
