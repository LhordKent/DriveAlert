import { Timestamp } from 'firebase/firestore'
import { describe, expect, it } from 'vitest'
import { dateTimeFormatter, formatDateTime, formatRelativeTime } from '../../src/lib/date'

describe('date formatting', () => {
  it('uses a fallback for missing timestamps', () => expect(formatDateTime(null)).toBe('Not available'))
  it.each([
    ['2026-11-30T16:00:00Z', '12', 'am'],
    ['2026-12-01T04:00:00Z', '12', 'pm'],
    ['2026-12-01T14:25:00Z', '10', 'pm'],
  ])('uses a 12-hour Manila clock even in a 24-hour locale (%s)', (timestamp, hour, period) => {
    const parts = dateTimeFormatter('en-GB', 'Asia/Manila').formatToParts(new Date(timestamp))
    expect(parts).toContainEqual({ type: 'hour', value: hour })
    expect(parts.find(({ type }) => type === 'dayPeriod')?.value.toLowerCase()).toBe(period)
  })
  it('formats relative minutes', () => expect(formatRelativeTime(Timestamp.fromMillis(60_000), 120_000)).toBe('1 minute ago'))
  it('formats relative days', () => expect(formatRelativeTime(Timestamp.fromMillis(0), 172_800_000)).toBe('2 days ago'))
})
