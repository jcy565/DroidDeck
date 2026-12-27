package com.droiddeck.launcher.files

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GraphicsInventoryTest {
    @get:Rule val temp = TemporaryFolder()
    private fun put(root: File, path: String, value: String) = root.resolve(path).apply {
        parentFile!!.mkdirs()
        writeText(value)
    }

    @Test fun nonKoreanRecommendationReasonDoesNotHideOrChangeValidatedValue() {
        val offered = listOf(GraphicsInventory.Field(1,"game","graphics.ini","ShadowQuality","4","quality","fixture",listOf("2")))
        fun recommendation(reason: String): GraphicsInventory.Recommendation =
            GraphicsInventory.parseProposal("""{"changes":[{"id":1,"value":"2","reason":"$reason"}]}""",offered,true).single()
        val translated = recommendation("그림자 품질 낮춤")
        assertEquals("그림자 품질 낮춤",translated.displayReason())
        assertEquals("FPS 제한 조정",recommendation("FPS 제한 조정").displayReason())
        for (reason in listOf("shadow quality 4→2 降低阴影开销","Lower quality","품질 降低")) {
            val result = recommendation(reason)
            assertEquals("2",result.proposed)
            assertEquals(reason,result.reason)
            assertEquals("AI 추천 이유를 한국어로 생성하지 못했어요.",result.displayReason())
        }
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.parseProposal("""{"changes":[{"id":1,"value":"3","reason":"降低"}]}""",offered,true)
        }
    }


    @Test fun exactResourceDetailsAreVisibleButCannotBeSuggestedOrWrittenWithoutVerifiedRanges() {
        val game = temp.newFolder("detail-game").canonicalFile
        val prefix = temp.newFolder("detail-profile").resolve("compatdata/99/pfx").apply { mkdirs() }
        val text = "[Rendering]\nGrassDensity=2400\nMaxTextureSize=2048\nTextureMemoryBudget=600\n" +
            "TextureInFlightCountBudget=12\nTextureStreamingDistanceLimitSq=40000\n" +
            "CascadeShadowDistanceScale0=1\nMeshLODdistanceScale=1\nSSREnabled=true\n" +
            "[Rendering/SpeedTree]\nGrassDistanceScale=1.5\nFoliageShadowDistanceScale=12\n" +
            "[Rendering/Shadows]\nScreenShadows=true\n[Other]\nGrassDensity=9999\n" +
            "[Account]\nTextureMemoryBudget=8888\n[PostProcess]\nFSR2Quality=2\n"
        val file = put(prefix,"drive_c/users/steamuser/Documents/Example/dx12user.settings",text)
        val report = GraphicsInventory.inspect(game,prefix,"99")
        val details = report.fields.filter { it.kind == "observed_detail" }
        assertEquals(9,details.size)
        assertTrue(details.none { it.key.startsWith("Other/") || it.key.startsWith("Account/") })
        assertFalse(report.fields.any { it.key.endsWith("FSR2Quality") })
        val directed = GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        assertTrue(directed.filter { it.kind == "observed_detail" }.all { it.choices.isEmpty() })
        val plan = GraphicsProfileScoring.plan(report.fields,GraphicsGoal.PERFORMANCE,
            GraphicsProfileScoring.Device(2000,7072,8,720,0))
        assertEquals(report.fields.size,plan.evaluations.size)
        assertTrue(plan.evaluations.filter { it.field.kind == "observed_detail" }.all {
            it.choice == it.field.current && it.currentScore == null
        })
        val field = details.first()
        val proposal = """{"changes":[{"id":${field.id},"value":"1000","reason":"부하 감소"}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.parseProposal(proposal,report.fields,combined=true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.rewrite(file.readBytes(),"settings",listOf(GraphicsInventory.Recommendation(field,"1000","부하 감소")))
        }
        assertEquals(text,file.readText())
    }


    @Test fun rendererDocumentsCanExposeMoreThanOldTwelveOrThirtyTwoFieldBudget() {
        val game = temp.newFolder("wide-detail-game").canonicalFile
        val prefix = temp.newFolder("wide-detail-profile").resolve("compatdata/99/pfx").apply { mkdirs() }
        val keys = listOf(
            "rendering/grassdensity",
            "rendering/maxtexturesize",
            "rendering/texturememorybudget",
            "rendering/textureinflightcountbudget",
            "rendering/textureinflightcountbudgetloadingmode",
            "rendering/texturestreamingdistancelimitsq",
            "rendering/texturestreamingcharacterdistancelimitsq",
            "rendering/texturestreamingheadsdistancelimitsq",
            "rendering/maxtextureanizotropy",
            "rendering/meshloddistancescale",
            "rendering/meshrenderingdistancescale",
            "rendering/terrainreadaheaddistance",
            "rendering/terrainscreenspaceerrorthreshold",
            "rendering/terrainscreenspaceerrorthresholdfar",
            "rendering/globaloceantesselationfactor",
            "rendering/cascadeshadowdistancescale0",
            "rendering/cascadeshadowdistancescale1",
            "rendering/cascadeshadowdistancescale2",
            "rendering/cascadeshadowdistancescale3",
            "rendering/decalsspawndistancecutoff",
            "rendering/decalschance",
            "rendering/speedtree/grassdistancescale",
            "rendering/speedtree/foliagedistancescale",
            "rendering/speedtree/foliageshadowdistancescale",
            "rendering/speedtree/srtgrassextrarange",
            "levelofdetail/decalshidedistance",
            "levelofdetail/dynamicdecalshidedistance",
            "levelofdetail/swarmhidedistance",
            "levelofdetail/stripehidedistance",
            "levelofdetail/dimmerhidedistance",
            "budget/terraintilemipdatabudget",
            "postprocess/motionblurintensity"
        )
        val source = buildString {
            append("[Viewport]\nResolution=\"1280x720\"\nVSync=true\n[Engine]\nLimitFPS=60\n")
            keys.groupBy { it.substringBeforeLast('/') }.forEach { (section, fields) ->
                append("[$section]\n")
                fields.forEach { append(it.substringAfterLast('/') + "=10\n") }
            }
        }
        put(prefix,"drive_c/users/steamuser/Documents/Synthetic/dx12user.settings",source)
        // Other scopes exist and must not starve the renderer Documents inventory.
        put(prefix,"drive_c/users/steamuser/AppData/Local/Synthetic/graphics.ini","[Graphics]\nShadowQuality=3")
        put(prefix,"drive_c/users/steamuser/Saved Games/Synthetic/video.ini","[Graphics]\nVSync=true")
        val report = GraphicsInventory.inspect(game,prefix,"99")
        assertEquals(keys.size,report.fields.count { it.kind == "observed_detail" })
        assertTrue(report.fields.size > 32)
        assertTrue(report.fields.any { it.key.endsWith("ShadowQuality") })
    }

    @Test fun scopedRendererSettingsSupportQuotedResolutionAndExactHierarchicalFields() {
        val root = temp.newFolder("render-game").canonicalFile
        val prefix = temp.newFolder("compatdata","99","pfx").canonicalFile
        val backup = temp.newFolder("render-backup").canonicalFile
        // Synthetic exact key grammar; no actual player file or account data.
        val content = "[Viewport]\r\nResolution=\"1920x1080\"\r\nVSync=true\r\n" +
            "[Rendering/RT]\r\nEnableRT=true\r\nUnknown.EnableRT=true\r\n" +
            "[Rendering/Shadows]\r\nScreenShadows=true\r\n" +
            "[Engine]\r\nLimitFPS=90\r\n[Other]\r\nEnableRT=true\r\n" +
            "[PostProcess]\r\nFSR2Quality=2\r\n"
        val file = put(prefix,"drive_c/users/steamuser/Documents/Example/dx12user.settings",content)
        val report = GraphicsInventory.inspect(root,prefix,"99")
        val fields = report.fields.associateBy { it.key }
        assertEquals(setOf("Viewport/Resolution","Viewport/VSync","Rendering/RT/EnableRT",
            "Rendering/Shadows/ScreenShadows","Engine/LimitFPS"),fields.keys)
        val resolution = fields.getValue("Viewport/Resolution")
        assertEquals("1920x1080",resolution.current)
        assertEquals("resolution_pair",resolution.kind)
        val offered = GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        val options = offered.single { it.id == resolution.id }
        assertTrue("1280x720" in options.choices)
        assertFalse("1280x600" in options.choices)
        val (prompt,presented) = requireNotNull(GraphicsInventory.actionableExcerpt(
            report.copy(fields=offered),"Synthetic device"))
        assertTrue(prompt.contains("Viewport/Resolution height=1080 (resolution_pair_height) allowed="))
        assertFalse(prompt.contains("allowed=1280x720"))
        val alias = """{"changes":[{"id":${resolution.id},"value":"720","reason":"해상도 부하 감소"}]}"""
        val aliased = GraphicsInventory.parseProposal(alias,presented,true).single()
        assertEquals("1280x720",aliased.proposed)
        val widthOnly=alias.replace("\"720\"","\"1280\"")
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.parseProposal(widthOnly,presented,true)
        }
        fun proposal(w: String) = """{"changes":[{"id":${resolution.id},"value":"$w","reason":"해상도 부하 감소"}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            GraphicsInventory.parseProposal(proposal("1280x600"),offered,true)
        }
        val change = GraphicsInventory.parseProposal(proposal("1280x720"),offered,true)
            .map { it.copy(field=resolution) }
        assertTrue(GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.QUALITY)
            .filter { it.key.endsWith("EnableRT") }.all { it.choices.isEmpty() })
        UniversalGraphicsChanges.apply(backup,root,prefix,"99",report,change)
        assertArrayEquals(content.replaceFirst("1920x1080","1280x720").toByteArray(),file.readBytes())
        UniversalGraphicsChanges.restore(backup,root,prefix,"99")
        assertArrayEquals(content.toByteArray(),file.readBytes())
    }

    @Test fun discoversActualFieldsAcrossFormatsAndOnlyVerifiedPrefixWithoutSaveData() {
        val root = temp.newFolder("game").canonicalFile
        val ini = put(root,"config/graphics.ini","[Graphics]\nShadowQuality=3\nTextureQuality=2\nPassword=PRIVATE_FIXTURE\n")
        val json = put(root,"display.json","""{"graphics":{"VSync":true,"ShadowQuality":4},"account":{"RenderScale":100},"name":"PRIVATE_FIXTURE"}""")
        put(root,"saves/graphics.ini","[Graphics]\nShadowQuality=5")
        put(root,"credentials/settings.ini","[Graphics]\nShadowQuality=5")
        val prefix = temp.newFolder("steamapps").resolve("compatdata/1145350/pfx").apply { mkdirs() }
        val settings = put(prefix,"drive_c/users/steamuser/Saved Games/Game/GlobalSettingsWin.sjson","{\n VSync = false\n RenderScale = 100\n}\n")
        put(prefix,"drive_c/users/steamuser/Saved Games/Game/Profile1.sav","Secret=PRIVATE_FIXTURE")
        val other = prefix.parentFile!!.parentFile!!.resolve("22/pfx").apply { mkdirs() }
        put(other,"drive_c/users/steamuser/Documents/video.ini","VSync=true")
        val report = GraphicsInventory.inspect(root,prefix,"1145350")
        assertTrue(report.prefixVerified)
        assertEquals(setOf("3","2","true","4","false","100"),report.fields.map { it.current }.toSet())
        assertTrue(report.fields.none { it.file.contains("saves",true) || it.key.contains("account",true) })
        val (prompt,offered) = GraphicsInventory.excerpt(report,"RAM 3 GB, real FPS not measured")
        assertEquals(report.fields,offered)
        assertFalse(prompt.contains("PRIVATE_FIXTURE"))
        assertFalse(prompt.contains(root.path))
        assertFalse(prompt.contains("Profile1"))
        assertTrue(prompt.contains("ShadowQuality=3"))
        assertTrue(prompt.contains("RenderScale=100"))
        assertFalse(GraphicsInventory.inspect(root,other,"1145350").prefixVerified)
        assertEquals(4,GraphicsInventory.inspect(root,other,"1145350").fields.size)
        assertTrue(ini.readText().contains("PRIVATE_FIXTURE"))
        assertTrue(json.readText().contains("ShadowQuality"))
        assertTrue(settings.readText().contains("RenderScale = 100"))
    }

    @Test fun addedShortcutLaunchIdUsesOnlyItsOwnSignedOrUnsignedCompatdataAndRestoresSettings() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val root = temp.newFolder("epic-graphics").canonicalFile
        val compatdata = temp.newFolder("steamapps").resolve("compatdata").apply { mkdirs() }
        // Same encoding used by AddedGames, not a Steam app ID or a guessed folder.
        val appId = 0x81234567L
        val launchId = java.lang.Long.toUnsignedString((appId shl 32) or 0x02000000L)
        val prefix = compatdata.resolve("$appId/pfx").apply { mkdirs() }
        val legacy = compatdata.resolve("${appId.toInt()}/pfx").apply { mkdirs() }
        val other = compatdata.resolve("${appId+1}/pfx").apply { mkdirs() }
        val original = "ShadowQuality=4\n"
        val own = put(prefix,"drive_c/users/steamuser/AppData/Local/Game/graphics.ini",original)
        val signed = put(legacy,"drive_c/users/steamuser/AppData/Local/Game/graphics.ini","ShadowQuality=3")
        val foreign = put(other,"drive_c/users/steamuser/AppData/Local/Game/graphics.ini","ShadowQuality=5")
        val save = put(prefix,"drive_c/users/steamuser/Saved Games/Game/profile.sav","unchanged")
        val report = GraphicsInventory.inspect(root,prefix,launchId)
        assertTrue(report.prefixVerified)
        assertEquals(listOf("4"),report.fields.map { it.current })
        assertEquals(listOf("3"),GraphicsInventory.inspect(root,legacy,launchId).fields.map { it.current })
        assertFalse(GraphicsInventory.inspect(root,other,launchId).prefixVerified)
        assertFalse(GraphicsInventory.inspect(root,prefix,java.lang.Long.toUnsignedString((appId shl 32) or 0x01000000L)).prefixVerified)
        val link = temp.newFolder("fake-prefix").resolve("compatdata/$appId/pfx")
        link.parentFile!!.mkdirs()
        java.nio.file.Files.createSymbolicLink(link.toPath(),prefix.toPath())
        assertFalse(GraphicsInventory.inspect(root,link,launchId).prefixVerified)
        val runtime = GraphicsOptimizationCoordinator.options(context,launchId,report.fields.size+1)
        val graphics = report.fields.single()
        val cap = runtime.single { it.field.kind == "runtime_fps_limit" }.field
        val changes = GraphicsInventory.parseProposal(
            """{"changes":[{"id":${graphics.id},"value":"2","reason":"그림자 부하 절감"},{"id":${cap.id},"value":"30","reason":"프레임 상한"}]}""",
            report.fields + runtime.map { it.field })
        val key = requireNotNull(com.droiddeck.launcher.session.SessionPrefs.fpsLimitKey(com.droiddeck.launcher.session.SessionService.MODE_RUN,launchId))
        val previous = com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key)
        GraphicsOptimizationCoordinator.apply(context,root,prefix,launchId,report,runtime,changes)
        assertEquals("ShadowQuality=2\n",own.readText())
        assertEquals(30,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        assertTrue(GraphicsOptimizationCoordinator.hasBackup(context,root,prefix,launchId))
        assertTrue(runCatching { GraphicsOptimizationCoordinator.restore(context,root,other,launchId) }.isFailure)
        assertEquals(30,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        GraphicsOptimizationCoordinator.restore(context,root,prefix,launchId)
        assertEquals(original,own.readText())
        assertEquals(previous,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        assertEquals("ShadowQuality=3",signed.readText())
        assertEquals("ShadowQuality=5",foreign.readText())
        assertEquals("unchanged",save.readText())
    }

    @Test fun largeInstallationAndNoisyPrefixCannotStarveOtherVerifiedSettingsScopes() {
        val root = temp.newFolder("large-game").canonicalFile
        val prefix = temp.newFolder("large-prefix").resolve("compatdata/1145350/pfx").apply { mkdirs() }
        val noise = root.resolve("assets").apply { mkdirs() }
        val documents = prefix.resolve("drive_c/users/steamuser/Documents/HugeGame").apply { mkdirs() }
        repeat(4005) {
            noise.resolve("asset-$it.bin").createNewFile()
            documents.resolve("asset-$it.bin").createNewFile()
        }
        val target = put(prefix,"drive_c/users/steamuser/AppData/Local/Game/graphics.ini","ShadowQuality=4\n")
        val save = put(prefix,"drive_c/users/steamuser/Saved Games/Game/profile.sav","private fixture")
        var checks = 0
        val report = GraphicsInventory.inspect(root,prefix,"1145350") { checks++ }
        assertTrue(report.prefixVerified)
        assertTrue(report.partial)
        assertTrue(checks <= 4000 + 8) // At most one terminating check per scope.
        assertEquals(listOf("4"),report.fields.map { it.current })
        val change = GraphicsInventory.parseProposal(
            """{"changes":[{"id":${report.fields.single().id},"value":"2","reason":"그림자 부하 절감"}]}""",report.fields)
        val backups = temp.newFolder("large-game-backups").canonicalFile
        UniversalGraphicsChanges.apply(backups,root,prefix,"1145350",report,change)
        assertEquals("ShadowQuality=2\n",target.readText())
        UniversalGraphicsChanges.restore(backups,root,prefix,"1145350")
        assertEquals("ShadowQuality=4\n",target.readText())
        assertEquals("private fixture",save.readText())
    }

    @Test fun observedUnrealUserSettingsAreScopedWithoutReadingSaveGamesOrInventingValues() {
        val root = temp.newFolder("unreal-game").canonicalFile
        val prefix = temp.newFolder("unreal-profile").resolve("compatdata/7654321/pfx").apply { mkdirs() }
        val game = prefix.resolve("drive_c/users/steamuser/AppData/Local/Example")
        val text = "[/Script/Engine.GameUserSettings]\r\nResolutionSizeX=1920\r\nResolutionSizeY=1080\r\nLastUserConfirmedResolutionSizeX=1920\r\nbUseVSync=True\r\n[ScalabilityGroups]\r\nsg.ResolutionQuality=100.000000\r\nsg.GlobalIlluminationQuality=3\r\nsg.ShadowQuality=4\r\nsg.Test.CPUPerfIndexOverride=5\r\n"
        val settings = put(game,"Saved/Config/Windows/GameUserSettings.ini",text)
        val save = put(game,"Saved/SaveGames/GameUserSettings.ini","ShadowQuality=5")
        val other = put(game,"Saved/Config/Windows/otherGraphics.ini","TextureQuality=3")
        val report = GraphicsInventory.inspect(root,prefix,"7654321")
        assertEquals(6,report.fields.size)
        assertTrue(report.fields.all { it.file == "GameUserSettings.ini" })
        val offered = GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        fun chosen(key: String) = offered.single { it.key.endsWith(key) }
        val width = chosen("/ResolutionSizeX")
        val height = chosen("/ResolutionSizeY")
        val sync = chosen("/bUseVSync")
        val scale = chosen("/sg.ResolutionQuality")
        val gi = chosen("/sg.GlobalIlluminationQuality")
        val shadow = chosen("/sg.ShadowQuality")
        assertEquals(listOf("False"),sync.choices)
        assertTrue("75" in scale.choices)
        assertTrue("2" in gi.choices)
        assertTrue("3" in shadow.choices)
        fun plan(vararg fields: Pair<GraphicsInventory.Field,String>) =
            """{"changes":[${fields.joinToString(",") { (f,v) -> """{"id":${f.id},"value":"$v","reason":"검토한 그래픽 변경"}""" }}]}"""
        val changes = GraphicsInventory.parseProposal(plan(width to "1280",height to "720",sync to "False",scale to "75",gi to "2"),offered,true)
        assertTrue(runCatching { GraphicsInventory.parseProposal(plan(shadow to "5"),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(plan(scale to "110"),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(plan(width to "1280"),offered,true) }.isFailure)
        val backups = temp.newFolder("unreal-backups").canonicalFile
        UniversalGraphicsChanges.apply(backups,root,prefix,"7654321",report,changes.map { it.copy(field = report.fields.single { f -> f.id == it.field.id }) })
        assertEquals(text.replace("ResolutionSizeX=1920\r\nResolutionSizeY=1080","ResolutionSizeX=1280\r\nResolutionSizeY=720")
            .replace("bUseVSync=True","bUseVSync=False").replace("sg.ResolutionQuality=100.000000","sg.ResolutionQuality=75")
            .replace("sg.GlobalIlluminationQuality=3","sg.GlobalIlluminationQuality=2"),settings.readText())
        UniversalGraphicsChanges.restore(backups,root,prefix,"7654321")
        assertEquals(text,settings.readText())
        assertEquals("ShadowQuality=5",save.readText())
        assertEquals("TextureQuality=3",other.readText())
        put(prefix,"drive_c/users/steamuser/AppData/Local/Another/Saved/Config/WindowsNoEditor/GameUserSettings.ini",text)
        assertTrue(GraphicsInventory.inspect(root,prefix,"7654321").fields.isEmpty())
    }

    @Test fun sjsonScalarCommentsSurviveReviewApplyAndRestoreWhileBlockCommentsAreRejected() {
        val root = temp.newFolder("sjson-comments").canonicalFile
        val backups = temp.newFolder("sjson-comments-backup").canonicalFile
        val source = "\uFEFF{\r\n // ShadowQuality = 5\r\n ShadowQuality = 4, // picture quality\r\n VSync = true // display sync\r\n MusicVolume = 75 // keep\r\n}\r\n"
        val settings = put(root,"GlobalSettingsWin.sjson", source)
        val unsupported = put(root,"otherSettings.sjson","{\n /*\n TextureQuality = 5\n */\n RenderScale = 100\n}\n")
        val unsupportedBefore = unsupported.readBytes()
        val report = GraphicsInventory.inspect(root,null,null)
        assertEquals(setOf("ShadowQuality","VSync"), report.fields.map { it.key }.toSet())
        assertTrue(report.fields.all { it.file == "GlobalSettingsWin.sjson" })
        val shadow = report.fields.single { it.key == "ShadowQuality" }
        val sync = report.fields.single { it.key == "VSync" }
        val proposal = """{"changes":[{"id":${shadow.id},"value":"2","reason":"그림자 부하 절감"},{"id":${sync.id},"value":"false","reason":"수직 동기화 변경"}]}"""
        val changes = GraphicsInventory.parseProposal(proposal,report.fields)
        val original = settings.readBytes()
        UniversalGraphicsChanges.apply(backups,root,null,null,report,changes)
        assertEquals(source.replace("ShadowQuality = 4,","ShadowQuality = 2,").replace("VSync = true","VSync = false"),settings.readText())
        assertArrayEquals(unsupportedBefore,unsupported.readBytes())
        UniversalGraphicsChanges.restore(backups,root,null,null)
        assertArrayEquals(original,settings.readBytes())
        assertArrayEquals(unsupportedBefore,unsupported.readBytes())
    }

    @Test fun unsupportedDuplicateAssignmentsAreNotOfferedOrWritten() {
        val root = temp.newFolder("ambiguous-graphics").canonicalFile
        val backups = temp.newFolder("ambiguous-backups").canonicalFile
        val original = "\uFEFF[Graphics]\r\nShadowQuality=4\r\nshadowquality=2 ; custom\r\nVSync=true\r\nVSync=\"auto\"\r\nTextureQuality=3\r\n[Other]\r\nShadowQuality=1\r\n"
        val ini = put(root,"graphics.ini",original)
        val sjson = put(root,"GameSettings.sjson","{\n RenderScale = 100\n RenderScale = DefaultScale\n Bloom = true\n}\n")
        val report = GraphicsInventory.inspect(root,null,null)
        assertEquals(setOf("Graphics/TextureQuality","Other/ShadowQuality","Bloom"),report.fields.map { it.key }.toSet())
        val texture = report.fields.single { it.key == "Graphics/TextureQuality" }
        val change = GraphicsInventory.parseProposal(
            """{"changes":[{"id":${texture.id},"value":"2","reason":"텍스처 부하 절감"}]}""", report.fields)
        val sjsonBytes = sjson.readBytes()
        val oldBytes = ini.readBytes()
        UniversalGraphicsChanges.apply(backups,root,null,null,report,change)
        assertEquals(original.replace("TextureQuality=3","TextureQuality=2"),ini.readText())
        assertArrayEquals(sjsonBytes,sjson.readBytes())
        UniversalGraphicsChanges.restore(backups,root,null,null)
        assertArrayEquals(oldBytes,ini.readBytes())
        assertArrayEquals(sjsonBytes,sjson.readBytes())
    }

    @Test fun acceptsModelChoiceOnlyForObservedSafeNumericAndBooleanFields() {
        val root = temp.newFolder("example").canonicalFile
        put(root,"graphics.ini","ShadowQuality=4\nVSync=true\nResolutionWidth=1920\nResolutionHeight=1080\n")
        put(root,"video.json","""{"ShadowQuality":2,"ShadowQuality":4}""")
        val report = GraphicsInventory.inspect(root,null,null)
        assertEquals(4,report.fields.size)
        val shadow = report.fields.single { it.key == "ShadowQuality" }
        val sync = report.fields.single { it.key == "VSync" }
        val width = report.fields.single { it.kind == "width" }
        val valid = """{"changes":[{"id":${shadow.id},"value":"2","reason":"그림자 부하를 줄여요"},{"id":${sync.id},"value":"false","reason":"동기화를 조정해요"}]}"""
        val changes = GraphicsInventory.parseProposal(valid,report.fields)
        assertEquals(listOf("2","false"),changes.map { it.proposed })
        assertTrue(runCatching { GraphicsInventory.parseProposal(valid.replace("\"value\":\"2\"","\"value\":\"20\""),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(valid.replace("\"id\":${shadow.id}","\"id\":999"),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(valid.replace("\"value\":\"false\"","\"value\":\"1\""),report.fields) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal("""{"changes":[{"id":${width.id},"value":"1280","reason":"축소"}]}""",report.fields) }.isFailure)
        assertTrue(GraphicsInventory.parseProposal("""{"changes":[]}""",report.fields).isEmpty())
        val changed = root.resolve("graphics.ini")
        changed.writeText(changed.readText().replace("ShadowQuality=4","ShadowQuality=1"))
        val updated = GraphicsInventory.inspect(root,null,null)
        assertNotEquals(GraphicsInventory.excerpt(report,"same").first,GraphicsInventory.excerpt(updated,"same").first)
    } 
    @Test fun oneApprovalRewritesOnlyReviewedScalarsAcrossGameAndPrefixAndRestoresBytes() {
        val root = temp.newFolder("game-apply").canonicalFile
        val backups = temp.newFolder("backups").canonicalFile
        val ini = put(root,"graphics.ini","\uFEFF[Graphics]\r\nShadowQuality = 3\r\nMusicVolume=80\r\n")
        val prefix = temp.newFolder("steamapps").resolve("compatdata/1145350/pfx").apply { mkdirs() }
        val sjson = put(prefix,"drive_c/users/steamuser/Saved Games/Synthetic/GameSettings.sjson","{\n  VSync = true,\n  DialogueVolume = 70,\n}\n")
        val save = put(prefix,"drive_c/users/steamuser/Saved Games/Synthetic/Profile.sav","unchanged")
        val originalIni = ini.readBytes()
        val originalSjson = sjson.readBytes()
        val report = GraphicsInventory.inspect(root,prefix,"1145350")
        val shadow = report.fields.single { it.key.endsWith("ShadowQuality") }
        val vsync = report.fields.single { it.key == "VSync" }
        val proposal = """{"changes":[{"id":${shadow.id},"value":"1","reason":"그림자 부하 절감"},{"id":${vsync.id},"value":"false","reason":"동기화 변경"}]}"""
        val reviewed = GraphicsInventory.parseProposal(proposal,report.fields)
        ini.appendText("; external change\r\n")
        assertTrue(runCatching { UniversalGraphicsChanges.apply(backups,root,prefix,"1145350",report,reviewed) }.isFailure)
        assertFalse(UniversalGraphicsChanges.hasBackup(backups,root,prefix,"1145350"))
        ini.writeBytes(originalIni)
        UniversalGraphicsChanges.apply(backups,root,prefix,"1145350",report,reviewed)
        assertEquals("\uFEFF[Graphics]\r\nShadowQuality = 1\r\nMusicVolume=80\r\n",ini.readText())
        assertEquals("{\n  VSync = false,\n  DialogueVolume = 70,\n}\n",sjson.readText())
        assertEquals("unchanged",save.readText())
        assertTrue(UniversalGraphicsChanges.hasBackup(backups,root,prefix,"1145350"))
        val applied = ini.readBytes()
        sjson.appendText("// external change\n")
        assertTrue(runCatching { UniversalGraphicsChanges.restore(backups,root,prefix,"1145350") }.isFailure)
        assertArrayEquals(applied,ini.readBytes())
        sjson.writeText("{\n  VSync = false,\n  DialogueVolume = 70,\n}\n")
        UniversalGraphicsChanges.restore(backups,root,prefix,"1145350")
        assertArrayEquals(originalIni,ini.readBytes())
        assertArrayEquals(originalSjson,sjson.readBytes())
        assertEquals("unchanged",save.readText())
        assertFalse(UniversalGraphicsChanges.hasBackup(backups,root,prefix,"1145350"))
    }

    @Test fun gameFileAndRuntimeCapApplyTogetherAndConflictProtectsBoth() {
        val context=org.robolectric.RuntimeEnvironment.getApplication()
        val root=temp.newFolder("integrated-game").canonicalFile
        val file=put(root,"graphics.ini","ShadowQuality=4\nTextureQuality=3\n")
        val original=file.readBytes()
        val gameId="123"
        val report=GraphicsInventory.inspect(root,null,gameId)
        val runtime=GraphicsOptimizationCoordinator.options(context,gameId,report.fields.size+1)
        val fps=runtime.single { it.field.kind=="runtime_fps_limit" }.field
        val graphic=report.fields.single { it.key=="ShadowQuality" }
        val offered=report.fields+runtime.map { it.field }
        val proposal="""{"changes":[{"id":${graphic.id},"value":"2","reason":"그림자 부하 절감"},{"id":${fps.id},"value":"30","reason":"프레임 상한으로 발열 제어"}]}"""
        val review=GraphicsInventory.parseProposal(proposal,offered)
        assertTrue(runCatching { GraphicsInventory.parseProposal(proposal.replace("\"value\":\"30\"","\"value\":\"31\""),offered) }.isFailure)
        val key=requireNotNull(com.droiddeck.launcher.session.SessionPrefs.fpsLimitKey(com.droiddeck.launcher.session.SessionService.MODE_RUN,gameId))
        val oldCap=com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key)
        val profile = RuntimeReview.evidence(context,gameId)
        assertTrue(runCatching {
            GraphicsOptimizationCoordinator.apply(context,root,null,gameId,report,runtime,review,
                reviewedProfile = profile.copy(mode = "stale-" + profile.mode))
        }.isFailure)
        assertArrayEquals(original,file.readBytes())
        assertFalse(GraphicsOptimizationCoordinator.hasBackup(context,root,null,gameId))
        GraphicsOptimizationCoordinator.apply(context,root,null,gameId,report,runtime,review,profile)
        assertEquals("ShadowQuality=2\nTextureQuality=3\n",file.readText())
        assertEquals(30,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        assertTrue(GraphicsOptimizationCoordinator.hasBackup(context,root,null,gameId))
        file.appendText("# user edit\n")
        assertTrue(runCatching { GraphicsOptimizationCoordinator.restore(context,root,null,gameId) }.isFailure)
        assertEquals(30,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        file.writeText("ShadowQuality=2\nTextureQuality=3\n")
        GraphicsOptimizationCoordinator.restore(context,root,null,gameId)
        assertArrayEquals(original,file.readBytes())
        assertEquals(oldCap,com.droiddeck.launcher.session.SessionPrefs.savedFpsLimit(context,key))
        assertFalse(GraphicsOptimizationCoordinator.hasBackup(context,root,null,gameId))
    }

    @Test fun onlyActionableObservationsReachModelAndNoOpDoesNotInvokeIt() {
        val root=temp.newFolder("actionable").canonicalFile
        val target=put(root,"graphics.ini","ShadowQuality=0\nTextureQuality=3\nMotionBlur=false\n")
        val report=GraphicsInventory.inspect(root,null,null)
        val fields=GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        val (prompt,offered)=requireNotNull(GraphicsInventory.actionableExcerpt(report.copy(fields=fields),"RAM 2GB"))
        assertEquals(listOf("TextureQuality"),offered.map { it.key })
        assertFalse(prompt.contains("ShadowQuality"))
        assertFalse(prompt.contains("MotionBlur"))
        val bad=fields.single { it.key=="ShadowQuality" }
        assertTrue(runCatching {
            GraphicsInventory.parseProposal("""{"changes":[{"id":${bad.id},"value":"0","reason":"유지"}]}""",offered,strictChoices=true)
        }.isFailure)
        target.writeText("ShadowQuality=0\nTextureQuality=0\nMotionBlur=false\n")
        val low=GraphicsInventory.inspect(root,null,null)
        assertNull(GraphicsInventory.actionableExcerpt(low.copy(fields=GraphicsInventory.choicesForGoal(low.fields,GraphicsGoal.PERFORMANCE)),"RAM 2GB"))
    }

    @Test fun goalAlternativesDoNotInventIdsOrAllowAlreadyLowValuesToIncrease() {
        val root=temp.newFolder("goal-candidates").canonicalFile
        val target=put(root,"graphics.ini","ShadowQuality=4\nMotionBlur=true\n")
        val initial=GraphicsInventory.inspect(root,null,null).fields
        val high=GraphicsInventory.choicesForGoal(initial,GraphicsGoal.PERFORMANCE)
        val quality=high.single { it.key=="ShadowQuality" }
        assertEquals(listOf("0","1","2","3"),quality.choices)
        val toggle=high.single { it.key=="MotionBlur" }
        assertEquals(listOf("false"),toggle.choices)
        assertTrue(runCatching {
            GraphicsInventory.parseProposal("""{"changes":[{"id":${quality.id},"value":"5","reason":"잘못된 값"}]}""",high,strictChoices=true)
        }.isFailure)
        target.writeText("ShadowQuality=0\nMotionBlur=false\n")
        val low=GraphicsInventory.choicesForGoal(GraphicsInventory.inspect(root,null,null).fields,GraphicsGoal.PERFORMANCE)
        assertTrue(low.all { it.choices.isEmpty() })
        assertTrue(GraphicsInventory.parseProposal("""{"changes":[]}""",low,strictChoices=true).isEmpty())
        assertTrue(runCatching {
            GraphicsInventory.parseProposal("""{"changes":[{"id":${quality.id},"value":"1","reason":"부하 증가"}]}""",low,strictChoices=true)
        }.isFailure)
    }

    @Test fun genericUserSettingsRequireOwnedDocumentsGraphicsSectionAndBooleanEvidence() {
        val root = temp.newFolder("install").canonicalFile
        val backups = temp.newFolder("history").canonicalFile
        val prefix = temp.newFolder("compatdata","123","pfx").canonicalFile
        val source = "\uFEFF[Rendering]\r\nBloom=true\r\nShadowQuality=3\r\nVSync=1\r\n[Input]\r\nMotionBlur=true\r\n"
        val documents = "drive_c/users/steamuser/Documents"
        val target = put(prefix,"$documents/Example/user.settings",source)
        val excluded = listOf(put(root,"Example/user.settings",source),
            put(prefix,"$documents/user.settings",source), put(prefix,"$documents/Saves/user.settings",source),
            put(prefix,"$documents/Example2/user.settings","[Audio]\nBloom=true"))
        val originals = excluded.map { it.readBytes() }
        assertTrue(GraphicsInventory.inspect(root,prefix,"124").fields.isEmpty())
        val report = GraphicsInventory.inspect(root,prefix,"123")
        val field = report.fields.single()
        assertEquals("Rendering/Bloom",field.key)
        val eligible = GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        val (prompt, offered) = requireNotNull(GraphicsInventory.actionableExcerpt(report.copy(fields = eligible),"GPU unknown"))
        assertTrue(prompt.contains("Rendering/Bloom=true") && prompt.contains("allowed=false"))
        assertFalse(prompt.contains("Input"))
        val reply = """{"changes":[{"id":${field.id},"value":"false","reason":"블룸 효과 부하 감소 예상"}]}"""
        val changes = GraphicsInventory.parseProposal(reply,offered,strictChoices = true).map { it.copy(field = field) }
        assertArrayEquals(source.toByteArray(),target.readBytes())
        UniversalGraphicsChanges.apply(backups,root,prefix,"123",report,changes)
        assertEquals(source.replace("Bloom=true","Bloom=false"),target.readText())
        assertTrue(runCatching { UniversalGraphicsChanges.restore(backups,root,prefix,"124") }.isFailure)
        UniversalGraphicsChanges.restore(backups,root,prefix,"123")
        assertArrayEquals(source.toByteArray(),target.readBytes())
        excluded.forEachIndexed { i, file -> assertArrayEquals(originals[i],file.readBytes()) }
    }

    @Test fun observedHairRayAndFsrBooleanSwitchesArePrioritizedAndSafelyRestored() {
        val root=temp.newFolder("portable-game").canonicalFile
        val backups=temp.newFolder("portable-backups").canonicalFile
        val prefix=temp.newFolder("compatdata","888","pfx").canonicalFile
        val original="[Rendering]\r\nHairWorksEnabled=true\r\nRTGlobalIllumination=true\r\nFSREnabled=false\r\nDLSSEnabled=false\r\nFSRQuality=2\r\nHairWorks=2\r\n[Input]\r\nEnableFSR=true\r\n"
        val config=put(prefix,"drive_c/users/steamuser/Documents/Example/dx12user.settings",original)
        val report=GraphicsInventory.inspect(root,prefix,"888")
        assertEquals(setOf("Rendering/HairWorksEnabled","Rendering/RTGlobalIllumination","Rendering/FSREnabled","Rendering/DLSSEnabled"),
            report.fields.map { it.key }.toSet())
        val performance=GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        fun field(name:String)=performance.single { it.key.endsWith("/$name") }
        assertEquals(listOf("false"),field("HairWorksEnabled").choices)
        assertEquals(listOf("false"),field("RTGlobalIllumination").choices)
        assertEquals(listOf("true"),field("FSREnabled").choices)
        assertTrue(field("DLSSEnabled").choices.isEmpty())
        val quality=GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.QUALITY)
        assertTrue(quality.all { it.choices.isEmpty() })
        val (prompt, offered)=requireNotNull(GraphicsInventory.actionableExcerpt(report.copy(fields=performance),"Adreno 740, available RAM 3GB, real FPS unknown"))
        assertTrue(prompt.contains("RTGlobalIllumination=true") && prompt.contains("FSREnabled=false"))
        assertFalse(prompt.contains("FSRQuality"))
        val output="""{"changes":[{"id":${field("HairWorksEnabled").id},"value":"false","reason":"헤어 렌더링 부하 감소"},{"id":${field("RTGlobalIllumination").id},"value":"false","reason":"광원 추적 부하 감소"},{"id":${field("FSREnabled").id},"value":"true","reason":"업스케일링 활성화"}]}"""
        val changes=GraphicsInventory.parseProposal(output,offered,true).map { change -> change.copy(field=report.fields.single { it.id==change.field.id }) }
        UniversalGraphicsChanges.apply(backups,root,prefix,"888",report,changes)
        assertEquals(original.replace("HairWorksEnabled=true","HairWorksEnabled=false").replace("RTGlobalIllumination=true","RTGlobalIllumination=false").replace("FSREnabled=false","FSREnabled=true"),config.readText())
        UniversalGraphicsChanges.restore(backups,root,prefix,"888")
        assertEquals(original,config.readText())
        config.writeText(original.replace("DLSSEnabled=false","DLSSEnabled=true"))
        val conflict=GraphicsInventory.choicesForGoal(GraphicsInventory.inspect(root,prefix,"888").fields,GraphicsGoal.PERFORMANCE)
        assertTrue(conflict.single { it.key.endsWith("/FSREnabled") }.choices.isEmpty())
    }

    @Test fun boundedExcerptKeepsHighImpactSettingsAndCompleteResolutionPairs() {
        val fields=mutableListOf<GraphicsInventory.Field>()
        fun add(scope:String,file:String,key:String,value:String,kind:String,choices:List<String>) {
            fields+=GraphicsInventory.Field(fields.size+1,scope,file,key,value,kind,"a".repeat(64),choices)
        }
        repeat(12) { add("game","config-$it.ini","Display/MotionBlur","true","toggle",listOf("false")) }
        repeat(8) {
            add("game","video-$it.ini","Display/ResolutionWidth","1920","width",listOf("1280"))
            add("game","video-$it.ini","Display/ResolutionHeight","1080","height",listOf("720"))
        }
        add("game","graphics.ini","Graphics/RTShadows","true","toggle",listOf("false"))
        add("game","graphics.ini","Graphics/FSREnabled","false","toggle",listOf("true"))
        val report=GraphicsInventory.Report(fields,30,false,false)
        val (prompt,offered)=requireNotNull(GraphicsInventory.actionableExcerpt(report,"x".repeat(950)))
        assertTrue(prompt.length<=2050)
        assertTrue(offered.any { it.key.endsWith("RTShadows") })
        assertTrue(offered.any { it.key.endsWith("FSREnabled") })
        for ((_,pair) in offered.filter { it.kind in setOf("width","height") }.groupBy { it.scope to it.file }) {
            assertEquals(setOf("width","height"),pair.map { it.kind }.toSet())
        }
    }

    @Test fun compactRecommendationStillUsesActualChoicesAndCompletePairs() {
        val fields = (1..12).map { id -> GraphicsInventory.Field(id,"game","video-$id.ini","Rendering/RTShadows","true","toggle","a".repeat(64),listOf("false")) }
        val report = GraphicsInventory.Report(fields,12,false,false)
        val (prompt,offered) = requireNotNull(GraphicsInventory.actionableExcerpt(report,"RAM 2192 MiB",compact=true))
        assertTrue(prompt.length <= 1200)
        assertEquals(6,offered.size)
        assertTrue(offered.all { it in fields })
        val omitted = fields.first { it !in offered }
        assertTrue(runCatching { GraphicsInventory.parseProposal("""{"changes":[{"id":${omitted.id},"value":"false","reason":"그림자 낮춤"}]}""",offered,true) }.isFailure)
        val pair = listOf(GraphicsInventory.Field(13,"game","screen.ini","Width","1920","width","b".repeat(64),listOf("1280")),GraphicsInventory.Field(14,"game","screen.ini","Height","1080","height","b".repeat(64),listOf("720")))
        val onlyPair = requireNotNull(GraphicsInventory.actionableExcerpt(report.copy(fields=pair),"RAM 2192 MiB",true)).second
        assertEquals(setOf("width","height"),onlyPair.map { it.kind }.toSet())
    }

    @Test fun installSiblingAndAppStorageAliasResolveOnlyOwnedProfile() {
        val files=temp.newFolder("os-storage").canonicalFile
        val alias=File(temp.root,"app-files-alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(),files.toPath())
        val library=files.resolve("linux/root/.local/share/Steam/steamapps")
        val install=library.resolve("common/SyntheticGame").apply { mkdirs() }
        val compatdata=library.resolve("compatdata").apply { mkdirs() }
        val own=compatdata.resolve("123/pfx").apply { mkdirs() }
        val config=put(own,"drive_c/users/steamuser/Documents/Example/dx12user.settings",
            "[Viewport]\nResolution=\"1440x900\"\n")
        val aliasRoot=alias.resolve(files.toPath().relativize(compatdata.toPath()).toString())
        val aliasPrefix=aliasRoot.resolve("123/pfx")
        assertNull(GraphicsInventory.resolvePrefix(aliasPrefix,"123") { listOf(aliasRoot) })
        val verified=GraphicsInventory.resolvePrefix(aliasPrefix,"123",alias,install) {
            error("valid cached path must not enumerate")
        }
        assertEquals(own,verified)
        assertEquals(own,GraphicsInventory.resolvePrefix(null,"123",alias,install) {
            error("owned install sibling must not enumerate")
        })
        val aliasInstall=alias.resolve(files.toPath().relativize(install.toPath()).toString())
        val byAlias=GraphicsInventory.resolvePrefixDetails(null,"123",alias,aliasInstall) {
            error("owned install alias must not enumerate")
        }
        assertEquals(own,byAlias.path)
        assertEquals(GraphicsInventory.PrefixStatus.INSTALL_LIBRARY,byAlias.status)
        assertEquals(own,GraphicsInventory.resolvePrefix(null,"123",alias) { listOf(aliasRoot) })
        val report=GraphicsInventory.inspect(install,verified,"123")
        assertTrue(report.prefixVerified)
        assertEquals("Viewport/Resolution",report.fields.single().key)
        assertTrue(config.isFile)
        val link=files.resolve("unsafe").apply {
            java.nio.file.Files.createSymbolicLink(toPath(),compatdata.toPath())
        }
        assertNull(GraphicsInventory.resolvePrefix(null,"123",alias) { listOf(alias.resolve(link.name)) })
        assertNull(GraphicsInventory.resolvePrefix(aliasPrefix,"456",alias,install) { listOf(aliasRoot) })
        compatdata.resolve("456").mkdirs()
        java.nio.file.Files.createSymbolicLink(compatdata.resolve("456/pfx").toPath(),own.toPath())
        assertNull(GraphicsInventory.resolvePrefix(null,"456",alias,install) { listOf(aliasRoot) })
    }

    @Test fun prefixDiagnosticsDistinguishMissingIdLibrariesAndConflictingProfilesWithoutPaths() {
        val storage=temp.newFolder("diagnostic-storage").canonicalFile
        val first=storage.resolve("first/steamapps/compatdata").apply { mkdirs() }
        val second=storage.resolve("second/steamapps/compatdata").apply { mkdirs() }
        val invalid=GraphicsInventory.resolvePrefixDetails(null,"unknown") { error("invalid ID must not enumerate") }
        assertEquals(GraphicsInventory.PrefixStatus.INVALID_ID,invalid.status)
        assertNull(invalid.path)
        assertEquals(GraphicsInventory.PrefixStatus.ROOTS_UNAVAILABLE,
            GraphicsInventory.resolvePrefixDetails(null,"123") { null }.status)
        assertEquals(GraphicsInventory.PrefixStatus.NO_ROOTS,
            GraphicsInventory.resolvePrefixDetails(null,"123") { emptyList() }.status)
        assertEquals(GraphicsInventory.PrefixStatus.NO_MATCH,
            GraphicsInventory.resolvePrefixDetails(null,"123") { listOf(first) }.status)
        val found=first.resolve("123/pfx").apply { mkdirs() }
        val match=GraphicsInventory.resolvePrefixDetails(null,"123") { listOf(first,second) }
        assertEquals(GraphicsInventory.PrefixStatus.REGISTERED_LIBRARY,match.status)
        assertEquals(found,match.path)
        second.resolve("123/pfx").mkdirs()
        val ambiguous=GraphicsInventory.resolvePrefixDetails(null,"123") { listOf(first,second) }
        assertEquals(GraphicsInventory.PrefixStatus.AMBIGUOUS,ambiguous.status)
        assertNull(ambiguous.path)
        val card=GraphicsInventory.resolvePrefixDetails(found,"123") { error("verified card must not enumerate") }
        assertEquals(GraphicsInventory.PrefixStatus.CARD,card.status)
        assertTrue(GraphicsInventory.PrefixStatus.entries.all { !it.label.contains(storage.path) && !it.label.contains("123") })
    }

    @Test fun reportsUnreadableSettingsAndMissingDocumentsWithoutInventingGraphicsFields() {
        val install=temp.newFolder("diagnostic-install").canonicalFile
        val prefix=temp.newFolder("diagnostic-prefix").resolve("compatdata/327/pfx").apply { mkdirs() }
        val invalid=install.resolve("graphics.ini").apply { writeBytes(byteArrayOf(0xff.toByte(),0xfe.toByte())) }
        val unsupported=put(install,"video.cfg","MusicVolume=30")
        val original=invalid.readBytes()
        val report=GraphicsInventory.inspect(install,prefix,"327")
        assertTrue(report.prefixVerified)
        assertFalse(report.documentsScanned)
        assertEquals(2,report.examined)
        assertEquals(1,report.unreadable)
        assertTrue(report.partial)
        assertTrue(report.fields.isEmpty())
        val doc=put(prefix,"drive_c/users/steamuser/Documents/SyntheticGame/user.settings","[Rendering]\nBloom=true")
        val scanned=GraphicsInventory.inspect(install,prefix,"327")
        assertTrue(scanned.documentsScanned)
        assertEquals(1,scanned.unreadable)
        assertEquals("Rendering/Bloom",scanned.fields.single().key)
        assertArrayEquals(original,invalid.readBytes())
        assertEquals("MusicVolume=30",unsupported.readText())
        assertEquals("[Rendering]\nBloom=true",doc.readText())
    }

    @Test fun missingCardPrefixResolvesExactRegisteredProfileAndRejectsAmbiguity() {
        val root=temp.newFolder("prefix-game").canonicalFile
        val active=temp.newFolder("active-steam").resolve("steamapps/compatdata").apply { mkdirs() }.canonicalFile
        val alternate=temp.newFolder("alternate-steam").resolve("steamapps/compatdata").apply { mkdirs() }.canonicalFile
        val foreign=active.resolve("999/pfx").apply { mkdirs() }
        val own=alternate.resolve("292030/pfx").apply { mkdirs() }
        val source="\uFEFF[Rendering]\r\nHairWorksEnabled=true\r\n"
        val ownFile=put(own,"drive_c/users/steamuser/Documents/Example/dx12user.settings",source)
        val foreignFile=put(foreign,"drive_c/users/steamuser/Documents/Example/dx12user.settings","[Rendering]\nHairWorksEnabled=false")
        assertNull(GraphicsInventory.resolvePrefix(null,"bad") { error("invalid ID must not enumerate") })
        val found=GraphicsInventory.resolvePrefix(null,"292030") { listOf(active,alternate,alternate) }
        assertEquals(own,found)
        assertEquals(own,GraphicsInventory.resolvePrefix(foreign,"292030") { listOf(active,alternate) })
        assertEquals(own,GraphicsInventory.resolvePrefix(own,"292030") { error("valid cached profile must not enumerate") })
        val report=GraphicsInventory.inspect(root,found,"292030")
        assertTrue(report.prefixVerified)
        assertEquals("true",report.fields.single().current)
        assertEquals(source,ownFile.readText())
        assertTrue(foreignFile.readText().endsWith("false"))
        active.resolve("292030").mkdirs()
        java.nio.file.Files.createSymbolicLink(active.resolve("292030/pfx").toPath(),own.toPath())
        assertEquals(own,GraphicsInventory.resolvePrefix(null,"292030") { listOf(active,alternate) })
        java.nio.file.Files.delete(active.resolve("292030/pfx").toPath())
        active.resolve("292030/pfx").mkdirs()
        assertNull(GraphicsInventory.resolvePrefix(null,"292030") { listOf(active,alternate) })
    }
    @Test fun threeObservedSettingsApplyTogetherAndPreserveExactOriginalBytesOnRestore() {
        val context=org.robolectric.RuntimeEnvironment.getApplication()
        val game=temp.newFolder("three-observed-settings").canonicalFile
        val prefix=temp.newFolder("compatdata","292030","pfx").canonicalFile
        val original="[Viewport]\r\nResolution=\"1920x1080\"\r\n[Rendering/RT]\r\nRTAOEnabled=true\r\n[Rendering]\r\nSSREnabled=true\r\n[Audio]\r\nMusicVolume=80\r\n"
        val file=put(prefix,"drive_c/users/steamuser/Documents/Example/user.settings",original)
        val id="292030"
        val report=GraphicsInventory.inspect(game,prefix,id)
        val runtime=GraphicsOptimizationCoordinator.options(context,id,report.fields.size+1)
        val profile=RuntimeReview.evidence(context,id)
        val offered=GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
        fun key(name:String)=offered.single { it.key==name }.id
        val result="""{"changes":[{"id":${key("Viewport/Resolution")},"value":"720","reason":"해상도 감소"},{"id":${key("Rendering/RT/RTAOEnabled")},"value":"false","reason":"광원 추적 감소"},{"id":${key("Rendering/SSREnabled")},"value":"false","reason":"반사 효과 감소"}]}"""
        val plan=GraphicsInventory.parseProposal(result,offered,true).map { row ->
            row.copy(field=report.fields.single { it.id==row.field.id })
        }
        file.appendText("; external configuration edit\r\n")
        val failure=assertThrows(com.droiddeck.launcher.session.AppEventLog.ModelFailure::class.java) {
            GraphicsOptimizationCoordinator.apply(context,game,prefix,id,report,runtime,plan,profile)
        }
        assertEquals(com.droiddeck.launcher.session.AppEventLog.Hint.GRAPHICS_STALE,failure.reason)
        assertFalse(GraphicsOptimizationCoordinator.hasBackup(context,game,prefix,id))
        assertTrue(file.readText().endsWith("; external configuration edit\r\n"))
        file.writeText(original)
        GraphicsOptimizationCoordinator.apply(context,game,prefix,id,report,runtime,plan,profile)
        assertEquals(original.replace("1920x1080","1280x720").replace("RTAOEnabled=true","RTAOEnabled=false").replace("SSREnabled=true","SSREnabled=false"),file.readText())
        assertTrue(GraphicsOptimizationCoordinator.hasBackup(context,game,prefix,id))
        GraphicsOptimizationCoordinator.restore(context,game,prefix,id)
        assertArrayEquals(original.toByteArray(),file.readBytes())
        assertFalse(GraphicsOptimizationCoordinator.hasBackup(context,game,prefix,id))
    }

}
