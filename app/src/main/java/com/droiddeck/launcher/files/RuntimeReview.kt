package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionService
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.SessionPhase
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal object RuntimeReview {
    data class Limit(val key: String, val before: Int, val after: Int, val restoring: Boolean)

    fun inspect(context: Context, gameId: String?, prefix: File?): String {
        val screen = context.resources.displayMetrics
        val panel = maxOf(screen.widthPixels, screen.heightPixels) to minOf(screen.widthPixels, screen.heightPixels)
        val mode = SessionService.MODE_RUN
        val key = SessionPrefs.fpsLimitKey(mode, gameId)
        val fps = key?.let { SessionPrefs.savedFpsLimit(context, it) }
        val hints = mutableSetOf<String>()
        if (prefix != null && Files.isDirectory(prefix.toPath(), NOFOLLOW_LINKS)) {
            for (dir in listOf("drive_c/windows/system32", "pfx/drive_c/windows/system32")) {
                for (name in listOf("dxgi.dll","d3d11.dll","d3d12.dll")) {
                    val file = File(prefix, "$dir/$name")
                    if (file.canonicalFile == File(prefix.canonicalFile, "$dir/$name") &&
                        Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)) hints.add(name)
                }
            }
        }
        val memory=android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(memory)
        val thermal=if (android.os.Build.VERSION.SDK_INT>=29) runCatching {
            context.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus
        }.getOrNull() else null
        val sampled=System.currentTimeMillis()
        return "Android at $sampled ms UTC · free RAM ${memory.availMem/1048576} MiB, thermal status ${thermal ?: "unknown"} (not degrees). " +
            "SessionPrefs global RUN: GPU=${SessionPrefs.gpuDriverMode(context)}, " +
            "Android driver=${SessionPrefs.androidDriver(context).take(48)}, Linux=${SessionPrefs.linuxDriver(context).take(48)}, " +
            "resolution=${SessionPrefs.resolutionChoice(context,mode,panel)}, bridgeProtonDxvk=${SessionPrefs.bridgeProtonDxvk(context)}, " +
            "game FPS limit=${fps ?: "unavailable"} (0=off, not measured). Prefix DLL names only: $hints"
    }

    fun preview(context: Context, id: String?, target: Int?): Limit {
        val key = requireNotNull(SessionPrefs.fpsLimitKey(SessionService.MODE_RUN,id)) { "게임 ID 확인 불가" }
        val current = SessionPrefs.savedFpsLimit(context,key)
        val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        val next = if (target == null) {
            checkNotNull(FpsLimitHistory.restoreTarget(current, prefs.getInt("ai.before.$key", -1),
                prefs.getInt("ai.after.$key", -1))) { "복원할 기록이 없거나 게임 설정이 바뀌었습니다." }
        } else {
            require(FpsLimitHistory.canChoose(current, target)) { "같은 값이거나 지원하지 않는 FPS 제한입니다." }
            target
        }
        return Limit(key,current,next,target == null)
    }

    fun apply(context: Context, id: String?, plan: Limit) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED))
        require(preview(context,id,plan.after.takeUnless { plan.restoring }) == plan)
        val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        val beforeKey = "ai.before.${plan.key}"
        val afterKey = "ai.after.${plan.key}"
        val editor = prefs.edit()
        val original = FpsLimitHistory.nextOriginal(plan.before, plan.after,
            prefs.getInt(beforeKey, -1), prefs.getInt(afterKey, -1), plan.restoring)
        if (original == null) editor.remove(beforeKey).remove(afterKey)
        else editor.putInt(beforeKey, original).putInt(afterKey, plan.after)
        if (plan.after == 0) editor.remove(plan.key) else editor.putInt(plan.key,plan.after)
        check(editor.commit() && SessionPrefs.savedFpsLimit(context,plan.key) == plan.after)
    }
}
