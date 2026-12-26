package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.gpu.VulkanInfo
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionService
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.SessionPhase
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal object RuntimeReview {
    data class Limit(val key: String, val before: Int, val after: Int, val restoring: Boolean)

    // Device-level observations only. A configured driver and advertised capabilities do
    // not prove which GPU renderer a Windows game is actually using.
    internal fun deviceObservations(context: Context, korean: Boolean = false): String {
        val build=android.os.Build.VERSION.SDK_INT
        fun clean(s: String?) = s.orEmpty().filter {
            it.isLetterOrDigit() || it in " ._-"
        }.take(36).trim().ifEmpty { "unknown" }
        val soc=if (build>=31) clean(android.os.Build.SOC_MANUFACTURER)+" "+clean(android.os.Build.SOC_MODEL) else "unknown"
        val memory=android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(memory)
        val thermal=if (build>=29) runCatching {
            context.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus
        }.getOrNull() else null
        val metrics=context.resources.displayMetrics
        val display=runCatching { context.getSystemService(android.hardware.display.DisplayManager::class.java)
            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY) }.getOrNull()
        val hz=display?.refreshRate?.takeIf { it.isFinite() && it>0f }?.toInt()?.toString() ?: "unknown"
        val vulkan=runCatching { context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) }
            .getOrNull()?.toString() ?: "unknown"
        val total=memory.totalMem.takeIf { it>0 }?.div(1048576)?.toString() ?: "unknown"
        val free=memory.availMem.takeIf { it>0 }?.div(1048576)?.toString() ?: "unknown"
        if (korean) return "Android SDK $build · SoC $soc · CPU 사용 가능 ${Runtime.getRuntime().availableProcessors()}개 · " +
            "RAM 여유 $free / 전체 $total MiB · 화면 ${metrics.widthPixels}×${metrics.heightPixels}, $hz Hz · " +
            "Vulkan 지원 표시 $vulkan · 실제 GPU 렌더러 미확인 · 발열 상태 ${thermal ?: "미확인"} (온도 아님)."
        return "Android SDK $build, SoC $soc, CPU available ${Runtime.getRuntime().availableProcessors()} cores, " +
            "RAM free $free/total $total MiB, window ${metrics.widthPixels}x${metrics.heightPixels}, screen $hz Hz, " +
            "Vulkan advertised=$vulkan, GPU renderer unknown, thermal status ${thermal ?: "unknown"} (not degrees)."
    }

    fun evidence(context: Context, gameId: String?): GraphicsRunEvidence {
        val screen = context.resources.displayMetrics
        val panel = maxOf(screen.widthPixels, screen.heightPixels) to minOf(screen.widthPixels, screen.heightPixels)
        val mode = SessionService.MODE_RUN
        val key = SessionPrefs.fpsLimitKey(mode, gameId)
        val fps = key?.let { SessionPrefs.savedFpsLimit(context, it) }
        val config = runCatching { GameEnvironmentStore.inspect(context) }.getOrNull()
        val vk = runCatching { VulkanInfo.query() }.getOrDefault(emptyMap())
        return GraphicsRunEvidence.from(gameId,config,fps,vk,SessionPrefs.gpuDriverMode(context),
            SessionPrefs.androidDriver(context),SessionPrefs.linuxDriver(context),
            SessionPrefs.resolutionChoice(context,mode,panel))
    }

    // Prioritize device observations for memory-constrained recommendation requests; UI still shows full evidence.
    fun compactOptimization(context: Context, profile: GraphicsRunEvidence): String =
        deviceObservations(context) + " Android Vulkan GPU=${profile.gpu}; saved res=${profile.resolution}, " +
            "global res=${profile.globalResolution}, FPS cap=${profile.cap ?: "unknown"} (not measured)."

    fun inspect(context: Context, gameId: String?, prefix: File?,
                profile: GraphicsRunEvidence = evidence(context,gameId)): String {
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
        return profile.prompt() + deviceObservations(context) +
            " bridgeProtonDxvk=${SessionPrefs.bridgeProtonDxvk(context)}, Prefix DLL names only: $hints"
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
