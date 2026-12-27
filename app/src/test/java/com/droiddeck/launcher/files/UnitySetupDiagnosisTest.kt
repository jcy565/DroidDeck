package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class UnitySetupDiagnosisTest {
    @get:Rule val temp = TemporaryFolder()

    private fun game(vararg paths: String): File = temp.newFolder().canonicalFile.also { root ->
        paths.forEach { path -> root.resolve(path).apply { parentFile!!.mkdirs(); writeText("fixture") } }
    }

    private fun blocked(root: File): UnitySetup.BlockReason {
        val before = root.walk().filter { it.isFile }.map { it.relativeTo(root).path to it.readText() }.toList()
        val attempt = runCatching { UnitySetup.review(root, temp.newFolder(), UnitySetup.Source.en) }
        val reason = (attempt.exceptionOrNull() as? UnitySetup.Blocked)?.reason
        assertNotNull(reason)
        assertEquals(before, root.walk().filter { it.isFile }.map { it.relativeTo(root).path to it.readText() }.toList())
        return checkNotNull(reason)
    }

    @Test fun diagnosesIl2cppWithoutWritingOrFallingBackToMono() {
        val root = game("UnityPlayer.dll", "GameAssembly.dll", "Example_Data/il2cpp_data/Metadata/global-metadata.dat")
        assertEquals(UnitySetup.BlockReason.IL2CPP, blocked(root))
    }

    @Test fun preservesOnlineProtectionAndLabelsInvalidBinarySeparately() {
        val files = arrayOf("UnityPlayer.dll", "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll",
            "Example_Data/Managed/Assembly-CSharp.dll")
        assertEquals(UnitySetup.BlockReason.BINARY, blocked(game(*files)))
        assertEquals(UnitySetup.BlockReason.ONLINE, blocked(game(*files, "EasyAntiCheat/marker.txt")))
    }

    @Test fun epicAppStorageAliasResolvesOnlyTheSelectedGame() {
        val real = temp.newFolder("real").canonicalFile
        val alias = java.nio.file.Files.createSymbolicLink(temp.root.resolve("files").toPath(), real.toPath()).toFile()
        val path = "linuxfs/root/Games/Stores/Epic/Crying Suns"
        val selected = alias.resolve(path)
        selected.mkdirs()
        listOf("UnityPlayer.dll", "MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll",
            "Crying Suns_Data/Managed/Assembly-CSharp.dll").forEach {
            selected.resolve(it).apply { parentFile!!.mkdirs(); writeText("fixture") }
        }
        val error = runCatching { UnitySetup.review(selected,alias,UnitySetup.Source.en) }.exceptionOrNull()
        assertEquals(UnitySetup.BlockReason.BINARY,(error as UnitySetup.Blocked).reason)
    }

    internal fun epicFixture(root: File): UnitySetup.Epic {
        val reg = UnitySetup.Epic("fixture-id","Crying Suns.exe")
        root.mkdirs()
        val pe = java.nio.ByteBuffer.allocate(512).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pe.putShort(0,0x5a4d).putInt(60,64).putInt(64,0x4550).putShort(68,0x8664.toShort())
        pe.putShort(88,0x20b).putInt(312,1).putInt(316,72)
        for (path in listOf(reg.exe,"UnityPlayer.dll","MonoBleedingEdge/EmbedRuntime/mono-2.0-bdwgc.dll",
                "Crying Suns_Data/Managed/Assembly-CSharp.dll")) {
            root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(pe.array()) }
        }
        root.resolve(".droiddeck-store.json").writeText(
            """{"store":"epic","id":"fixture-id","title":"Crying Suns","exe":"Crying Suns.exe"}""")
        return reg
    }

    @Test fun recognizedStoreSdkAndUnityCrashHelperDoNotMasqueradeAsTheGame() {
        val files = temp.newFolder().canonicalFile
        val root = files.resolve("Crying Suns")
        val epic = epicFixture(root)
        val gameBinary = root.resolve(epic.exe).readBytes()
        val sdk = eosFixture("Epic.OnlineServices", x64 = true)
        val service = root.resolve("Crying Suns_Data/Managed/Epic.OnlineServices.dll").apply { writeBytes(sdk) }
        val crash = root.resolve("UnityCrashHandler64.exe").apply { writeBytes(gameBinary) }
        val reviewed = UnitySetup.review(root, files, UnitySetup.Source.en, epic = epic)
        assertTrue(reviewed.clean)
        assertTrue(reviewed.storeServicePresent)
        assertEquals(epic.exe, reviewed.executable)
        assertArrayEquals(sdk, service.readBytes())
        assertArrayEquals(gameBinary, crash.readBytes())
        assertTrue(reviewed.files.none { it.contains("Epic.OnlineServices") || it.contains("UnityCrashHandler") })
        assertFalse(root.resolve("BepInEx").exists())

        val anticheat = root.resolve("EasyAntiCheat").apply { mkdirs() }
        val block = assertThrows(UnitySetup.Blocked::class.java) {
            UnitySetup.review(root, files, UnitySetup.Source.en, epic = epic)
        }
        assertEquals(UnitySetup.BlockReason.ONLINE, block.reason)
        assertEquals("EasyAntiCheat", block.evidence)
        anticheat.delete()
        val extra = root.resolve("OtherGame.exe").apply { writeBytes(gameBinary) }
        val ambiguous = assertThrows(UnitySetup.Blocked::class.java) {
            UnitySetup.review(root, files, UnitySetup.Source.en, epic = epic)
        }
        assertEquals(UnitySetup.BlockReason.MULTIPLE_EXE, ambiguous.reason)
        assertEquals("OtherGame.exe", ambiguous.evidence)
        extra.delete()
        service.writeText("not a managed assembly")
        assertEquals(UnitySetup.BlockReason.ONLINE, assertThrows(UnitySetup.Blocked::class.java) {
            UnitySetup.review(root, files, UnitySetup.Source.en, epic = epic)
        }.reason)
        assertFalse(root.resolve("BepInEx").exists())
    }

    @Test fun epicIdentityAndLinkBoundariesAreRecheckedBeforeTransfer() {
        val files = temp.newFolder().canonicalFile
        val game = files.resolve("linuxfs/root/Games/Stores/Epic/Crying Suns")
        val epic = epicFixture(game)
        val selected = game.parentFile!!.resolve("./Crying Suns")
        val plan = UnitySetup.review(selected,files,UnitySetup.Source.en,epic=epic)
        assertEquals(game,plan.game)
        assertTrue(plan.clean)
        val linked = files.resolve("redirect")
        java.nio.file.Files.createSymbolicLink(linked.toPath(),game.toPath())
        for (unsafe in listOf(linked,game.resolve("../Crying Suns"))) {
            assertEquals(UnitySetup.BlockReason.ALIAS,assertThrows(UnitySetup.Blocked::class.java) {
                UnitySetup.review(unsafe,files,UnitySetup.Source.en,epic=epic)
            }.reason)
        }
        val record = game.resolve(".droiddeck-store.json")
        val original = record.readText()
        for (bad in listOf("fixture-id" to "other","epic" to "steam","Crying Suns.exe" to "../Crying Suns.exe")) {
            record.writeText(original.replace(bad.first,bad.second))
            assertEquals(UnitySetup.BlockReason.EPIC,assertThrows(UnitySetup.Blocked::class.java) {
                UnitySetup.execute(selected,files,plan,null,true,false,{}) { fail("unexpected transfer"); byteArrayOf() }
            }.reason)
        }
        record.writeText(original)
        assertEquals(plan,UnitySetup.review(selected,files,UnitySetup.Source.en,epic=epic))
        assertFalse(game.resolve("BepInEx").exists())
    }

    @Test fun installedEpicAliasReadsOnlyFreshValidatedGameLog() {
        val real = temp.newFolder("log-real").canonicalFile
        val alias = java.nio.file.Files.createSymbolicLink(temp.root.resolve("log-files").toPath(), real.toPath()).toFile()
        val path = "linuxfs/root/Games/Stores/Epic/Crying Suns"
        val selected = alias.resolve(path)
        val game = real.resolve(path).also { it.mkdirs() }
        val receipt = real.resolve("xunity-564-" + UnityRelease.sha(game.canonicalPath.toByteArray()))
        receipt.writeText("en0L")
        val install = 1_735_000_000_000L
        java.nio.file.Files.setLastModifiedTime(receipt.toPath(), java.nio.file.attribute.FileTime.fromMillis(install))
        val log = game.resolve("BepInEx/LogOutput.log").also { it.parentFile!!.mkdirs() }
        log.writeText("[Message: BepInEx] BepInEx 5.4.23.6 - example\n[Info: BepInEx] Loading [XUnity Auto Translator 5.6.4]\n")
        java.nio.file.Files.setLastModifiedTime(log.toPath(), java.nio.file.attribute.FileTime.fromMillis(install - 5000))
        assertEquals(UnityLaunchStatus.Result.OLD_LOG, UnitySetup.inspectLaunch(selected,alias))
        java.nio.file.Files.setLastModifiedTime(log.toPath(), java.nio.file.attribute.FileTime.fromMillis(install + 5000))
        assertEquals(UnityLaunchStatus.Result.LOAD_ATTEMPT, UnitySetup.inspectLaunch(selected,alias))
        val redirect = real.resolve("redirect")
        java.nio.file.Files.createSymbolicLink(redirect.toPath(),game.toPath())
        assertEquals(UnityLaunchStatus.Result.UNREADABLE, UnitySetup.inspectLaunch(redirect,real))
        val pending = File(receipt.path + ".pending")
        assertTrue(receipt.renameTo(pending))
        assertEquals(UnityLaunchStatus.Result.UNREADABLE, UnitySetup.inspectLaunch(selected,alias))
        assertTrue(pending.renameTo(receipt))
        assertTrue(log.delete())
        java.nio.file.Files.createSymbolicLink(log.toPath(), temp.newFile("unrelated.log").toPath())
        assertEquals(UnityLaunchStatus.Result.UNREADABLE, UnitySetup.inspectLaunch(selected,alias))
    }

    @Test fun readOnlyInstallRecordInspectionSeparatesAbsentPresentPendingAndUnreadable() {
        val files = temp.newFolder("record-files").canonicalFile
        val root = temp.newFolder("record-game").canonicalFile
        val receipt = files.resolve("xunity-564-" + UnityRelease.sha(root.canonicalPath.toByteArray()))
        val pending = File(receipt.path + ".pending")
        fun state() = UnitySetup.inspectInstallRecord(root,files).state
        assertEquals(UnitySetup.InstallRecordState.ABSENT,state())
        receipt.writeText("en0L")
        assertEquals(UnitySetup.InstallRecordState.PRESENT,state())
        pending.writeText("ja1L")
        assertEquals(UnitySetup.InstallRecordState.UNREADABLE,state())
        assertEquals("en0L",receipt.readText())
        assertEquals("ja1L",pending.readText())
        assertTrue(receipt.delete())
        assertEquals(UnitySetup.InstallRecordState.RECOVERING,state())
        assertTrue(pending.delete())
        java.nio.file.Files.createSymbolicLink(pending.toPath(),files.resolve("missing").toPath())
        assertEquals(UnitySetup.InstallRecordState.UNREADABLE,state())
        assertTrue(java.nio.file.Files.isSymbolicLink(pending.toPath()))
        java.nio.file.Files.delete(pending.toPath())
        assertEquals(UnitySetup.InstallRecordState.ABSENT,state())
        val missing = UnitySetup.inspectInstallRecord(root.resolve("missing"),files)
        assertEquals(UnitySetup.InstallRecordState.UNREADABLE,missing.state)
        assertTrue(missing.error.contains("[DD-XUNITY-FOLDER]"))
        assertEquals(emptyList<String>(),root.list()!!.toList())
    }

    @Test fun conflictingOrNonRegularReceiptsNeverAuthorizeInstallRemovalOrLaunchEvidence() {
        val files = temp.newFolder("receipt-root").canonicalFile
        val game = temp.newFolder("receipt-game").canonicalFile
        val record = files.resolve("xunity-564-" + UnityRelease.sha(game.canonicalPath.toByteArray()))
        val pending = File(record.path + ".pending")
        val log = game.resolve("BepInEx/LogOutput.log").apply {
            parentFile!!.mkdirs()
            writeText("[Info :XUnity.AutoTranslator] Loaded XUnity.AutoTranslator into Unity [2021.3.33f1] game.")
        }
        val install = 1_735_000_000_000L
        fun blocked() {
            val review = runCatching { UnitySetup.review(game,files,UnitySetup.Source.en) }.exceptionOrNull()
            assertEquals(UnitySetup.BlockReason.MODIFIED,(review as UnitySetup.Blocked).reason)
            assertEquals(UnityLaunchStatus.Result.UNREADABLE,UnitySetup.inspectLaunch(game,files))
            assertTrue(log.readText().contains("Loaded XUnity.AutoTranslator"))
        }
        record.writeText("en0L")
        assertTrue(record.setLastModified(install))
        assertTrue(log.setLastModified(install+5000))
        assertEquals(UnityLaunchStatus.Result.INITIALIZED_LOG,UnitySetup.inspectLaunch(game,files))
        pending.writeText("ja1L")
        blocked()
        assertEquals("en0L",record.readText())
        assertEquals("ja1L",pending.readText())
        assertTrue(pending.delete())
        java.nio.file.Files.createSymbolicLink(pending.toPath(),files.resolve("missing").toPath())
        blocked()
        assertTrue(java.nio.file.Files.isSymbolicLink(pending.toPath()))
        java.nio.file.Files.delete(pending.toPath())
        assertTrue(record.delete())
        assertTrue(record.mkdir())
        blocked()
        assertTrue(record.isDirectory)
        assertTrue(record.delete())
        pending.writeText("en0L")
        assertTrue(UnitySetup.installed(game,files)!!.recovering)
        assertEquals(UnityLaunchStatus.Result.UNREADABLE,UnitySetup.inspectLaunch(game,files))
        assertEquals("en0L",pending.readText())
    }

    @Test fun unityPackageRequiresExactManagedIdentityAndOfflineApproval() {
        val files = temp.newFolder().canonicalFile
        val root = files.resolve("game")
        val epic = epicFixture(root)
        val name = "com.Epic.OnlineServices"
        val file = root.resolve("Crying Suns_Data/Managed/$name.dll")
        val sdk = eosFixture(name)
        fun review() = UnitySetup.review(root,files,UnitySetup.Source.en,epic=epic)
        fun rejected() = assertEquals(UnitySetup.BlockReason.ONLINE,
            assertThrows(UnitySetup.Blocked::class.java) { review() }.reason)
        file.writeBytes(sdk)
        val plan = review()
        assertTrue(plan.storeServicePresent)
        assertThrows(IllegalArgumentException::class.java) {
            UnitySetup.execute(root,files,plan,null,false,false,{}) { error("no download") }
        }
        for (marker in listOf("Multiplayer.dll","EasyAntiCheat","Denuvo.dll","OnlineLobby.dll")) {
            val other = root.resolve(marker).apply { writeText("fixture") }
            rejected()
            assertTrue(other.delete())
        }
        for (bad in listOf(root.resolve(epic.exe).readBytes(), eosFixture(name,identity="Other"),
            eosFixture("Epic.OnlineServices"), sdk.copyOf(800), sdk.clone().apply { this[584]=0 },
            sdk.clone().apply { this[520]=0x7f; this[523]=0x7f }, sdk.clone().apply { this[528]=0 },
            sdk.clone().apply { this[680+24]=2 }, sdk.clone().apply { this[780+75]=0 })) {
            file.writeBytes(bad)
            rejected()
            assertArrayEquals(bad,file.readBytes())
        }
        assertTrue(file.delete())
        for (other in listOf(root.resolve("$name.dll"),file.resolveSibling("$name.Other.dll"),
            root.resolve("Crying Suns_Data/Plugins/$name.dll"))) {
            other.parentFile!!.mkdirs()
            other.writeBytes(sdk)
            rejected()
            assertTrue(other.delete())
        }
        assertFalse(root.resolve("BepInEx").exists())
    }
    @Test fun officialEosConfigLocationAndSchemaDoNotBypassActualProtectionMarkers() {
        val files=temp.newFolder("eos-config-records").canonicalFile
        val root=files.resolve("Example")
        val epic=epicFixture(root)
        val location="Crying Suns_Data/StreamingAssets/EOS/EpicOnlineServicesConfig.json"
        val text="""{"productName":"Fixture","productID":"fake-product","sandboxID":"fake-sandbox","deploymentID":"fake-deployment","clientID":"fake-client","clientSecret":"fake-not-real-secret","isServer":false,"productVersion":"1.0"}"""
        val config=root.resolve(location).apply { parentFile!!.mkdirs(); writeText(text) }
        fun review() = UnitySetup.review(root,files,UnitySetup.Source.en,epic=epic)
        fun rejected() = assertEquals(UnitySetup.BlockReason.ONLINE,assertThrows(UnitySetup.Blocked::class.java) { review() }.reason)
        val plan=review()
        assertTrue(plan.storeServicePresent)
        assertFalse(plan.files.any { it.contains("EpicOnlineServicesConfig") })
        assertEquals(text,config.readText())
        assertThrows(IllegalArgumentException::class.java) {
            UnitySetup.execute(root,files,plan,null,false,false,{}) { error("no download") }
        }
        for (marker in listOf("EasyAntiCheat","Multiplayer.dll","OnlineLobby.dll")) {
            val other=root.resolve(marker).apply { writeText("synthetic marker") }
            rejected()
            assertTrue(other.delete())
        }
        for (bad in listOf("{}",text.replace("false","true"),text.dropLast(1)+",\"antiCheat\":true}",text+" garbage")) {
            config.writeText(bad)
            rejected()
            assertEquals(bad,config.readText())
        }
        assertTrue(config.delete())
        val wrong=root.resolve("EpicOnlineServicesConfig.json").apply { writeText(text) }
        rejected()
        assertEquals(text,wrong.readText())
        assertFalse(root.resolve("BepInEx").exists())
    }

}
