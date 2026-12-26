package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.frontend.AddedGames
import com.droiddeck.launcher.frontend.SteamLaunchOptions
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File

/** The documented BepInEx Proton override, applied only to a reviewed game profile.
 * Never replace a shared or existing per-game DLL list. Keep ownership separate
 * from the installation receipt so restoring cannot remove a pre-existing value. */
internal object UnityLoaderProfile {
    internal const val KEY = "WINEDLLOVERRIDES"
    internal const val VALUE = "winhttp.dll=n,b"
    // Keep the loader request separate from the DLL list: the guest merges it
    // after normal game/shared/engine settings have been resolved.
    internal const val REQUEST = "DROIDDECK_XUNITY_LOADER"
    private const val ENABLED = "1"

    enum class Reason(val explanation: String) {
        SESSION("게임과 실행 세션을 종료한 뒤 다시 시도하세요."),
        SCOPE("이 게임의 등록된 실행 프로필을 확인하지 못했어요. 라이브러리를 새로고침하세요."),
        ROUTE("Steam에서 변경한 실행 경로가 있어 기존 설정을 보존했어요."),
        LAUNCH("사용자 지정 실행 옵션에 DLL 설정이 있어 변경하지 않았어요."),
        FILES("설치 경로 또는 파일을 확인하지 못했어요."),
        RECEIPT("이 게임의 완료된 DroidDeck 설치 기록이 없거나 지원하는 로더 설치 기록이 아니에요."),
        RECOVERY("중단된 설치 또는 온라인 번역 설정 복구 기록이 있어 로더를 변경하지 않았어요."),
        CONFIG("번역 설정의 언어 또는 온라인 번역 값이 설치 기록과 맞지 않거나 파일을 읽지 못했어요."),
        BINARY("설치한 공식 DLL 또는 로더 파일이 없거나 원본과 달라요."),
        LAYOUT("설치 폴더 구성에 예상하지 못한 파일 또는 누락이 있어요."),
        DLL("기존 winhttp 설정과 충돌하거나 DLL 목록 형식을 확인할 수 없어 그대로 보존했어요."),
        OWNER("이전에 저장된 로더 설정과 현재 게임의 기록이 일치하지 않아요."),
        STORE("실행 프로필의 저장 결과를 확인하지 못했어요. 실행 설정을 확인하세요."),
    }
    class Blocked(val reason: Reason, val evidence: String? = null) : IllegalStateException("DD-XUNITY-PROFILE-${reason.name}") {
        val userText get() = "${reason.explanation} [DD-XUNITY-PROFILE-${reason.name}]" +
            (evidence?.let { "\n확인한 관리 파일: " + it } ?: "")
    }
    private fun guard(condition: Boolean, reason: Reason) {
        if (!condition) throw Blocked(reason)
    }

    // Only the documented, unambiguous subset is accepted. Unknown syntax or
    // an explicit conflicting winhttp rule must not be silently overridden.
    private fun compatible(value: String): Boolean {
        var seen = false
        for (entry in value.split(';').filter { it.isNotBlank() }) {
            val fields = entry.split('=')
            if (fields.size != 2) return false
            val names = fields[0].split(',').map { it.trim().lowercase(java.util.Locale.ROOT) }
            if (names.any { !it.matches(Regex("[a-z0-9_.-]+")) }) return false
            val modes = fields[1].split(',').joinToString(",") { it.trim().lowercase(java.util.Locale.ROOT) }
            if (!modes.matches(Regex("(?:|d|(?:n|b|native|builtin)(?:,(?:n|b|native|builtin))?)"))) return false
            if (names.any { it == "winhttp" || it == "winhttp.dll" }) {
                if (seen || modes !in setOf("n,b", "native,builtin")) return false
                seen = true
            }
        }
        return seen || value.length + (if (value.isNotEmpty() && !value.endsWith(';')) 1 else 0) + VALUE.length <= 8192
    }

    internal fun next(config: GameEnvironment.Config, scope: String, restoring: Boolean, legacy: Boolean = false): GameEnvironment.Config {
        guard(scope.isNotEmpty() && GameEnvironment.validScope(scope), Reason.SCOPE)
        val entries = config.entries(scope)
        if (restoring) {
            val key = if (legacy) KEY else REQUEST
            val value = if (legacy) VALUE else ENABLED
            guard(key !in entries || entries[key] == value, Reason.OWNER)
            return config.withEntries(scope, entries - key)
        }
        guard(!legacy && REQUEST !in entries && REQUEST !in config.shared, Reason.OWNER)
        val existing = if (KEY in entries) entries else config.shared
        if (KEY in existing) guard(existing[KEY]?.let(::compatible) == true, Reason.DLL)
        return config.withEntries(scope, entries + (REQUEST to ENABLED))
    }

