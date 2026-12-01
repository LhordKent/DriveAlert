export const notificationWorkerOrigin = import.meta.env.VITE_NOTIFICATION_WORKER_URL ||
  (import.meta.env.VITE_USE_FIREBASE_EMULATORS === 'true' || import.meta.env.MODE === 'test'
    ? 'http://127.0.0.1:8787'
    : 'https://drivealert-notifications.drivealert-notification-worker.workers.dev')
