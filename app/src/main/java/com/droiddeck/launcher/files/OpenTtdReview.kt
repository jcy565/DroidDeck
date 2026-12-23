package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.core.GameResolution.Fixed
import com.droiddeck.launcher.files.OpenTtdConfig.Mode
import com.droiddeck.launcher.frontend.AddedGames
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.NoSteamLaunch
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.util.UUID

internal object OpenTtdReview {
    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private fun Mode.fixed() = Fixed(width,height)
    data class Plan(val root: String, val scope: String, val digest: String, val before: Mode,
                    val launcher: Mode, val target: Mode, val backup: String?) {
        val restoring get() = backup != null
        val label get() = if (restoring) "OpenTTD · 통합 복원 검토"
            else if (target == Mode.LIGHT) "OpenTTD · 부하 절감 검토" else "OpenTTD · 화질 우선 검토"
    }

    private fun checkProfile(context: Context, root: File, scope: String, gameId: String?) {
        val id = scope.toLong()
        require(id in 0x80000000L..0xffffffffL && scope == id.toString())
        require(gameId == java.lang.Long.toUnsignedString((id shl 32) or 0x02000000L))
        val prefs = context.getSharedPreferences("session",Context.MODE_PRIVATE)
        require(prefs.all.filter { it.key.startsWith("addedAppId:") && (it.value as? Long)?.and(0xffffffffL) == id }.keys == setOf("addedAppId:${root.path}"))
        require(!AddedGames.hasSteamOverride(context,id))
        require(!Files.exists(File(root,".droiddeck-store.json").toPath(),NOFOLLOW_LINKS))
        val exe = File(root,"openttd.exe")
        require(root.absoluteFile == root.canonicalFile && Files.isRegularFile(exe.toPath(),NOFOLLOW_LINKS))
        val files = requireNotNull(root.list())
        require(files.count { it.equals(exe.name,true) } == 1 && files.count { it.equals(OpenTtdConfig.FILE,true) } == 1)
        require(SessionPrefs.addedGameExe(context,root.path) == exe.path)
        require(SessionPrefs.addedGameStartIn(context,root.path).isEmpty())
        require(SessionPrefs.addedGameLaunch(context,root.path) == "-c openttd.cfg")
    }

    private fun size(context: Context, scope: String): Mode {
        val settings = GameEnvironmentStore.inspect(context)
        require(GameEnvironment.gameNoSteam(settings,scope))
        val mode = Mode.entries.single { it.fixed() == GameEnvironment.gameResolution(settings,scope) }
        require(NoSteamLaunch.resolution(settings,scope,1920 to 1080) == (mode.width to mode.height))
        return mode
    }

    private fun setSize(context: Context, scope: String, mode: Mode) {
        val expected = GameEnvironment.withGameResolution(GameEnvironmentStore.inspect(context),scope,mode.fixed())
        GameEnvironmentStore.setGameResolution(context,scope,mode.fixed())
        check(GameEnvironmentStore.inspect(context) == expected)
        check(GameEnvironmentStore.publishedResolution(context,scope) == mode.fixed())
    }

    private fun read(root: File): String {
        val file = GamePatchStore.source(root,OpenTtdConfig.FILE)
        require(file.length() in 1..262144 && file.canWrite() && root.canWrite())
        return GamePatchStore.readTarget(file).decodeToString(throwOnInvalidSequence = true)
    }

    private fun journal(context: Context, scope: String) = File(context.filesDir,"openttd-$scope.v1")
    private fun save(file: File, state: String?) {
        if (state == null) {
            Files.delete(file.toPath())
            return
        }
        val tmp = File.createTempFile("ttd-", ".tmp", file.parentFile)
        try {
            tmp.outputStream().use { it.write(state.toByteArray()); it.fd.sync() }
            Files.move(tmp.toPath(),file.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    fun preview(context: Context, root: File, scope: String, gameId: String?): Plan = synchronized(GameEnvironmentStore) {
        checkProfile(context,root,scope,gameId)
        val cfg = read(root)
        val window = OpenTtdConfig.parse(cfg)
        val launch = size(context,scope)
        val file = journal(context,scope)
        val prior = if (!Files.exists(file.toPath(),NOFOLLOW_LINKS)) null else {
            require(Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1..512)
            file.readText()
        }
        val target = if (prior == null) {
            require(window.mode == launch && GameEnvironmentStore.publishedResolution(context,scope) == launch.fixed())
            window.mode.other()
        } else {
            val data = prior.split('|')
            require(data.size == 6 && data[0] == hash(root.path) && data[5] == hash(prior.substringBeforeLast('|')))
            val original = Mode.valueOf(data[1])
            require(hash(window.render(original)) == data[2])
            if (data[3] == "saved") {
                require(window.mode == original.other() && launch == window.mode)
                require(GameEnvironmentStore.publishedResolution(context,scope) == launch.fixed())
            } else require(data[3] == "pending")
            original
        }
        Plan(root.path,scope,hash(cfg),window.mode,launch,target,prior)
    }

    fun apply(context: Context, root: File, scope: String, gameId: String?, plan: Plan,
              publish: (Context,String,Mode) -> Unit = ::setSize) = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED))
        synchronized(GameEnvironmentStore) {
            synchronized(GamePatchStore) {
                check(plan == preview(context,root,scope,gameId))
                val before = read(root)
                check(hash(before) == plan.digest)
                val after = OpenTtdConfig.parse(before).render(plan.target)
                val file = journal(context,scope)
                // Exact inverse patch plus whole-file hash. No unrelated config text in the journal.
                fun record(status: String): String {
                    val original = if (plan.restoring) after else before
                    val mode = if (plan.restoring) plan.target else plan.before
                    val body = "${hash(root.path)}|$mode|${hash(original)}|$status|${UUID.randomUUID()}"
                    return "$body|${hash(body)}"
                }
                val pending = record("pending")
                save(file,pending)
                var attempted = false
                try {
                    if (before != after) GamePatchStore.replaceOpenTtd(root,before,after)
                    check(size(context,scope) == plan.launcher)
                    attempted = true
                    publish(context,scope,plan.target)
                    check(read(root) == after && size(context,scope) == plan.target)
                    check(GameEnvironmentStore.publishedResolution(context,scope) == plan.target.fixed())
                    check(file.readText() == pending)
                    save(file,if (plan.restoring) null else record("saved"))
                } catch (error: Exception) {
                    val gameOk = runCatching {
                        if (before != after && read(root) == after) GamePatchStore.replaceOpenTtd(root,after,before)
                        read(root) == before
                    }.getOrDefault(false)
                    val profileOk = runCatching {
                        if (attempted && size(context,scope) in listOf(plan.target,plan.launcher)) setSize(context,scope,plan.launcher)
                        size(context,scope) == plan.launcher
                    }.getOrDefault(false)
                    if (gameOk && profileOk && file.readText() == pending) save(file,plan.backup)
                    throw error
                }
            }
        }
    }
}
