package com.lhordkent.drivealert.monitoring

import com.lhordkent.drivealert.postauth.VisibleSign

/** Reminders are delivery requests, never new detection events. Updated only from valid observations. */
internal class PersistentWarningRepeater {
    // One speaker and one cadence, including when overlapping signs change.
    private var nextReminderAtMs: Long? = null

    fun reset() { nextReminderAtMs = null }

    fun update(nowMs: Long, confirmedSigns: Set<VisibleSign>): Set<VisibleSign> {
        if (confirmedSigns.isEmpty()) {
            reset()
            return emptySet()
        }
        val due = nextReminderAtMs
        if (due != null && nowMs < due) return emptySet()
        warningActivated(nowMs)
        return if (due == null) emptySet() else confirmedSigns
    }

    fun warningActivated(nowMs: Long) {
        nextReminderAtMs = nowMs + ALARM_INTERVAL_MS
    }

    fun speakerAccepted(nowMs: Long, minimumDelayMs: Long) {
        require(minimumDelayMs >= 0L)
        nextReminderAtMs = nextReminderAtMs?.let { maxOf(it, nowMs + minimumDelayMs) }
    }
}

internal const val ALARM_INTERVAL_MS = 2_300L
