package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.core.GameResolution.Fixed
import com.droiddeck.launcher.session.GameEnvironmentStore
import com.droiddeck.launcher.session.NoSteamLaunch
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import org.json.JSONObject

/** One private journal per Steam profile. The first snapshot survives every subsequent goal. */
internal object ArenaBundle {
    private const val scope = "2200"
    private val hd = Fixed(1280,720)
    private val full = Fixed(1920,1080)
    private fun journal(dir: File) = File(dir,"arena-2200-v1.json")
    fun active(dir: File) = Files.exists(journal(dir).toPath(), NOFOLLOW_LINKS)

    interface Launcher {
        fun read(): Fixed
        fun write(size: Fixed)
    }

    fun launcher(context: Context) = object : Launcher {
        override fun read(): Fixed {
            val config = GameEnvironmentStore.inspect(context)
            check(GameEnvironment.gameNoSteam(config,scope))
            val size = GameEnvironment.gameResolution(config,scope) as Fixed
            check(NoSteamLaunch.resolution(config,scope,1920 to 1080) == (size.width to size.height))
            return size
        }
        override fun write(size: Fixed) {
            val before = GameEnvironmentStore.inspect(context)
            val expected = GameEnvironment.withGameResolution(before,scope,size)
            GameEnvironmentStore.setGameResolution(context,scope,size)
            check(GameEnvironmentStore.inspect(context) == expected)
            check(GameEnvironmentStore.publishedResolution(context,scope) == size)
        }
    }

