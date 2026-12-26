package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.robolectric.annotation.Config
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk=[34],application=android.app.Application::class)
class UnityOnlineConfigTest {
    @get:Rule val temp=TemporaryFolder()
    private val offline="\uFEFF[Service]\r\nEndpoint=\r\nFallbackEndpoint=\r\n\r\n[General]\r\nLanguage=ko\r\nFromLanguage=en\r\n[Extra]\r\nPrivateValue=synthetic\r\n"
    private val source=UnitySetup.Source.en

    @Test fun exactEndpointTogglePreservesGeneratedFieldsAndBytes() {
        val before=offline.toByteArray()
        val after=UnityOnlineConfig.changed(before,source,true)
        assertArrayEquals(offline.replace("Endpoint=\r\n","Endpoint=GoogleTranslateV2\r\n",ignoreCase=false)
            .replace("FallbackEndpoint=GoogleTranslateV2","FallbackEndpoint=").toByteArray(),after)
        assertTrue(UnityOnlineConfig.inspect(after,source).enabled)
        assertArrayEquals(before,UnityOnlineConfig.changed(after,source,false))
        assertFalse(UnityOnlineConfig.inspect(before,source).enabled)
    }
    @Test fun unknownEndpointDuplicateFallbackAndLanguageDoNotAuthorizeEdit() {
        for (bad in listOf(
            offline.replaceFirst("Endpoint=","Endpoint=Other"),
            offline.replaceFirst("Endpoint=","Endpoint=\r\nendpoint="),
            offline.replace("FallbackEndpoint=","FallbackEndpoint=Other"),
            offline.replace("Language=ko","Language=fr"),
            offline.replace("FromLanguage=en","FromLanguage=ja")
        )) assertTrue(runCatching { UnityOnlineConfig.changed(bad.toByteArray(),source,true) }.isFailure)
    }
    @Test fun recoveryRestoresOnlyKnownEndpointAndRefusesLaterUserEdit() {
        val game=temp.newFolder("game").canonicalFile
        val files=temp.newFolder("records").canonicalFile
        val config=game.resolve(UnitySetup.CONFIG).apply { parentFile!!.mkdirs() }
        val record=File(files,"xunity-564-"+UnityRelease.sha(game.canonicalPath.toByteArray())).apply { writeText("en0L") }
        val pending=File(record.path+".online-pending")
        fun journal(){ pending.writeText(org.json.JSONObject()
            .put("before",java.util.Base64.getEncoder().encodeToString(offline.toByteArray()))
            .put("record","en0L").put("createdDir",false).toString()) }
        val intended=UnityOnlineConfig.changed(offline.toByteArray(),source,true)
        val log=game.resolve("BepInEx/LogOutput.log").apply {
            parentFile!!.mkdirs()
            writeText("[Info :XUnity.AutoTranslator] Loaded XUnity.AutoTranslator into Unity [2021.3.33f1] game.")
        }
        val old=1735000000000L
        assertTrue(record.setLastModified(old))
        assertTrue(log.setLastModified(old+5000))
        assertEquals(UnityLaunchStatus.Result.INITIALIZED_LOG,UnitySetup.inspectLaunch(game,files))
        config.writeBytes(intended);journal()
        assertNull(UnitySetup.launchRecordNotBefore(game,files))
        UnitySetup.recoverOnline(game,files,UnitySetup.reviewRecovery(game,files))
        assertTrue(record.lastModified()>old+5000)
        assertEquals(UnityLaunchStatus.Result.OLD_LOG,UnitySetup.inspectLaunch(game,files))
        assertArrayEquals(offline.toByteArray(),config.readBytes())
        assertEquals("en0L",record.readText())
        assertFalse(pending.exists())
        config.writeBytes(intended+"\nUserEdit=true".toByteArray());journal()
        val altered=config.readBytes()
        assertTrue(runCatching { UnitySetup.recoverOnline(game,files,UnitySetup.reviewRecovery(game,files)) }.isFailure)
        assertTrue(pending.exists())
        assertArrayEquals(altered,config.readBytes())
    }

    @Test fun staleOrUnapprovedReviewNeverStartsDownload() {
        val game=temp.newFolder().canonicalFile
        val files=temp.newFolder().canonicalFile
        val invalid=UnitySetup.OnlineReview(game,source,true,"stale",true,"en0")
        for ((consent,offlineConfirmed,stage) in listOf(Triple(false,true,OnlineStage.CONSENT),
            Triple(true,false,OnlineStage.CONSENT),Triple(true,true,OnlineStage.STALE))) {
            var downloads=0
            val failure=assertThrows(OnlineFailure::class.java) {
                UnitySetup.changeOnline(game,files,invalid,consent,offlineConfirmed,{}) { downloads++; byteArrayOf() }
            }
            assertEquals(stage,failure.stage)
            assertEquals(0,downloads)
            assertTrue(game.list()!!.isEmpty())
        }
    }

