package com.droiddeck.launcher.update
import android.util.Log
import org.json.JSONObject

internal object PreviewSource { fun clearAuthorizationCache() = Unit }
internal object Probe {
    const val real = "https://github.com"
    @Volatile var origin = real
    class PollObserved : RuntimeException()
    fun trace(label: String) { Log.i("DDProbe", label) }
    fun http(status: Int) { trace(if (origin == real) "provider HTTP $status" else "fixture HTTP $status") }
    fun body(stage: GitHubPreviewLogin.Stage, json: JSONObject) {
        if (origin == real && stage == GitHubPreviewLogin.Stage.POLL) {
            if (json.opt("error") == "authorization_pending") trace("provider pending observed")
            else trace("provider non-pending, stopped")
            throw PollObserved()
        }
    }
    fun transport(e: java.io.IOException) {
        trace("transport " + e.javaClass.simpleName + " cause " + e.cause?.javaClass?.simpleName)
    }
}
