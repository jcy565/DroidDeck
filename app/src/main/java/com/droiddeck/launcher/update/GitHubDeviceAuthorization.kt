package com.droiddeck.launcher.update

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A single in-process, app-owned device authorization. Navigation and Activity
 * recreation must not cancel a pending GitHub approval. No device code or
 * credential is restored from a Bundle, displayed in logs or sent to another app.
 * All controller methods and callbacks run on its owning (main) dispatcher.
 */
internal class GitHubDeviceAuthorization(
    private val scope: CoroutineScope,
    private val begin: suspend () -> GitHubPreviewLogin.Code,
    private val finish: suspend (GitHubPreviewLogin.Code, suspend (GitHubPreviewLogin.Reason?) -> Unit) -> GitHubPreviewLogin.Credential,
    private val save: suspend (GitHubPreviewLogin.Credential) -> Unit,
) {
    data class State(
        val busy: Boolean = false,
        val userCode: String? = null,
        val saving: Boolean = false,
        val message: String = "",
        val revision: Int = 0,
    )

    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private var generation = 0
    private var job: Job? = null

    fun start() {
        if (mutable.value.busy) return
        val owner = ++generation
        val revision = mutable.value.revision
        mutable.value = State(busy = true, revision = revision)
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val challenge = begin()
                ensureActive()
                if (owner != generation) return@launch
                mutable.value = State(true, challenge.user, message =
                    "GitHub에서 승인하면 자동으로 연결돼요.", revision = revision)
                val credential = finish(challenge) { reason ->
                    if (owner == generation) mutable.value = mutable.value.copy(
                        message = if (reason == null) "GitHub에서 승인하면 자동으로 연결돼요."
                        else "GitHub [POLL/${reason.name}] 같은 코드로 다시 확인하고 있어요.")
                }
                ensureActive()
                if (owner != generation) return@launch
                // The storage commit is atomic and cannot be cancelled midway.
                mutable.value = mutable.value.copy(saving = true, userCode = null,
                    message = "GitHub 연결 정보를 저장하고 있어요.")
                save(credential)
                ensureActive()
                if (owner == generation) mutable.value = State(
                    message = "GitHub에 연결했어요. Preview 확인을 누르세요.",
                    revision = revision + 1)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: GitHubPreviewLogin.Failure) {
                if (owner == generation) mutable.value = State(message = failure.notice, revision = revision + 1)
            } catch (_: Exception) {
                if (owner == generation) mutable.value = State(
                    message = "GitHub 연결 상태를 확인하지 못했어요. Preview 화면을 다시 확인하세요.",
                    revision = revision + 1)
            } finally {
                if (owner == generation) {
                    job = null
                    if (mutable.value.busy) mutable.value = State(revision = revision + 1)
                }
            }
        }
        job = task
        task.start()
    }

    fun cancel() {
        val current = mutable.value
        if (!current.busy || current.saving) return
        ++generation
        job?.cancel()
        job = null
        mutable.value = State(message = "GitHub 연결을 취소했어요.", revision = current.revision + 1)
    }

    fun clearNotice() {
        if (!mutable.value.busy) mutable.value = mutable.value.copy(message = "")
    }
}

internal object GitHubPreviewLoginSession {
    private var instance: GitHubDeviceAuthorization? = null

    @Synchronized fun get(context: Context): GitHubDeviceAuthorization {
        val app = context.applicationContext
        return instance ?: GitHubDeviceAuthorization(
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            begin = { withContext(Dispatchers.IO) { GitHubPreviewLogin.begin() } },
            finish = { challenge, onRetry ->
                withContext(Dispatchers.IO) {
                    GitHubPreviewLogin.finish(challenge) { reason ->
                        withContext(Dispatchers.Main.immediate) { onRetry(reason) }
                    }
                }
            },
            save = { credential ->
                withContext(Dispatchers.IO) {
                    GitHubPreviewLogin.save(app, credential)
                    PreviewSource.clearAuthorizationCache()
                }
            }
        ).also { instance = it }
    }
}