    private fun prefs(context: Context) = context.getSharedPreferences("ai-xunity-loader-v1", Context.MODE_PRIVATE)
    private fun rootKey(context: Context, root: File): String =
        UnityRelease.sha(UnitySetup.resolve(root, context.filesDir).path.toByteArray(Charsets.UTF_8))

    fun owned(context: Context, root: File, scope: String): Boolean {
        require(scope.isNotEmpty() && GameEnvironment.validScope(scope))
        val identity = rootKey(context, root)
        val owner = prefs(context).getString(scope, null)
        return owner == identity || owner == "v2:$identity"
    }

    private fun verifyScope(context: Context, root: File, scope: String) {
        guard(scope.isNotEmpty() && GameEnvironment.validScope(scope), Reason.SCOPE)
        val id = scope.toLong()
        if (id >= 0x80000000L) {
            val settings = context.getSharedPreferences("session", Context.MODE_PRIVATE)
            val keys = settings.all.filter { it.key.startsWith("addedAppId:") &&
                (it.value as? Long)?.and(0xffffffffL) == id }.keys
            val recorded = keys.singleOrNull()?.removePrefix("addedAppId:")
                ?: throw Blocked(Reason.SCOPE)
            val sameRoot = runCatching {
                UnitySetup.resolve(File(recorded), context.filesDir) == UnitySetup.resolve(root, context.filesDir)
            }.getOrDefault(false)
            guard(sameRoot, Reason.SCOPE)
            when (AddedGames.loaderRoute(context, id)) {
                AddedGames.LoaderRoute.UNCHANGED -> Unit
                AddedGames.LoaderRoute.ROUTE -> throw Blocked(Reason.ROUTE)
                AddedGames.LoaderRoute.LAUNCH -> throw Blocked(Reason.LAUNCH)
            }
            guard(!SessionPrefs.addedGameLaunch(context, recorded).contains(KEY, ignoreCase = true), Reason.LAUNCH)
        } else {
            // Existing custom launch options are not overwritten by the app.
            val options = SteamLaunchOptions.current(context, id.toInt()) ?: throw Blocked(Reason.SCOPE)
            guard(!options.contains(KEY, ignoreCase = true), Reason.LAUNCH)
        }
    }

    fun apply(context: Context, root: File, scope: String, restoring: Boolean,
              beforeWrite: () -> Unit = {}) = synchronized(SessionState.startLock) {
        guard(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED), Reason.SESSION)
        synchronized(GameEnvironmentStore) {
            val identity = rootKey(context, root)
            val prefs = prefs(context)
            val owner = prefs.getString(scope, null)
            val record = "v2:$identity"
            guard(if (restoring) owner == identity || owner == record else owner == null, Reason.OWNER)
            val legacy = restoring && owner == identity
            val key = if (legacy) KEY else REQUEST
            if (!restoring) {
                verifyScope(context, root, scope)
                try { UnitySetup.reviewLoader(root, context.filesDir) }
                catch (e: UnitySetup.LoaderFailure) {
                    throw Blocked(Reason.valueOf(e.issue.name),e.evidence)
                } catch (e: java.util.concurrent.CancellationException) { throw e }
                  catch (_: Exception) { throw Blocked(Reason.FILES) }
            }
            val original = try { GameEnvironmentStore.inspect(context) }
                catch (_: Exception) { throw Blocked(Reason.STORE) }
            val changed = next(original, scope, restoring, legacy)
            beforeWrite()
            if (!restoring) guard(prefs.edit().putString(scope, record).commit(), Reason.STORE)
            fun write(config: GameEnvironment.Config) {
                GameEnvironmentStore.save(context, config)
                check(GameEnvironmentStore.inspect(context) == config)
                val expected = config.entries(scope)
                val published = GameEnvironmentStore.publishedEntries(context, scope)
                check(published.containsKey(key) == expected.containsKey(key) && published[key] == expected[key])
            }
            try {
                write(changed)
                if (restoring) check(prefs.edit().remove(scope).commit())
            } catch (failure: Exception) {
                try {
                    write(original)
                    // Preserve a recovery record unless the original state was verified.
                    check(if (restoring) prefs.edit().putString(scope, owner).commit()
                        else prefs.edit().remove(scope).commit())
                } catch (rollback: Exception) { if (rollback !== failure) failure.addSuppressed(rollback) }
                throw Blocked(Reason.STORE).also { it.addSuppressed(failure) }
            }
        }
    }
}
