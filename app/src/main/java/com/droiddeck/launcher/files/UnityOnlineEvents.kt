package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.session.AppEventLog

/** Persist only fixed local event labels. Never persist a path, raw exception, or game text. */
internal object UnityOnlineEvents {
    fun hint(failure: Throwable?): AppEventLog.Hint = when (failure) {
        is OnlineFailure -> when (failure.stage) {
            OnlineStage.CONSENT -> AppEventLog.Hint.ON_CONSENT
            OnlineStage.SESSION -> AppEventLog.Hint.ON_SESSION
            OnlineStage.STALE -> AppEventLog.Hint.ON_STALE
            OnlineStage.DOWNLOAD -> AppEventLog.Hint.ON_DOWNLOAD
            OnlineStage.ZIP -> AppEventLog.Hint.ON_ZIP
            OnlineStage.PLUGIN -> AppEventLog.Hint.ON_PLUGIN
            OnlineStage.CONFIG -> AppEventLog.Hint.ON_CONFIG
            OnlineStage.JOURNAL -> AppEventLog.Hint.ON_JOURNAL
            OnlineStage.RECEIPT -> AppEventLog.Hint.ON_RECEIPT
            OnlineStage.RECOVERY -> AppEventLog.Hint.ON_RECOVERY
        }
        is UnityRelease.Failure -> AppEventLog.Hint.ON_DOWNLOAD
        is UnitySetup.Blocked -> AppEventLog.Hint.ON_PLUGIN
        null -> AppEventLog.Hint.NONE
        else -> AppEventLog.hint(failure)
    }

    fun record(context: Context, step: AppEventLog.Step, result: AppEventLog.Result, failure: Throwable? = null) {
        require(step in setOf(AppEventLog.Step.ONLINE_REVIEW, AppEventLog.Step.ONLINE_CHANGE, AppEventLog.Step.ONLINE_RECOVERY))
        AppEventLog.record(context, AppEventLog.Work.XUNITY, step, result, hint(failure))
    }
}
