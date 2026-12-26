package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class UnityLaunchStatusTest {
    @get:Rule val temp = TemporaryFolder()
    private val start = "[Message:  BepInEx] BepInEx 5.4.23.6 - example"
    private val load = "[Info   :   BepInEx] Loading [XUnity Auto Translator 5.6.4]"
    private val ready = "[Message:   BepInEx] Chainloader startup complete"

    @Test fun exactPluginInitializationIsDistinctFromAttemptAndNeverProofOfTranslation() {
        val init="[Info   :XUnity.AutoTranslator] Loaded XUnity.AutoTranslator into Unity [2021.3.33f1] game."
        val result=UnityLaunchStatus.classify("$start\n$load\n$init\n$ready")
        assertEquals(UnityLaunchStatus.Result.INITIALIZED_LOG,result)
        assertTrue(result.label.contains("실제 한국어 표시"))
        assertEquals(UnityLaunchStatus.Result.INITIALIZED_LOG,UnityLaunchStatus.classify(init))
        assertEquals(UnityLaunchStatus.Result.TRANSLATOR_ERROR,UnityLaunchStatus.classify("$init\n[Error :XUnity.AutoTranslator] secret"))
        assertEquals(UnityLaunchStatus.Result.LOADER_ONLY,UnityLaunchStatus.classify("$init\n$start"))
        for (falseMarker in listOf(
            "prefix $init",init.replace("XUnity.AutoTranslator]","Other]"),
            init.replace("2021.3.33f1","secret/path"),"$init payload")) {
            assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT,UnityLaunchStatus.classify("$load\n$falseMarker"))
        }
    }

    @Test fun loadAttemptIsNotProofOfTranslationAndErrorTakesPriority() {
        assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnityLaunchStatus.classify("$start\n$load\n$ready"))
        val leaking = "/private/example-account"
        val result = UnityLaunchStatus.classify("$start\n$load\n[Error :XUnity.AutoTranslator] $leaking")
        assertEquals(UnityLaunchStatus.Result.TRANSLATOR_ERROR, result)
        assertFalse(result.label.contains(leaking))
    }

    @Test fun lastLoaderStartClearsOldEvidence() {
        val old = "$start\n$load\n[Error :XUnity.AutoTranslator] old issue"
        assertEquals(UnityLaunchStatus.Result.LOADER_ONLY, UnityLaunchStatus.classify("$old\n$start\n$ready"))
        assertEquals(UnityLaunchStatus.Result.NO_EVIDENCE, UnityLaunchStatus.classify("Loading XUnity in ordinary game text"))
    }

    @Test fun missingAndLinkedLogsAreNotRead() {
        val root = temp.newFolder("game").canonicalFile
        assertEquals(UnityLaunchStatus.Result.NO_LOG, UnityLaunchStatus.inspect(root))
        val parent = root.resolve("BepInEx").apply { mkdirs() }
        val external = temp.newFile("external.log").apply { writeText(load) }
        Files.createSymbolicLink(parent.resolve("LogOutput.log").toPath(), external.toPath())
        assertEquals(UnityLaunchStatus.Result.UNREADABLE, UnityLaunchStatus.inspect(root))
    }

    @Test fun regularLogReportsLoadEvidenceButNeverReadsBeyondTheBoundedTail() {
        val root = temp.newFolder("regular-game").canonicalFile
        val log = root.resolve("BepInEx").apply { mkdirs() }.resolve("LogOutput.log")
        log.writeText("$start\n$load\n$ready\n")
        assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnityLaunchStatus.inspect(root))

        log.appendText("ordinary output\n".repeat(10000))
        assertEquals(UnityLaunchStatus.Result.NO_EVIDENCE, UnityLaunchStatus.inspect(root))
        log.appendText("$ready\n")
        assertEquals(UnityLaunchStatus.Result.LOADER_ONLY, UnityLaunchStatus.inspect(root))
    }

    @Test fun preInstallLogCannotBeReportedAsACurrentLoadAttempt() {
        val root = temp.newFolder("old-game").canonicalFile
        val log = root.resolve("BepInEx").apply { mkdirs() }.resolve("LogOutput.log")
        log.writeText("$start\n$load\n")
        val install = 1_735_000_000_000L
        Files.setLastModifiedTime(log.toPath(), java.nio.file.attribute.FileTime.fromMillis(install - 5000))
        assertEquals(UnityLaunchStatus.Result.OLD_LOG, UnityLaunchStatus.inspect(root, install))
        Files.setLastModifiedTime(log.toPath(), java.nio.file.attribute.FileTime.fromMillis(install + 5000))
        assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnityLaunchStatus.inspect(root, install))
    }

    @Test fun restartIsLoaderEvidenceEvenBeforeChainloaderFinishes() {
        val restarted = "$load\n[Error :XUnity.AutoTranslator] old\n$start"
        assertEquals(UnityLaunchStatus.Result.LOADER_ONLY, UnityLaunchStatus.classify(start))
        assertEquals(UnityLaunchStatus.Result.LOADER_ONLY, UnityLaunchStatus.classify(restarted))
        assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnityLaunchStatus.classify("$restarted\n$load"))
    }

    @Test fun firstTailMarkerRequiresLineBoundary() {
        val root = temp.newFolder("tail").canonicalFile
        val log = root.resolve("BepInEx").apply { mkdirs() }.resolve("LogOutput.log")
        val tail = "$load\n".padEnd(128 * 1024, 'x')
        log.writeText("prefix\n$tail")
        assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnityLaunchStatus.inspect(root))
        log.writeText("prefix $tail")
        assertEquals(UnityLaunchStatus.Result.NO_EVIDENCE, UnityLaunchStatus.inspect(root))
    }

    @Test fun chainloaderFailuresIdentifyOnlyTheTranslatorAndResetOnRestart() {
        val plugin = "[XUnity Auto Translator 5.6.4]"
        val error = "[Error  :   BepInEx]"
        val warning = "[Warning:   BepInEx]"
        for (line in listOf(
            "$error Could not load $plugin because it has missing dependencies: private",
            "[Fatal:BepInEx] Could not load $plugin because it is incompatible with: private",
            "$error Error loading [XUnity Auto Translator] : private",
            "$warning Skipping $plugin because it has a dependency that was not loaded. See previous errors for details."
        )) {
            val result = UnityLaunchStatus.classify("$load\n$line")
            assertEquals(UnityLaunchStatus.Result.TRANSLATOR_ERROR, result)
            assertFalse(result.label.contains("private"))
            assertEquals(UnityLaunchStatus.Result.LOADER_ONLY, UnityLaunchStatus.classify("$line\n$start"))
        }
        for (line in listOf(
            "$error Error loading [Other] : $plugin",
            "$error Error loading [XUnity Auto Translator Helper 1.0] : private",
            "$warning Skipping $plugin because a newer version exists (6.0)",
            "prefix $error Error loading $plugin : private",
            "[Error:Game] Error loading $plugin : private"
        )) assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnityLaunchStatus.classify("$load\n$line"))
    }
}
