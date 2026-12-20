package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure

// The attempt owns the entire binding, including stop confirmation in its finally block.
internal fun recoverVerification(checkpoint: () -> Unit, onRetry: (Hint) -> Unit = {},
                                 attempt: (() -> Unit) -> Long): Long {
    var received = false
    checkpoint()
    try {
        return attempt { received = true }
    } catch (error: ModelFailure) {
        if (received || error.reason !in setOf(Hint.WORKER_DIED, Hint.WORKER_LOST)) throw error
        checkpoint()
        onRetry(error.reason)
    }
    checkpoint()
    return attempt {}
}

internal fun workerExitHint(reason: Int?): Hint = when (reason) {
    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> Hint.WORKER_LOW_MEMORY
    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> Hint.WORKER_NATIVE_CRASH
    android.app.ApplicationExitInfo.REASON_CRASH -> Hint.WORKER_CRASH
    else -> Hint.WORKER_DIED
}
