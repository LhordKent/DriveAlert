import type { Timestamp } from 'firebase/firestore'

export function formatDateTime(value: Timestamp | null | undefined, fallback = 'Not available'): string {
  if (!value) return fallback
  return dateTimeFormatter().format(value.toDate())
}

export function dateTimeFormatter(locale?: string, timeZone?: string): Intl.DateTimeFormat {
  return new Intl.DateTimeFormat(locale, {
    dateStyle: 'medium',
    timeStyle: 'short',
    hourCycle: 'h12',
    timeZone,
  })
}

export function formatRelativeTime(value: Timestamp | null | undefined, now = Date.now()): string {
  if (!value) return 'No shared activity yet'
  const difference = value.toMillis() - now
  const absolute = Math.abs(difference)
  const units: Array<[Intl.RelativeTimeFormatUnit, number]> = [
    ['day', 86_400_000],
    ['hour', 3_600_000],
    ['minute', 60_000],
  ]
  const [unit, milliseconds] = units.find(([, size]) => absolute >= size) ?? ['minute', 60_000]
  return new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' }).format(Math.round(difference / milliseconds), unit)
}
