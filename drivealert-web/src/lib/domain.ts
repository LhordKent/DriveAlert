import type { DriverRecordState, StageSyncRecord, TrustedContactConnection } from '../models/domain'

export function isIncomingDriverInvitation(connection: TrustedContactConnection, contactUid?: string): boolean {
  return connection.status === 'PENDING' && connection.requestedByUserId === connection.driverUserId
    && connection.trustedContactUserId === contactUid
}

export function isUnreadStageRecord(record: StageSyncRecord, lastViewedAt: DriverRecordState['lastViewedAt']): boolean {
  return record.uploadedAt != null && (lastViewedAt == null || record.uploadedAt.toMillis() > lastViewedAt.toMillis())
}

export function signLabel(sign: string): string {
  const labels: Record<string, string> = {
    PROLONGED_EYE_CLOSURE: 'Prolonged Eye Closure',
    YAWNING: 'Yawning',
    HEAD_NODDING: 'Head Nodding',
  }
  return labels[sign] ?? sign.toLowerCase().replaceAll('_', ' ').replace(/\b\w/g, (character) => character.toUpperCase())
}
