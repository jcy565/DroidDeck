package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.zip.ZipInputStream

internal object UnitySetup {
    const val CONFIG = "BepInEx/config/AutoTranslatorConfig.ini"
    private val baseDirs = listOf("BepInEx/plugins/XUnity.AutoTranslator", "BepInEx/plugins/XUnity.ResourceRedirector")
    private val unsafe = Regex("anti.?cheat|battleye|easyanticheat|multiplayer|online|gameguard|denuvo|xigncode|nprotect|\\beac\\b", RegexOption.IGNORE_CASE)
    // The precise managed EOS SDK assembly is not itself evidence of an online game. Only
    // accept the recognized path and PE/CLR header; explicit offline review is still required.
    private fun storeSdk(path: java.nio.file.Path, root: File): Boolean {
        val relative = root.toPath().relativize(path)
        return relative.nameCount == 3 && relative.getName(0).toString().endsWith("_Data") &&
            relative.getName(1).toString() == "Managed" &&
            validImage(path.toFile(), managed = true) && EosAssembly.matches(path.toFile())
    }
    // EOS's own Unity SDK uses <Game>_Data/StreamingAssets/EOS/EpicOnlineServicesConfig.json.
    // It can be present for storefront sign-in/overlay even without multiplayer.
    // Only this documented location and recognized legacy EOSConfig schema count as
    // SDK evidence. Never log the values (including client credentials), modify the
    // config, or bypass any separate online/protection marker or offline approval.
    private fun storeConfig(path: java.nio.file.Path, root: File): Boolean = runCatching {
        val relative = root.toPath().relativize(path)
        require(relative.nameCount == 4 && relative.getName(0).toString().endsWith("_Data") &&
            relative.getName(1).toString() == "StreamingAssets" &&
            relative.getName(2).toString() == "EOS" &&
            relative.getName(3).toString() == "EpicOnlineServicesConfig.json")
        val source = ContentTransactions.read(path.toFile(),65536).decodeToString(throwOnInvalidSequence = true)
            .removePrefix("\uFEFF")
        val reader = org.json.JSONTokener(source)
        val config = reader.nextValue() as? org.json.JSONObject ?: return@runCatching false
        require(reader.nextClean() == '\u0000')
        val required = setOf("productID","sandboxID","deploymentID","clientID","clientSecret")
        val allowed = required + setOf("productName","productVersion","sandboxDeploymentOverrides","isServer",
            "encryptionKey","platformOptionsFlags","authScopeOptionsFlags","tickBudgetInMilliseconds",
            "taskNetworkTimeoutSeconds","ThreadAffinity_networkWork","ThreadAffinity_storageIO",
            "ThreadAffinity_webSocketIO","ThreadAffinity_P2PIO","ThreadAffinity_HTTPRequestIO","ThreadAffinity_RTCIO",
            "alwaysSendInputToOverlay","initialButtonDelayForOverlay","repeatButtonDelayForOverlay","toggleFriendsButtonCombination")
        require(config.keys().asSequence().toSet().all { it in allowed })
        require(required.all { key -> (config.opt(key) as? String)?.let { it.isNotBlank() && it.length <= 512 } == true })
        require(!config.has("isServer") || config.opt("isServer") == false)
        true
    }.getOrDefault(false)

    enum class BlockReason(val detail: String) {
        FOLDER("등록된 설치 폴더가 없어요. 저장소 연결과 게임 설치 위치를 확인한 뒤 다시 시도하세요."),
        ACCESS("설치 폴더를 읽을 수 없어요. 저장소 접근 권한을 확인하고 다시 시도하세요."),
        ALIAS("설치 경로에 확인되지 않은 연결이 있어요. 실제 게임 폴더를 다시 등록하세요."),
        EPIC("Epic 설치 기록과 선택한 게임 또는 실행 파일이 달라요. 라이브러리를 새로고침한 뒤 다시 시도하세요."),
        IL2CPP("이 게임은 Unity IL2CPP예요. 이 버전의 자동 설치는 Windows x64 Mono만 지원해요."),
        RUNTIME("정식 Windows Unity Mono 게임을 확인하지 못했어요."),
        LINK("게임 폴더에 연결 파일이 있어 자동 설치하지 않아요."),
        SCAN_LIMIT("파일이 너무 많아 안전 검사를 끝내지 못했어요."),
        ONLINE("온라인 또는 보호 구성의 가능성이 있는 파일이 있어 자동 설치하지 않아요."),
        BINARY("Windows 64비트 Unity 실행 파일과 라이브러리를 확인하지 못했어요."),
        MULTIPLE_EXE("게임 실행 파일이 여러 개라 설치 대상을 특정할 수 없어요."),
        COLLISION("기존 로더나 플러그인 파일과 충돌할 수 있어 자동 설치하지 않아요."),
        LOADER("기존 BepInEx가 지원하는 공식 5.4.23.6 파일과 일치하지 않아요."),
        LOG("기존 BepInEx의 정상 실행 기록을 확인하지 못했어요."),
        MODIFIED("설치 기록과 현재 파일이 일치하지 않아요. 기존 파일을 보존했어요."),
    }
    class Blocked(val reason: BlockReason, val evidence: String? = null) : IllegalArgumentException(reason.name) {
        val userText get() = "${reason.detail} [DD-XUNITY-${reason.name}]" +
            evidence?.let { "\n확인한 파일: " + it.filterNot(Char::isISOControl).take(100) }.orEmpty()
    }