    @Test fun recoveryReviewIsReadOnlyAndBoundToExactFileState() {
        val game=temp.newFolder().canonicalFile
        val files=temp.newFolder().canonicalFile
        val config=game.resolve(UnitySetup.CONFIG).apply { parentFile!!.mkdirs() }
        val record=File(files,"xunity-564-"+UnityRelease.sha(game.canonicalPath.toByteArray())).apply { writeText("en0") }
        val pending=File(record.path+".online-pending")
        pending.writeText(org.json.JSONObject().put("before",java.util.Base64.getEncoder().encodeToString(offline.toByteArray()))
            .put("record","en0").put("createdDir",false).toString())
        val cache=game.resolve("BepInEx/Translation/ko/cache.txt").apply { parentFile!!.mkdirs(); writeText("cached") }
        val intended=UnityOnlineConfig.changed(offline.toByteArray(),source,true)
        config.writeBytes(intended)
        val review=UnitySetup.reviewRecovery(game,files)
        assertArrayEquals(intended,config.readBytes())
        assertFalse(review.removePlugin)
        config.writeText(offline)
        assertEquals(OnlineStage.STALE,assertThrows(OnlineFailure::class.java) {
            UnitySetup.recoverOnline(game,files,review)
        }.stage)
        val foreign=game.resolve(UnityPins.GOOGLE).apply { parentFile!!.mkdirs(); writeText("unmanaged") }
        assertEquals(OnlineStage.RECOVERY,assertThrows(OnlineFailure::class.java) {
            UnitySetup.reviewRecovery(game,files)
        }.stage)
        assertTrue(pending.exists())
        assertEquals("unmanaged",foreign.readText())
        assertEquals("cached",cache.readText())
    }
    @Test fun loaderActivationAcceptsGeneratedConfigWithoutWritingItOrEnablingUnapprovedEndpoint() {
        val game=temp.newFolder("generated-loader-config").canonicalFile
        val config=game.resolve(UnitySetup.CONFIG).apply { parentFile!!.mkdirs() }
        val plan=UnitySetup.Plan(game,source,true,false,clean=true)
        config.writeText(offline)
        val before=config.readBytes()
        UnitySetup.loaderConfig(plan)
        assertArrayEquals(before,config.readBytes())
        config.writeBytes(UnityOnlineConfig.changed(before,source,true))
        val enabled=config.readBytes()
        assertEquals(UnitySetup.LoaderIssue.CONFIG,assertThrows(UnitySetup.LoaderFailure::class.java) {
            UnitySetup.loaderConfig(plan)
        }.issue)
        UnitySetup.loaderConfig(plan.copy(google=true))
        assertArrayEquals(enabled,config.readBytes())
        config.writeText(offline.replace("Language=ko","Language=fr"))
        assertEquals(UnitySetup.LoaderIssue.CONFIG,assertThrows(UnitySetup.LoaderFailure::class.java) {
            UnitySetup.loaderConfig(plan)
        }.issue)
    }

    @Test fun loaderActivationDiagnosesReceiptPendingJournalAndMissingPinsWithoutWriting() {
        val game=temp.newFolder("loader-check-game").canonicalFile
        val files=temp.newFolder("loader-check-records").canonicalFile
        val record=File(files,"xunity-564-"+UnityRelease.sha(game.canonicalPath.toByteArray()))
        fun issue() = assertThrows(UnitySetup.LoaderFailure::class.java) {
            UnitySetup.reviewLoader(game,files)
        }
        assertEquals(UnitySetup.LoaderIssue.RECEIPT,issue().issue)
        record.writeText("en0L")
        val pending=File(record.path+".online-pending").apply { writeText("synthetic") }
        assertEquals(UnitySetup.LoaderIssue.RECOVERY,issue().issue)
        assertTrue(pending.delete())
        val error=issue()
        assertEquals(UnitySetup.LoaderIssue.BINARY,error.issue)
        assertNotNull(error.evidence)
        assertEquals("en0L",record.readText())
        assertTrue(game.list()!!.isEmpty())
    }

    @Test fun onlineReadDistinguishesMissingRecordAndMissingOrModifiedManagedBinary() {
        val game=temp.newFolder("online-diagnostic-game").canonicalFile
        val files=temp.newFolder("online-diagnostic-records").canonicalFile
        val record=File(files,"xunity-564-"+UnityRelease.sha(game.canonicalPath.toByteArray()))
        fun failure() = assertThrows(OnlineFailure::class.java) { UnitySetup.inspectOnline(game,files) }
        val noRecord=failure()
        assertEquals(OnlineStage.PLUGIN,noRecord.stage)
        assertEquals("설치 기록 없음",noRecord.evidence)
        record.writeText("invalid")
        assertEquals("설치 기록 형식 또는 읽기 오류",failure().evidence)
        record.writeText("en0L")
        val missing=failure()
        assertEquals(OnlineStage.PLUGIN,missing.stage)
        val path=requireNotNull(missing.evidence).substringBefore(" · ")
        assertTrue(missing.evidence!!.endsWith("파일 누락"))
        val plan=UnitySetup.Plan(game,source,true,false,clean=true)
        assertTrue(path in plan.hashes && path != UnitySetup.CONFIG)
        val binary=game.resolve(path).apply { parentFile!!.mkdirs(); writeText("synthetic changed binary") }
        assertEquals("$path · 공식 파일과 불일치",failure().evidence)
        assertEquals("synthetic changed binary",binary.readText())
        assertEquals("en0L",record.readText())
        assertFalse(game.resolve(UnitySetup.CONFIG).exists())
    }

}