    data class Snapshot(val cfg: String, val size: Fixed)
    data class Plan(val root: String, val original: Snapshot, val before: Snapshot, val after: Snapshot,
                    val goal: GraphicsGoal?, val changes: String, val revision: String?, val recovery: Boolean)

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun save(file: File, text: String) {
        val tmp = File.createTempFile("arena-", ".tmp", file.parentFile)
        try {
            tmp.outputStream().use { it.write(text.toByteArray()); it.fd.sync() }
            Files.move(tmp.toPath(),file.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    private fun record(plan: Plan, pending: Boolean): String {
        val body = JSONObject().put("revision",java.util.UUID.randomUUID().toString())
            .put("root",plan.root).put("original",plan.original.cfg)
            .put("width",plan.original.size.width).put("cfg",hash(plan.after.cfg))
            .put("target",plan.after.size.width)
        if (pending) body.put("previous",hash(plan.before.cfg)).put("oldWidth",plan.before.size.width)
        return hash(body.toString()) + "\n" + body
    }

    private fun readJournal(dir: File): Pair<JSONObject, String>? {
        if (!active(dir)) return null
        val file = journal(dir)
        require(Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1..8000000)
        val raw = file.readText()
        val data = raw.substringAfter('\n')
        check(hash(data) == raw.substringBefore('\n'))
        return JSONObject(data) to raw
    }

    fun pending(root: File, dir: File): Boolean = synchronized(GameEnvironmentStore) {
        val body = readJournal(dir)?.first ?: return false
        body.has("previous") && body.getString("root") == root.canonicalPath
    }

    fun choices(root: File, dir: File, id: Int?, launcher: Launcher): List<Plan> = synchronized(GameEnvironmentStore) {
        require(id == 2200 && Files.isRegularFile(File(root,"Quake3.exe").toPath(),NOFOLLOW_LINKS))
        val file = GamePatchStore.source(root,ArenaGraphics.path)
        require(file.canWrite() && file.parentFile!!.canWrite() &&
            !Files.exists(File(file.parentFile,"autoexec.cfg").toPath(),NOFOLLOW_LINKS))
        val cfg = GamePatchStore.readTarget(file).toString(Charsets.ISO_8859_1)
        val size = launcher.read()
        require(size == hd || size == full)
        val before = Snapshot(cfg,size)
        val path = root.canonicalPath
        val entry = readJournal(dir)
        val body = entry?.first
        val recovery = body?.has("previous") == true
        if (body != null) {
            check(body.getString("root") == path)
            check(hash(cfg) in listOf(body.getString("cfg"),body.optString("previous")))
            check(size.width in listOf(body.getInt("target"),body.optInt("oldWidth")))
        }
        val original = if (body == null) before else Snapshot(body.getString("original"),
            listOf(hd,full).single { it.width == body.getInt("width") })
        val revision = entry?.second?.let(::hash)
        fun plan(game: ArenaGraphics.Plan, target: Fixed, goal: GraphicsGoal?) =
            Plan(path,original,before,Snapshot(game.after,target),goal,
                game.changes + "\nProton · ${size.width}×${size.height} → ${target.width}×${target.height}",revision,recovery)
        buildList {
            if (body != null) {
                val restore = ArenaGraphics.propose(root,dir,cfg,false,GraphicsGoal.PERFORMANCE,original.cfg,combined = true)
                add(plan(restore,original.size,null))
            }
            if (!recovery) {
                val goal = if (size == full) GraphicsGoal.PERFORMANCE else GraphicsGoal.QUALITY
                val game = runCatching { ArenaGraphics.propose(root,dir,cfg,false,goal,combined = true) }.getOrNull()
                if (game != null && (body == null || game.after != original.cfg || size == original.size))
                    add(plan(game,if (size == full) hd else full,goal))
                if (size == full) {
                    val balanced = runCatching {
                        ArenaGraphics.propose(root,dir,cfg,false,GraphicsGoal.BALANCED,balancedDownscale = true,combined = true)
                    }.getOrNull()
                    if (balanced != null && (balanced.after != original.cfg || original.size != hd))
                        add(plan(balanced,hd,GraphicsGoal.BALANCED))
                }
            }
        }
    }

    fun apply(root: File, dir: File, id: Int?, launcher: Launcher, approved: Plan) =
        synchronized(SessionState.startLock) {
            check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE,SessionPhase.FAILED))
            synchronized(GameEnvironmentStore) {
                synchronized(GamePatchStore) {
                    check(approved in choices(root,dir,id,launcher))
                    val file = journal(dir)
                    val prior = readJournal(dir)?.second
                    check(prior?.let(::hash) == approved.revision)
                    val from = approved.before
                    val to = approved.after
                    fun current() = GamePatchStore.readTarget(GamePatchStore.source(root,ArenaGraphics.path))
                        .toString(Charsets.ISO_8859_1)
                    val pending = record(approved,true)
                    save(file,pending)
                    var attempted = false
                    try {
                        if (from.cfg != to.cfg) GamePatchStore.replaceArena(root,from.cfg,to.cfg)
                        check(launcher.read() == from.size)
                        // Recovery may be reopening a private save interrupted before guest publication.
                        attempted = true
                        launcher.write(to.size)
                        check(launcher.read() == to.size && current() == to.cfg)
                        check(readJournal(dir)?.second == pending)
                        if (approved.goal == null) Files.delete(file.toPath()) else save(file,record(approved,false))
                    } catch (failure: Exception) {
                        // Each store may fail independently. Keep the pending journal unless both agree.
                        var clean = true
                        fun compensate(action: () -> Unit) {
                            try { action() } catch (rollback: Exception) {
                                clean = false
                                if (failure !== rollback) failure.addSuppressed(rollback)
                            }
                        }
                        compensate {
                            if (from.cfg != to.cfg && current() == to.cfg)
                                GamePatchStore.replaceArena(root,to.cfg,from.cfg)
                            check(current() == from.cfg)
                        }
                        compensate {
                            if (attempted && launcher.read() == to.size) launcher.write(from.size)
                            check(launcher.read() == from.size)
                        }
                        if (clean) compensate {
                            check(readJournal(dir)?.second == pending)
                            if (prior == null) Files.delete(file.toPath()) else save(file,prior)
                        }
                        throw failure
                    }
                    Unit
                }
            }
        }
}