    private fun ensure(condition: Boolean, reason: BlockReason) {
        if (!condition) throw Blocked(reason)
    }
    enum class Source(val title: String) { en("영어"), ja("일본어") }
    data class Epic(val id: String, val exe: String)
    data class Plan(val game: File, val source: Source, val removing: Boolean, val google: Boolean,
                    val clean: Boolean = false, val recovering: Boolean = false, val identity: String = "", val epic: Epic? = null,
                    val storeServicePresent: Boolean = false, val executable: String = "") {
        val directories get() = (if (clean) listOf("BepInEx", "BepInEx/core", "BepInEx/config", "BepInEx/plugins")
            else emptyList()) + baseDirs + (if (google) listOf(UnityPins.GOOGLE.substringBeforeLast('/')) else emptyList())
        val plugins get() = if (google) UnityPins.plugin else UnityPins.plugin - UnityPins.GOOGLE
        val config get() = "[Service]\r\nEndpoint=${if (google) "GoogleTranslateV2" else ""}\r\nFallbackEndpoint=\r\n\r\n[General]\r\nLanguage=ko\r\nFromLanguage=${source.name}\r\n"
        val hashes get() = mapOf(CONFIG to UnityRelease.sha(config.toByteArray())) + plugins +
            (if (clean) UnityPins.distribution else emptyMap())
        val files get() = hashes.keys.sortedBy { it == "winhttp.dll" }
    }

    private fun checked(root: File, path: String): File {
        var file = root
        for (name in path.split('/')) {
            require(name.isNotBlank() && name != "." && name != ".." && '\\' !in name && ':' !in name)
            file = File(file, name)
            require(!Files.isSymbolicLink(file.toPath()))
        }
        return file
    }

    private fun matches(file: File, digest: String) =
        Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && file.length() in 1..4_194_304 &&
            UnityRelease.sha(file.readBytes()) == digest

    private fun receipt(files: File, game: File) =
        File(files, "xunity-564-" + UnityRelease.sha(game.canonicalPath.toByteArray()))

    /** Use the same validated registered path as install/review. A permitted app-storage
     * alias is not a different game; arbitrary links still fail closed. */
    fun inspectLaunch(selected: File, files: File): UnityLaunchStatus.Result = runCatching {
        val root = resolve(selected, files)
        val installedAt = launchRecordNotBefore(root, files)
            ?: return UnityLaunchStatus.Result.UNREADABLE
        UnityLaunchStatus.inspect(root, installedAt)
    }.getOrDefault(UnityLaunchStatus.Result.UNREADABLE)

    fun launchRecordNotBefore(root: File, files: File): Long? {
        val plan = installed(root, files) ?: return null
        if (plan.recovering || onlinePending(files,root).exists() || Files.isSymbolicLink(onlinePending(files,root).toPath())) return null
        return Files.getLastModifiedTime(receipt(files, root).toPath(), NOFOLLOW_LINKS)
            .toMillis().takeIf { it > 0 }
    }

    fun installed(root: File, files: File): Plan? {
        val final = receipt(files, root)
        val pending = File(final.path + ".pending")
        // A dangling link or unreadable record is not absence. A pending receipt and
        // a final receipt cannot both be owned by the same completed transaction.
        val present = try { listOf(final,pending).filterNot { Files.notExists(it.toPath(),NOFOLLOW_LINKS) } }
            catch (_: SecurityException) { throw IllegalArgumentException("Unreadable installation record") }
        if (present.isEmpty()) return null
        require(present.size == 1)
        val record = present.single()
        val value = try {
            ContentTransactions.read(record,4).decodeToString(throwOnInvalidSequence = true)
        } catch (_: java.io.IOException) { throw IllegalArgumentException("Unreadable installation record") }
          catch (_: SecurityException) { throw IllegalArgumentException("Unreadable installation record") }
        require(value.matches(Regex("(en|ja)[01]L?")))
        return Plan(root, Source.valueOf(value.take(2)), true, value[2] == '1', value.endsWith("L"), record == pending)
    }

    enum class InstallRecordState { ABSENT, PRESENT, RECOVERING, UNREADABLE }
    data class InstallRecordInspection(val state: InstallRecordState, val error: String = "")
    /** A failed read is not absence. Never expose install or loader actions for
     * an unreadable record or an unvalidated registered game path. */
    fun inspectInstallRecord(selected: File, files: File): InstallRecordInspection {
        return try {
            val root = resolve(selected, files)
            val plan = installed(root, files)
            InstallRecordInspection(when {
                plan == null -> InstallRecordState.ABSENT
                plan.recovering -> InstallRecordState.RECOVERING
                else -> InstallRecordState.PRESENT
            })
        } catch (e: Blocked) {
            InstallRecordInspection(InstallRecordState.UNREADABLE, e.userText)
        } catch (_: Exception) {
            InstallRecordInspection(InstallRecordState.UNREADABLE,
                Blocked(BlockReason.MODIFIED, "설치 기록 형식 또는 읽기 오류").userText)
        }
    }

    enum class OnlineStatus(val label: String) {
        OFF("온라인 번역 꺼짐 · 새 문장 자동 번역 안 함"),
        ON("온라인 번역 켜짐 · GoogleTranslateV2 (실제 응답 미확인)"),
        PENDING("온라인 번역 설정이 중단되었어요. 복구 검토가 필요해요."),
        UNKNOWN("온라인 번역 설정을 안전하게 확인하지 못했어요.")
    }
    data class OnlineReview(val game: File, val source: Source, val enable: Boolean,
                            val configHash: String, val needsPlugin: Boolean, val recordValue: String)
    private fun onlinePending(files: File, root: File) = File(receipt(files,root).path+".online-pending")
    private fun recordValue(plan: Plan) = plan.source.name+(if(plan.google) "1" else "0")+(if(plan.clean) "L" else "")
    // Only pinned, code-owned relative paths are included in diagnostics;
    // do not log actual device paths, settings contents or hashes.
    private class ManagedPinFailure(val evidence: String) : IllegalArgumentException(evidence)
    private fun verifyManagedPin(root: File, path: String, digest: String) {
        val file = try { checked(root,path) }
            catch (_: Exception) { throw ManagedPinFailure("$path · 경로 확인 실패") }
        try {
            if (Files.notExists(file.toPath(),NOFOLLOW_LINKS)) throw ManagedPinFailure("$path · 파일 누락")
            if (!Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS)) throw ManagedPinFailure("$path · 일반 파일 아님")
            if (!matches(file,digest)) throw ManagedPinFailure("$path · 공식 파일과 불일치")
        } catch (e: ManagedPinFailure) { throw e }
          catch (_: Exception) { throw ManagedPinFailure("$path · 파일 읽기 실패") }
    }

    private fun onlineRecord(root: File, files: File): Plan {
        val pending = onlinePending(files,root)
        if (pending.exists() || Files.isSymbolicLink(pending.toPath()))
            throw OnlineFailure(OnlineStage.PLUGIN,"중단된 온라인 번역 변경 기록")
        val plan = try { installed(root,files) }
            catch (_: Exception) { throw OnlineFailure(OnlineStage.PLUGIN,"설치 기록 형식 또는 읽기 오류") }
            ?: throw OnlineFailure(OnlineStage.PLUGIN,"설치 기록 없음")
        if (plan.recovering) throw OnlineFailure(OnlineStage.PLUGIN,"중단된 설치 기록 · 복구 필요")
        // Generated configuration and translation caches are preserved.
        for ((path,digest) in plan.hashes) if(path!=CONFIG) {
            try { verifyManagedPin(root,path,digest) }
            catch (e: ManagedPinFailure) { throw OnlineFailure(OnlineStage.PLUGIN,e.evidence) }
        }
        if (!plan.google) {
            val plugin = try { checked(root,UnityPins.GOOGLE) }
                catch (_: Exception) { throw OnlineFailure(OnlineStage.PLUGIN,"${UnityPins.GOOGLE} · 경로 확인 실패") }
            if (plugin.exists()) throw OnlineFailure(OnlineStage.PLUGIN,"${UnityPins.GOOGLE} · 설치 기록에 없는 파일")
        }
        return plan
    }
    fun onlineStatus(selected: File, files: File): OnlineStatus =
        runCatching { inspectOnline(selected, files) }.getOrDefault(OnlineStatus.UNKNOWN)

    fun inspectOnline(selected: File, files: File): OnlineStatus = OnlineStage.CONFIG.guard {
        val root=resolve(selected,files)
        val pending=onlinePending(files,root)
        if(pending.exists()) return@guard OnlineStatus.PENDING
        val plan=OnlineStage.PLUGIN.guard { onlineRecord(root,files) }
        val state=UnityOnlineConfig.inspect(ContentTransactions.read(checked(root,CONFIG),65536),plan.source)
        require(!state.enabled || plan.google)
        if(state.enabled) OnlineStatus.ON else OnlineStatus.OFF
    }

    fun reviewOnline(selected: File, files: File, enable: Boolean): OnlineReview {
        val root=resolve(selected,files)
        val plan=OnlineStage.PLUGIN.guard { onlineRecord(root,files) }
        val bytes=ContentTransactions.read(checked(root,CONFIG),65536)
        val state=OnlineStage.CONFIG.guard { UnityOnlineConfig.inspect(bytes,plan.source) }
        require(!state.enabled || plan.google)
        require(state.enabled!=enable)
        val needsPlugin=enable&&!plan.google
        if(needsPlugin) OnlineStage.PLUGIN.guard {
            val target=checked(root,UnityPins.GOOGLE)
            val folder=requireNotNull(target.parentFile)
            require(!target.exists() && (!folder.exists() || folder.isDirectory && folder.list()?.isEmpty()==true))
            require(folder.parentFile?.list()?.none { it.equals(folder.name,true) && it!=folder.name }==true)
        }
        return OnlineReview(root,plan.source,enable,ContentTransactions.hash(bytes),needsPlugin,recordValue(plan))
    }

    fun changeOnline(selected: File, files: File, reviewed: OnlineReview, transferConfirmed: Boolean,
                     offlineConfirmed: Boolean, checkActive: () -> Unit, beforeWrite: () -> Unit = {},
                     download: (UnityRelease)->ByteArray) {
        if (reviewed.enable && !(transferConfirmed && offlineConfirmed)) OnlineStage.CONSENT.fail()
        fun validate() {
            checkActive()
            requireIdle()
            if (runCatching { reviewOnline(selected,files,reviewed.enable) }.getOrNull() != reviewed)
                OnlineStage.STALE.fail()
        }
        synchronized(SessionState.startLock) { validate() }
        val plugin = if (reviewed.needsPlugin) {
            val zip = OnlineStage.DOWNLOAD.guard { download(UnityRelease.MONO) }
            checkActive()
            OnlineStage.ZIP.guard { stage(zip).getValue(UnityPins.GOOGLE) }
        } else null
        synchronized(SessionState.startLock) {
            validate()
            OnlineStage.CONFIG.guard {
                val root=reviewed.game
                val config=checked(root,CONFIG)
                val original=ContentTransactions.read(config,65536)
                if (ContentTransactions.hash(original) != reviewed.configHash) OnlineStage.STALE.fail()
                val proposed=UnityOnlineConfig.changed(original,reviewed.source,reviewed.enable)
                val record=receipt(files,root)
                val nextRecord=if(reviewed.needsPlugin) reviewed.recordValue.replaceRange(2,3,"1") else reviewed.recordValue
                val dll=checked(root,UnityPins.GOOGLE)
                val folder=requireNotNull(dll.parentFile)
                val createdDir=reviewed.needsPlugin&&!folder.exists()
                val pending=onlinePending(files,root)
                val journal=org.json.JSONObject().put("before",java.util.Base64.getEncoder().encodeToString(original))
                    .put("record",reviewed.recordValue).put("createdDir",createdDir)
                val initialJournal = journal.toString().toByteArray()
                beforeWrite()
                OnlineStage.JOURNAL.guard {
                    ContentTransactions.atomic(pending,initialJournal) {
                        require(!pending.exists() && !Files.isSymbolicLink(pending.toPath()))
                    }
                }
                try {
                    if(plugin!=null) OnlineStage.PLUGIN.guard {
                        if(createdDir) Files.createDirectory(folder.toPath())
                        require(checked(root,UnityPins.GOOGLE)==dll && !dll.exists())
                        val temporary=Files.createTempFile(folder.toPath(),".ddtranslator-",".tmp")
                        try {
                            java.io.FileOutputStream(temporary.toFile()).use { it.write(plugin); it.fd.sync() }
                            require(matches(temporary.toFile(),UnityPins.plugin.getValue(UnityPins.GOOGLE)))
                            Files.move(temporary,dll.toPath())
                        } finally { Files.deleteIfExists(temporary) }
                        require(matches(dll,UnityPins.plugin.getValue(UnityPins.GOOGLE)))
                        // Intent alone does not establish ownership of a DLL that raced the move.
                        OnlineStage.JOURNAL.guard {
                            val committed = journal.put("pluginAdded",true).toString().toByteArray()
                            ContentTransactions.atomic(pending,committed) {
                                require(ContentTransactions.read(pending,95000).contentEquals(initialJournal))
                            }
                        }
                    }
                    checkActive()
                    ContentTransactions.atomic(config,proposed) {
                        require(checked(root,CONFIG)==config && ContentTransactions.read(config,65536).contentEquals(original))
                    }
                    // Refresh the private receipt even when the plugin was already present.
                    // A previous run must not count as evidence for the newly selected endpoint.
                    checkActive()
                    OnlineStage.RECEIPT.guard {
                        ContentTransactions.atomic(record,nextRecord.toByteArray()) {
                            require(ContentTransactions.read(record,4).decodeToString()==reviewed.recordValue)
                        }
                    }
                    require(ContentTransactions.read(config,65536).contentEquals(proposed))
                    OnlineStage.JOURNAL.guard { Files.delete(pending.toPath()) }
                } catch(failure: Exception) {
                    try { recoverOnline(selected,files,reviewRecovery(selected,files)) } catch (_: Exception) {
                        if (failure !is java.util.concurrent.CancellationException) OnlineStage.RECOVERY.fail()
                    }
                    throw failure
                }
            }
        }
    }

    /** Roll back an interrupted explicit endpoint change only if every touched
     * file still matches either the original or intended value. Never remove
     * an unrecognized binary or override a third-party update. */
    data class RecoveryReview(val game: File, val journalHash: String, val configHash: String,
                              val recordValue: String, val removePlugin: Boolean, val restoreEnabled: Boolean)

    private fun requireIdle() {
        if (SessionState.running || SessionState.phase !in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
            OnlineStage.SESSION.fail()
    }

    fun reviewRecovery(selected: File, files: File) = recovery(selected, files, null)

    fun recoverOnline(selected: File, files: File, reviewed: RecoveryReview) {
        recovery(selected, files, reviewed)
    }

    private fun recovery(selected: File, files: File, approved: RecoveryReview?): RecoveryReview =
        synchronized(SessionState.startLock) {
            requireIdle()
            OnlineStage.RECOVERY.guard {
                val root=resolve(selected,files)
                val pending=onlinePending(files,root)
                val bytes=ContentTransactions.read(pending,95000)
                val journal=org.json.JSONObject(bytes.decodeToString())
                val previous=journal.getString("record")
                require(previous.matches(Regex("(en|ja)[01]L?")))
                val source=Source.valueOf(previous.take(2))
                val before=java.util.Base64.getDecoder().decode(journal.getString("before"))
                val state=UnityOnlineConfig.inspect(before,source)
                val after=UnityOnlineConfig.changed(before,source,!state.enabled)
                val added=previous[2]=='0'&&!state.enabled
                val createdDir=journal.getBoolean("createdDir")
                require(!createdDir || added)
                val nextRecord=if(added) previous.replaceRange(2,3,"1") else previous
                val config=checked(root,CONFIG)
                val record=receipt(files,root)
                val dll=checked(root,UnityPins.GOOGLE)
                val current=ContentTransactions.read(config,65536)
                val currentRecord=ContentTransactions.read(record,4).decodeToString()
                require(current.contentEquals(before)||current.contentEquals(after))
                require(currentRecord in setOf(previous,nextRecord))
                if(dll.exists()) require(matches(dll,UnityPins.plugin.getValue(UnityPins.GOOGLE)))
                require((previous[2] == '1' && dll.exists()) || added)
                if (added && dll.exists()) require(journal.optBoolean("pluginAdded",false))
                if (state.enabled) {
                    val original = Plan(root,source,true,true,previous.endsWith("L"))
                    for ((path,digest) in original.hashes) if (path != CONFIG)
                        require(matches(checked(root,path),digest))
                }
                val review = RecoveryReview(root, ContentTransactions.hash(bytes), ContentTransactions.hash(current),
                    currentRecord, added && dll.exists(), state.enabled)
                if (approved == null) return@guard review
                if (approved != review) OnlineStage.STALE.fail()
                if(!current.contentEquals(before)) ContentTransactions.atomic(config,before) {
                    require(ContentTransactions.read(checked(root,CONFIG),65536).contentEquals(after))
                }
                ContentTransactions.atomic(record,previous.toByteArray()) {
                    require(ContentTransactions.read(record,4).decodeToString()==currentRecord)
                }
                if(review.removePlugin) {
                    require(matches(checked(root,UnityPins.GOOGLE),UnityPins.plugin.getValue(UnityPins.GOOGLE)))
                    Files.delete(dll.toPath())
                }
                if(createdDir&&dll.parentFile?.list()?.isEmpty()==true) Files.delete(dll.parentFile!!.toPath())
                require(ContentTransactions.read(pending,95000).contentEquals(bytes))
                Files.delete(pending.toPath())
                review
            }
        }

    // Loader activation is not removal. Generated settings may legitimately expand
    // after first launch. Keep pinned binaries, receipt, path and directory checks,
    // but validate the known endpoint/language fields without overwriting settings.
    internal enum class LoaderIssue { RECEIPT, RECOVERY, CONFIG, BINARY, LAYOUT }
    internal class LoaderFailure(val issue: LoaderIssue, val evidence: String? = null) :
        IllegalArgumentException(issue.name)

    private inline fun <T> loaderGuard(issue: LoaderIssue, evidence: String? = null, block: () -> T): T =
        try { block() } catch (e: java.util.concurrent.CancellationException) { throw e }
        catch (_: Exception) { throw LoaderFailure(issue,evidence) }

    internal fun loaderConfig(plan: Plan) = loaderGuard(LoaderIssue.CONFIG,CONFIG) {
        val bytes = ContentTransactions.read(checked(plan.game,CONFIG),65536)
        val settings = UnityOnlineConfig.inspect(bytes,plan.source)
        require(!settings.enabled || plan.google)
    }

    internal fun reviewLoader(selected: File, files: File): Plan {
        val root = resolve(selected,files)
        loaderGuard(LoaderIssue.RECOVERY) {
            val pending = onlinePending(files,root)
            require(!pending.exists() && !Files.isSymbolicLink(pending.toPath()))
            val installPending = File(receipt(files,root).path+".pending")
            require(!installPending.exists() && !Files.isSymbolicLink(installPending.toPath()))
        }
        val plan = loaderGuard(LoaderIssue.RECEIPT) {
            requireNotNull(installed(root,files)).also { require(it.removing && it.clean && !it.recovering) }
        }
        for ((path,hash) in plan.hashes) if (path != CONFIG) {
            try { verifyManagedPin(root,path,hash) }
            catch (e: ManagedPinFailure) { throw LoaderFailure(LoaderIssue.BINARY,e.evidence) }
        }
        loaderConfig(plan)
        verifyInstalledDirectories(plan,loader=true)
        return plan
    }

    private fun verifyInstalled(plan: Plan) {
        for ((path, hash) in plan.hashes) {
            val file = checked(plan.game, path)
            if (plan.recovering && !file.exists()) continue
            require(matches(file, hash) || (path==CONFIG && plan.google &&
                matches(file,UnityRelease.sha(plan.copy(google=false).config.toByteArray()))))
        }
        verifyInstalledDirectories(plan)
    }

    private fun verifyInstalledDirectories(plan: Plan, loader: Boolean = false) {
        fun verify(dir: String) {
            val folder = checked(plan.game, dir)
            if (plan.recovering && !folder.exists()) return
            val expected = (plan.directories + plan.files).filter { it.substringBeforeLast('/', "") == dir }
                .map { it.substringAfterLast('/') }.toSet()
            val generated = if (!plan.removing || !plan.clean) emptySet() else when (dir) {
                "BepInEx" -> setOf("LogOutput.log", "cache", "Translation", "patchers")
                "BepInEx/config" -> setOf("BepInEx.cfg")
                else -> emptySet()
            }
            val actual = requireNotNull(folder.list()).toSet() - generated
            require(if (plan.recovering) expected.containsAll(actual) else actual == expected)
        }
        for (dir in plan.directories) {
            if (loader) loaderGuard(LoaderIssue.LAYOUT,dir) { verify(dir) } else verify(dir)
        }
    }

    private fun validImage(file: File, managed: Boolean = false): Boolean {
        if (!file.isFile || file.length() < 128) return false
        return java.io.RandomAccessFile(file, "r").use {
            if (it.readUnsignedShort() != 0x4d5a) return false
            it.seek(60)
            val header = Integer.reverseBytes(it.readInt())
            if (header !in 64..(it.length() - 264)) return false
            it.seek(header.toLong())
            if (it.readInt() != 0x50450000) return false
            val machine = it.readUnsignedShort()
            it.seek(header + 24L)
            val magic = it.readUnsignedShort()
            val x64 = machine == 0x6486 && magic == 0x0b02
            if (!managed) return x64
            if (!x64 && !(machine == 0x4c01 && magic == 0x0b01)) return false
            it.seek(header + 24L + (if (x64) 112 else 96) + 14 * 8)
            it.readInt() != 0 && Integer.reverseBytes(it.readInt()) >= 72
        }
    }

    // Only the OS storage prefix can be an alias. Never follow a game or library link.
    internal fun resolve(selected: File, files: File): File = try {
        ensure(selected.isAbsolute && selected.toPath().none { it.toString() == ".." }, BlockReason.ALIAS)
        val path = selected.toPath().normalize()
        val anchor = when {
            path.startsWith(files.absoluteFile.toPath()) -> files.absoluteFile
            path.startsWith("/sdcard") || path.startsWith("/storage/self/primary") -> {
                val alias = File(if (path.startsWith("/sdcard")) "/sdcard" else "/storage/self/primary")
                @Suppress("DEPRECATION")
                val primary = android.os.Environment.getExternalStorageDirectory()
                ensure(Files.isSameFile(alias.toPath(), primary.toPath()), BlockReason.ALIAS)
                alias
            }
            else -> File("/")
        }
        val tail = anchor.toPath().relativize(path)
        ensure(tail.toString().isNotEmpty(), BlockReason.ALIAS)
        var target = anchor.canonicalFile
        for (segment in tail) {
            target = File(target,segment.toString())
            ensure(!Files.isSymbolicLink(target.toPath()), BlockReason.ALIAS)
        }
        ensure(!Files.notExists(target.toPath(),NOFOLLOW_LINKS), BlockReason.FOLDER)
        ensure(target.isDirectory && target.canRead(), BlockReason.ACCESS)
        ensure(target == selected.canonicalFile && Files.isSameFile(path,target.toPath()), BlockReason.ALIAS)
        target
    } catch (_: java.io.IOException) { throw Blocked(BlockReason.ACCESS) }
      catch (_: SecurityException) { throw Blocked(BlockReason.ACCESS) }

    private fun registered(root: File, epic: Epic): Boolean = runCatching {
        val file = File(root,".droiddeck-store.json")
        require(Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && file.length() in 1L..262144L)
        val bytes = ByteArray(file.length().toInt().also { require(it in 1..262144) })
        java.io.DataInputStream(Files.newInputStream(file.toPath(),NOFOLLOW_LINKS)).use {
            it.readFully(bytes)
            require(it.read() == -1)
        }
        val record = org.json.JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        record.getString("store") == "epic" && epic.id.isNotBlank() && record.getString("id") == epic.id &&
            record.optString("state","installed") == "installed" &&
            record.getString("exe").replace('\\','/') == epic.exe && '/' !in epic.exe && '\\' !in epic.exe &&
            epic.exe.endsWith(".exe",true) && Files.isRegularFile(File(root,epic.exe).toPath(),NOFOLLOW_LINKS)
    }.getOrDefault(false)

    fun review(selected: File, files: File, source: Source, google: Boolean = false, epic: Epic? = null,
               checkpoint: () -> Unit = {}): Plan {
        val root = resolve(selected, files)
        ensure(!onlinePending(files,root).exists() && !Files.isSymbolicLink(onlinePending(files,root).toPath()),BlockReason.MODIFIED)
        val previous = try { installed(root, files) }
        catch (_: IllegalArgumentException) { throw Blocked(BlockReason.MODIFIED) }
        val plan = previous ?: Plan(root, source, false, google)
        if (previous != null) {
            try { verifyInstalled(plan) }
            catch (_: IllegalArgumentException) { throw Blocked(BlockReason.MODIFIED) }
            return plan
        }
        if (epic != null) ensure(registered(root, epic), BlockReason.EPIC)
        val runtime = UnityToolGuide.detect(root)
        ensure(runtime?.runtime != UnityToolGuide.Runtime.IL2CPP, BlockReason.IL2CPP)
        ensure(runtime == UnityToolGuide(UnityToolGuide.Runtime.MONO, false), BlockReason.RUNTIME)
        var storeServicePresent = false
        Files.walk(root.toPath()).use { paths ->
            var count = 0
            paths.forEach { path ->
                if (count % 64 == 0) checkpoint()
                ensure(++count <= 20000, BlockReason.SCAN_LIMIT)
                ensure(!Files.isSymbolicLink(path), BlockReason.LINK)
                if (unsafe.containsMatchIn(path.fileName.toString())) {
                    if (storeSdk(path, root) || storeConfig(path, root)) storeServicePresent = true
                    else throw Blocked(BlockReason.ONLINE, path.fileName.toString())
                }
            }
        }
        ensure(validImage(checked(root, "UnityPlayer.dll")), BlockReason.BINARY)
        ensure(validImage(checked(root, "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")), BlockReason.BINARY)
        val data = root.listFiles()?.singleOrNull { it.isDirectory && it.name.endsWith("_Data") }
            ?: throw Blocked(BlockReason.RUNTIME)
        val exe = checked(root, data.name.removeSuffix("_Data") + ".exe")
        if (epic != null) ensure(exe.name == epic.exe, BlockReason.EPIC)
        val assembly = checked(root, data.name + "/Managed/Assembly-CSharp.dll")
        ensure(validImage(exe) && validImage(assembly, managed = true), BlockReason.BINARY)
        val identity = listOf(exe, assembly, checked(root, "UnityPlayer.dll"),
            checked(root, "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll")).joinToString("|") {
            "${it.name}:${it.length()}:${it.lastModified()}"
        }
        val names = requireNotNull(root.list()).map { it.lowercase(java.util.Locale.ROOT) }.toSet()
        if ("bepinex" !in names) {
            val reserved = UnityPins.distribution.keys.map { it.substringBefore('/').lowercase(java.util.Locale.ROOT) } +
                listOf("version.dll", "dinput8.dll", "dxgi.dll", "doorstop_libs", "melonloader", "mods", "plugins")
            ensure(reserved.none { it in names }, BlockReason.COLLISION)
            val extra = requireNotNull(root.listFiles()).filter { it.name.endsWith(".exe", true) && it.name != exe.name }
            // Unity ships a separate crash-report helper; never treat that as the game target.
            // Other executables remain ambiguous, even when one game data directory is present.
            val unknown = extra.firstOrNull { !it.name.equals("UnityCrashHandler64.exe", true) || !validImage(it) }
            if (unknown != null) throw Blocked(BlockReason.MULTIPLE_EXE, unknown.name)
            return plan.copy(clean = true, identity = identity, epic = epic, storeServicePresent = storeServicePresent, executable = exe.name)
        }
        for ((path, digest) in UnityPins.loader) ensure(matches(checked(root, path), digest), BlockReason.LOADER)
        val log = checked(root, "BepInEx/LogOutput.log")
        ensure(log.isFile && log.length() in 1..1048576, BlockReason.LOG)
        val logText = log.readText()
        ensure("BepInEx 5.4.23.6" in logText && "Chainloader startup complete" in logText &&
            !Regex("(?i)\\[(error|fatal)").containsMatchIn(logText), BlockReason.LOG)
        ensure(checked(root, "BepInEx/config/BepInEx.cfg").isFile, BlockReason.LOADER)
        ensure(checked(root, "BepInEx/plugins").list()?.isEmpty() == true, BlockReason.COLLISION)
        val patchers = checked(root, "BepInEx/patchers")
        ensure(!patchers.exists() || patchers.list()?.isEmpty() == true, BlockReason.COLLISION)
        for (path in plan.files) {
            val file = checked(root, path)
            ensure(!file.exists() && file.parentFile?.list()?.none { it.equals(file.name, true) } != false, BlockReason.COLLISION)
        }
        return plan.copy(identity = identity, epic = epic, storeServicePresent = storeServicePresent, executable = exe.name)
    }

    // The exact archive digest pins its central directory, entry attributes and compression methods.
    fun stage(zip: ByteArray, loader: Boolean = false): Map<String, ByteArray> {
        val pins = if (loader) UnityPins.distribution else UnityPins.plugin
        (if (loader) UnityRelease.LOADER else UnityRelease.MONO).verify(zip)
        val staged = linkedMapOf<String, ByteArray>()
        val seen = mutableSetOf<String>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                val name = entry.name
                require((if (loader) name in pins else name.startsWith("BepInEx/")) && seen.size < 64 && seen.add(name.lowercase()))
                require(name.removeSuffix("/").split('/').all { it !in setOf("", ".", "..") && '\\' !in it && ':' !in it })
                val bytes = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= 3_000_000 && bytes.size() + n <= 1_000_000)
                    bytes.write(buffer, 0, n)
                }
                if (name in pins) {
                    val data = bytes.toByteArray()
                    require(UnityRelease.sha(data) == pins.getValue(name))
                    staged[name] = data
                }
            }
        }
        require(staged.keys == pins.keys)
        return staged
    }

    fun execute(root: File, files: File, plan: Plan, cached: ByteArray?, offlineConfirmed: Boolean,
                transferConfirmed: Boolean, checkActive: () -> Unit, download: (UnityRelease) -> ByteArray) {
        require(plan.removing || (offlineConfirmed && (!plan.google || transferConfirmed)))
        checkActive()
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
        require(review(root, files, plan.source, plan.google, plan.epic) == plan)
        val plugin = if (plan.removing) null else cached ?: download(UnityRelease.MONO)
        checkActive()
        val loader = if (plan.clean && !plan.removing) download(UnityRelease.LOADER) else null
        checkActive()
        approve(root, files, plan, plugin, offlineConfirmed, transferConfirmed, loader)
    }

    fun approve(root: File, files: File, plan: Plan, zip: ByteArray?, offlineConfirmed: Boolean, transferConfirmed: Boolean = false,
                loaderZip: ByteArray? = null, beforeWrite: () -> Unit = {}) {
        require(!plan.google || plan.removing || transferConfirmed)
        require(offlineConfirmed || plan.removing)
        val staged = if (plan.removing) emptyMap() else stage(requireNotNull(zip)) +
            (if (plan.clean) stage(requireNotNull(loaderZip), loader = true) else emptyMap())
        synchronized(SessionState.startLock) {
            check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED))
            require(review(root, files, plan.source, plan.google, plan.epic) == plan)
            val record = receipt(files, plan.game)
            val pending = File(record.path + ".pending")
            beforeWrite()
            if (plan.removing) {
                if (!plan.recovering) Files.move(record.toPath(), pending.toPath())
                for (path in plan.files.asReversed()) {
                    val file = checked(plan.game, path)
                    if (file.exists()) {
                        require(matches(file, plan.hashes.getValue(path)))
                        Files.delete(file.toPath())
                    }
                }
                for (dir in plan.directories.asReversed()) {
                    val folder = checked(plan.game, dir)
                    if (folder.list()?.isEmpty() == true) Files.delete(folder.toPath())
                }
                Files.delete(pending.toPath())
                return
            }
            val created = mutableListOf<File>()
            fun write(file: File, data: ByteArray) {
                Files.newOutputStream(file.toPath(), CREATE_NEW).use {
                    created.add(file)
                    it.write(data)
                }
            }
            val value = plan.source.name + (if (plan.google) "1" else "0") + (if (plan.clean) "L" else "")
            Files.newOutputStream(pending.toPath(), CREATE_NEW).use { it.write(value.toByteArray()) }
            try {
                for (dir in plan.directories) {
                    val file = checked(plan.game, dir)
                    Files.createDirectory(file.toPath())
                    created.add(file)
                }
                for (path in plan.files) {
                    val data = if (path == CONFIG) plan.config.toByteArray() else staged.getValue(path)
                    write(checked(plan.game, path), data)
                }
                verifyInstalled(plan)
                Files.move(pending.toPath(), record.toPath())
            } catch (failure: Exception) {
                created.asReversed().forEach { file ->
                    try { Files.deleteIfExists(file.toPath()) } catch (e: Exception) { failure.addSuppressed(e) }
                }
                if (failure.suppressed.isEmpty()) Files.deleteIfExists(pending.toPath())
                throw failure
            }
        }
    }
}
