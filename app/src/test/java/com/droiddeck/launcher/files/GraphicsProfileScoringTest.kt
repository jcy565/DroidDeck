package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class GraphicsProfileScoringTest {
    @get:Rule val temp = TemporaryFolder()
    private val small = GraphicsProfileScoring.Device(2200,7072,8,1080,2)
    private val large = GraphicsProfileScoring.Device(4600,8192,8,1080,0)

    @Test fun fullInventoryIsScoredAndMoreThanSixChangesApplyAndRestore() {
        val root=temp.newFolder("game").canonicalFile
        val backup=temp.newFolder("backup").canonicalFile
        val text = listOf("ShadowQuality","TextureQuality","EffectsQuality","PostProcessQuality",
            "FoliageQuality","ViewDistanceQuality","AntiAliasingQuality","ReflectionQuality","GraphicsQuality")
            .joinToString("\r\n",postfix="\r\n") { "$it=4" } +
            "VSync=true\r\nFPSLimit=60\r\nRayTracing=true\r\n"
        val file=root.resolve("graphics.ini").apply { writeText(text) }
        val inventory=GraphicsInventory.inspect(root,null,null)
        assertEquals(12,inventory.fields.size)
        val plan=GraphicsProfileScoring.plan(inventory.fields,GraphicsGoal.PERFORMANCE,small)
        assertEquals(inventory.fields.map { it.id },plan.evaluations.map { it.field.id })
        assertTrue(plan.changes.size>6)
        assertEquals(text,file.readText())
        assertTrue(plan.changes.none { it.field.key in setOf("VSync","FPSLimit") })
        assertTrue(plan.evaluations.filter { it.choice!=it.field.current }.all {
            it.currentScore!=null && it.proposedScore!=null && it.proposedScore>it.currentScore
        })
        UniversalGraphicsChanges.apply(backup,root,null,null,inventory,plan.changes)
        assertNotEquals(text,file.readText())
        assertTrue(file.readText().contains("VSync=true"))
        assertTrue(file.readText().contains("FPSLimit=60"))
        UniversalGraphicsChanges.restore(backup,root,null,null)
        assertEquals(text,file.readText())
    }

    @Test fun performanceRanksEachQualityAxisAndKeepsConflictingOverallPreset() {
        val root = temp.newFolder("independent-quality").canonicalFile
        val backup = temp.newFolder("independent-backup").canonicalFile
        val original = "GraphicsQuality=4\nShadowQuality=4\nTextureQuality=4\nAntiAliasingQuality=4\nReflectionQuality=4\nEffectsQuality=4\nFoliageQuality=4\nVSync=true\nFPSLimit=60\n"
        val file = root.resolve("graphics.ini").apply { writeText(original) }
        val report = GraphicsInventory.inspect(root,null,null)
        val plan = GraphicsProfileScoring.plan(report.fields,GraphicsGoal.PERFORMANCE,small)
        fun row(p: GraphicsProfileScoring.Plan,k: String) = p.evaluations.single { it.field.key == k }
        assertEquals(report.fields.map { it.id },plan.evaluations.map { it.field.id })
        assertEquals("1",row(plan,"ShadowQuality").choice)
        assertEquals("2",row(plan,"TextureQuality").choice)
        assertEquals("2",row(plan,"AntiAliasingQuality").choice)
        assertEquals("0",row(plan,"ReflectionQuality").choice)
        assertEquals("4",row(plan,"GraphicsQuality").choice)
        assertNull(row(plan,"GraphicsQuality").proposedScore)
        assertTrue(row(plan,"GraphicsQuality").reason.contains("덮을 수 있어"))
        assertTrue(row(plan,"TextureQuality").reason.contains("선명도"))
        assertTrue(row(plan,"AntiAliasingQuality").reason.contains("계단 현상"))
        val squeezed = GraphicsProfileScoring.plan(report.fields,GraphicsGoal.PERFORMANCE,
            small.copy(freeMiB = 1300,thermal = 3))
        assertEquals("1",row(squeezed,"TextureQuality").choice)
        assertEquals("1",row(squeezed,"AntiAliasingQuality").choice)
        assertTrue(row(squeezed,"TextureQuality").reason.contains("메모리"))
        assertTrue(GraphicsProfileScoring.refinementFields(plan,report.fields,GraphicsGoal.PERFORMANCE)
            .none { it.key == "GraphicsQuality" })
        val preset = report.fields.single { it.key == "GraphicsQuality" }
        val raw = """{"changes":[{"id":${preset.id},"value":"1","reason":"낮은 전체 품질"}]}"""
        assertTrue(runCatching { GraphicsInventory.parseProposal(raw,report.fields) }.isFailure)
        assertTrue(GraphicsInventory.choicesForGoal(report.fields,GraphicsGoal.PERFORMANCE)
            .single { it.id==preset.id }.choices.isEmpty())
        assertEquals(original,file.readText())
        UniversalGraphicsChanges.apply(backup,root,null,null,report,plan.changes)
        assertTrue(file.readText().contains("TextureQuality=2"))
        assertTrue(file.readText().contains("ShadowQuality=1"))
        assertTrue(file.readText().contains("GraphicsQuality=4"))
        assertTrue(file.readText().contains("FPSLimit=60"))
        UniversalGraphicsChanges.restore(backup,root,null,null)
        assertEquals(original,file.readText())
    }

    @Test fun standaloneOverallPresetAndUnrealScalabilityAxesRemainEligible() {
        val root = temp.newFolder("standalone-preset").canonicalFile
        root.resolve("graphics.ini").writeText("GraphicsQuality=4\n")
        val one = GraphicsInventory.inspect(root,null,null).fields
        val plan = GraphicsProfileScoring.plan(one,GraphicsGoal.PERFORMANCE,small)
        assertEquals("1",plan.evaluations.single().choice)
        val fields = listOf("sg.ShadowQuality","sg.TextureQuality","sg.AntiAliasingQuality","sg.ReflectionQuality")
            .mapIndexed { i,k -> GraphicsInventory.Field(i+1,"game","GameUserSettings.ini",
                "ScalabilityGroups/$k","4","quality","d".repeat(64)) }
        val unreal = GraphicsProfileScoring.plan(fields,GraphicsGoal.PERFORMANCE,small)
        assertEquals(listOf("1","2","2","0"),unreal.evaluations.map { it.choice })
        assertTrue(unreal.changes.all { it.field.current == "4" })
    }

    @Test fun devicePressureChangesRelativeRankAndResolutionAxesStayTogether() {
        val root=temp.newFolder("device").canonicalFile
        root.resolve("graphics.ini").writeText("ShadowQuality=4\nResolutionWidth=1920\nResolutionHeight=1080\nRenderScale=1.0\n")
        val fields=GraphicsInventory.inspect(root,null,null).fields
        val low=GraphicsProfileScoring.plan(fields,GraphicsGoal.BALANCED,small)
        val high=GraphicsProfileScoring.plan(fields,GraphicsGoal.BALANCED,large)
        fun get(plan: GraphicsProfileScoring.Plan, key: String) = plan.evaluations.single { it.field.key==key }
        assertEquals("1",get(low,"ShadowQuality").choice)
        assertEquals("2",get(high,"ShadowQuality").choice)
        assertEquals("1280",get(low,"ResolutionWidth").choice)
        assertEquals("720",get(low,"ResolutionHeight").choice)
        assertEquals("1.0",get(low,"RenderScale").choice)
        assertTrue(low.evaluations.all { it.field in fields })
    }

    @Test fun moderateThermalPressureConstrainsBalancedTargetsWithoutSacrificingTextureOrForcingFps() {
        val root = temp.newFolder("moderate-heat").canonicalFile
        val original = "ResolutionWidth=1920\nResolutionHeight=1080\nShadowQuality=4\nTextureQuality=4\nAntiAliasingQuality=4\nVSync=true\nFPSLimit=60\n"
        val file = root.resolve("graphics.ini").apply { writeText(original) }
        val fields = GraphicsInventory.inspect(root,null,null).fields
        val cool = GraphicsProfileScoring.plan(fields,GraphicsGoal.BALANCED,large)
        val warmDevice = large.copy(thermal=2)
        val warm = GraphicsProfileScoring.plan(fields,GraphicsGoal.BALANCED,warmDevice)
        fun row(p: GraphicsProfileScoring.Plan,k: String) = p.evaluations.single { it.field.key==k }
        assertTrue(warmDevice.thermalPressure)
        assertFalse(large.copy(thermal=1).thermalPressure)
        assertFalse(large.copy(thermal=null).thermalPressure)
        assertEquals("900",row(cool,"ResolutionHeight").choice)
        assertEquals("720",row(warm,"ResolutionHeight").choice)
        assertEquals("1280",row(warm,"ResolutionWidth").choice)
        assertEquals("1",row(warm,"ShadowQuality").choice)
        assertTrue(row(warm,"ShadowQuality").reason.contains("발열"))
        assertTrue(row(warm,"ResolutionHeight").reason.contains("발열"))
        assertEquals("2",row(warm,"TextureQuality").choice)
        assertEquals("2",row(warm,"AntiAliasingQuality").choice)
        assertEquals("60",row(warm,"FPSLimit").choice)
        assertEquals("true",row(warm,"VSync").choice)
        assertEquals(original,file.readText())
    }

    @Test fun runtimeResolutionMatchesCompleteDimensionsNotOnlyHeight() {
        val runtime = GraphicsInventory.Field(100,"DroidDeck 실행 설정","고정 실행 해상도",
            "고정 실행 해상도","1080","runtime_resolution","a".repeat(64),listOf("720"))
        fun observe(id: Int, file: String, size: String) = GraphicsInventory.Field(id,"prefix",file,
            "Viewport/Resolution",size,"resolution_pair","b".repeat(64),emptyList())
        fun plan(vararg fields: GraphicsInventory.Field) =
            GraphicsProfileScoring.plan(listOf(*fields,runtime),GraphicsGoal.PERFORMANCE,small)
        fun selected(plan: GraphicsProfileScoring.Plan) = plan.evaluations.single { it.field.id == runtime.id }
        val wide = observe(1,"user.settings","1920x1080")
        val tall = observe(2,"dx12user.settings","1920x1200")
        val normal = plan(wide)
        assertEquals("720",selected(normal).choice)
        assertEquals("1280x720",normal.evaluations.single { it.field.id==1 }.choice)
        val different = plan(tall)
        assertEquals("1152x720",different.evaluations.single { it.field.id==2 }.choice)
        assertEquals("1080",selected(different).choice)
        assertFalse(different.changes.any { it.field.id==runtime.id })
        val conflicting = plan(wide,tall)
        assertEquals("1080",selected(conflicting).choice)
        assertFalse(conflicting.changes.any { it.field.id==runtime.id })
        val incomplete = GraphicsInventory.Field(3,"game","display.ini","ResolutionHeight",
            "720","height","c".repeat(64),emptyList())
        val partial = plan(wide,incomplete)
        assertEquals("1080",selected(partial).choice)
        assertFalse(partial.changes.any { it.field.id==runtime.id })
    }

    @Test fun splitResolutionRetainsExactAspectAndRejectsMixedDimensions() {
        val root = temp.newFolder("split-aspect").canonicalFile
        val backup = temp.newFolder("split-backup").canonicalFile
        val file = root.resolve("graphics.ini")
        val original = "[Display]\nResolutionWidth=1920\nResolutionHeight=1200\nRenderScale=1.0\n"
        file.writeText(original)
        val report = GraphicsInventory.inspect(root,null,null)
        val fields = report.fields
        val runtime = GraphicsInventory.Field(100,"runtime","render","resolution","1080","runtime_resolution",
            "a".repeat(64),listOf("720"))
        val offered = GraphicsInventory.choicesForGoal(fields,GraphicsGoal.PERFORMANCE)
        val w = offered.single { it.kind == "width" }
        val h = offered.single { it.kind == "height" }
        assertTrue("1152" in w.choices)
        assertTrue("720" in h.choices)
        assertFalse("1280" in w.choices)
        fun raw(width: String,height: String) = """{"changes":[{"id":${w.id},"value":"$width","reason":"width"},{"id":${h.id},"value":"$height","reason":"height"}]}"""
        // Each alternative may be valid separately; mismatched pair is never valid.
        assertTrue("1440" in w.choices)
        assertTrue(runCatching { GraphicsInventory.parseProposal(raw("1440","720"),offered,true) }.isFailure)
        assertTrue(runCatching { GraphicsInventory.parseProposal(raw("1280","720"),fields) }.isFailure)
        val plan = GraphicsProfileScoring.plan(fields + runtime,GraphicsGoal.PERFORMANCE,small)
        assertEquals("1152",plan.evaluations.single { it.field.id==w.id }.choice)
        assertEquals("720",plan.evaluations.single { it.field.id==h.id }.choice)
        assertEquals("1080",plan.evaluations.single { it.field.id==runtime.id }.choice)
        assertEquals("1.0",plan.evaluations.single { it.field.kind=="scale" }.choice)
        val changes = plan.changes
        UniversalGraphicsChanges.apply(backup,root,null,null,report,changes)
        assertEquals(original.replace("1920","1152").replace("1200","720"),file.readText())
        UniversalGraphicsChanges.restore(backup,root,null,null)
        assertEquals(original,file.readText())
        val unrelated = fields.map { if (it.kind=="height") it.copy(key="Graphics/ResolutionHeight") else it }
        assertTrue(GraphicsInventory.choicesForGoal(unrelated,GraphicsGoal.PERFORMANCE)
            .filter { it.kind in setOf("width","height") }.all { it.choices.isEmpty() })
        val odd = fields.map { if (it.kind=="width") it.copy(current="1919") else it }
        assertTrue(GraphicsInventory.choicesForGoal(odd,GraphicsGoal.PERFORMANCE)
            .filter { it.kind in setOf("width","height") }.all { it.choices.isEmpty() })
    }

    @Test fun balancedTargetsDoNotFreezeAtTheGenericMidpoint() {
        val root = temp.newFolder("balanced-midpoint").canonicalFile
        root.resolve("graphics.ini").writeText("ResolutionWidth=1280\nResolutionHeight=720\n" +
            "ShadowQuality=2\nTextureQuality=2\nAntiAliasingQuality=2\n")
        val fields = GraphicsInventory.inspect(root,null,null).fields
        val tight = GraphicsProfileScoring.Device(1700,7072,8,1080,2)
        fun selection(plan: GraphicsProfileScoring.Plan,key: String) =
            plan.evaluations.single { it.field.key == key }.choice
        val high = GraphicsProfileScoring.plan(fields,GraphicsGoal.BALANCED,large)
        assertEquals("1600",selection(high,"ResolutionWidth"))
        assertEquals("900",selection(high,"ResolutionHeight"))
        val low = GraphicsProfileScoring.plan(fields,GraphicsGoal.BALANCED,tight)
        assertEquals("1280",selection(low,"ResolutionWidth"))
        assertEquals("720",selection(low,"ResolutionHeight"))
        assertEquals("1",selection(low,"ShadowQuality"))
        assertEquals("1",selection(low,"TextureQuality"))
        assertEquals("2",selection(low,"AntiAliasingQuality"))
        val offered = GraphicsProfileScoring.refinementFields(low,fields,GraphicsGoal.BALANCED)
        assertTrue(offered.any { it.key=="ShadowQuality" && "1" in it.choices })
        val refined = GraphicsProfileScoring.refine(low,fields,GraphicsGoal.BALANCED,offered,
            """{"changes":[]}""")
        assertEquals(low.changes,refined.changes)
        assertEquals(low.balancedTargets,refined.balancedTargets)
        val highRefined = GraphicsProfileScoring.refine(high,fields,GraphicsGoal.BALANCED,emptyList(),
            """{"changes":[]}""")
        assertEquals(high.changes,highRefined.changes)
        assertTrue(GraphicsInventory.choicesForGoal(fields,GraphicsGoal.BALANCED)
            .filter { it.kind in setOf("width","height") }.all { it.choices.isEmpty() })
    }

    @Test fun hybridCannotUndercutClarityOrIncreasePressureBoundQuality() {
        val root = temp.newFolder("hybrid-resource-guard").canonicalFile
        val original = "TextureQuality=4\nAntiAliasingQuality=4\nShadowQuality=4\nEffectsQuality=4\n"
        val file = root.resolve("graphics.ini").apply { writeText(original) }
        val fields = GraphicsInventory.inspect(root,null,null).fields
        val goal = GraphicsGoal.PERFORMANCE
        val warm = GraphicsProfileScoring.plan(fields,goal,small)
        val offered = GraphicsProfileScoring.refinementFields(warm,fields,goal)
        fun field(name: String) = offered.single { it.key == name }
        fun raw(f: GraphicsInventory.Field, v: String) =
            """{"changes":[{"id":${f.id},"value":"$v","reason":"검토"}]}"""
        val texture = field("TextureQuality")
        val aa = field("AntiAliasingQuality")
        val shadow = field("ShadowQuality")
        assertEquals(listOf("2"),texture.choices)
        assertEquals(listOf("2"),aa.choices)
        assertTrue("0" in shadow.choices)
        assertFalse("3" in shadow.choices)
        for ((f,v) in listOf(texture to "0",aa to "0",shadow to "3",texture to "3")) {
            assertTrue(runCatching { GraphicsProfileScoring.refine(warm,fields,goal,offered,raw(f,v)) }.isFailure)
        }
        val repeated = GraphicsProfileScoring.refine(warm,fields,goal,offered,raw(texture,"2"))
        assertEquals(warm.evaluations,repeated.evaluations)
        assertEquals(warm.changes,repeated.changes)
        val refined = GraphicsProfileScoring.refine(warm,fields,goal,offered,raw(shadow,"0"))
        assertEquals("0",refined.evaluations.single { it.field.id == shadow.id }.choice)
        assertEquals(warm.evaluations.filter { it.field.id != shadow.id },
            refined.evaluations.filter { it.field.id != shadow.id })
        assertEquals(fields.map { it.id },refined.evaluations.map { it.field.id })
        assertEquals(original,file.readText())
        val cool = GraphicsProfileScoring.plan(fields,goal,large)
        val coolChoices = GraphicsProfileScoring.refinementFields(cool,fields,goal)
        assertTrue("3" in coolChoices.single { it.key == "TextureQuality" }.choices)
        assertFalse("0" in coolChoices.single { it.key == "TextureQuality" }.choices)
        val noRam = GraphicsProfileScoring.plan(fields,goal,small.copy(freeMiB=1300))
        assertEquals(listOf("1"),GraphicsProfileScoring.refinementFields(noRam,fields,goal)
            .single { it.key == "TextureQuality" }.choices)
    }

    @Test fun existingAiSingleResponseStillRejectsMoreThanSixRows() {
        val root=temp.newFolder("model-limit").canonicalFile
        root.resolve("graphics.ini").writeText(listOf("ShadowQuality","TextureQuality","EffectsQuality",
            "PostProcessQuality","FoliageQuality","ViewDistanceQuality","AntiAliasingQuality").joinToString("\n") { "$it=4" })
        val fields=GraphicsInventory.inspect(root,null,null).fields
        val rows=org.json.JSONArray().apply { fields.forEach { put(org.json.JSONObject()
            .put("id",it.id).put("value","1").put("reason","테스트")) } }
        val raw=org.json.JSONObject().put("changes",rows).toString()
        assertTrue(runCatching { GraphicsInventory.parseProposal(raw,fields) }.isFailure)
        assertEquals(7,GraphicsInventory.parseProposal(raw,fields,combined=true).size)
    }
    @Test fun hybridRefinesBoundedCandidatesButPreservesEveryOtherEvaluationAndCoupledAxes() {
        val root=temp.newFolder("hybrid").canonicalFile
        val file=root.resolve("graphics.ini").apply {
            writeText(listOf("ShadowQuality","TextureQuality","EffectsQuality","PostProcessQuality",
                "FoliageQuality","ViewDistanceQuality","AntiAliasingQuality","ReflectionQuality","GraphicsQuality")
                .joinToString("\n",postfix="\n") { "$it=4" } +
                "ResolutionWidth=1920\nResolutionHeight=1080\nRenderScale=1.0\nVSync=true\nFPSLimit=60\n")
        }
        val original=file.readText()
        val fields=GraphicsInventory.inspect(root,null,null).fields
        val baseline=GraphicsProfileScoring.plan(fields,GraphicsGoal.PERFORMANCE,small)
        val allowed=GraphicsProfileScoring.refinementFields(baseline,fields,GraphicsGoal.PERFORMANCE)
        assertTrue(allowed.size>6)
        assertTrue(allowed.none { it.kind in setOf("width","height","scale","fps") || it.key=="VSync" })
        val offered=allowed.take(6)
        val first=offered.first()
        val raw="""{"changes":[{"id":${first.id},"value":"0","reason":"낮은 품질로 부하 감소"}]}"""
        val refined=GraphicsProfileScoring.refine(baseline,fields,GraphicsGoal.PERFORMANCE,offered,raw)
        assertEquals(fields.map { it.id },refined.evaluations.map { it.field.id })
        assertEquals("0",refined.evaluations.single { it.field.id==first.id }.choice)
        assertNull(refined.evaluations.single { it.field.id==first.id }.currentScore)
        assertTrue(refined.changes.size>6)
        assertEquals(baseline.evaluations.filter { it.field.id!=first.id },
            refined.evaluations.filter { it.field.id!=first.id })
        assertEquals(original,file.readText())
        val outside=allowed.last()
        assertTrue(runCatching {
            GraphicsProfileScoring.refine(baseline,fields,GraphicsGoal.PERFORMANCE,offered,
                """{"changes":[{"id":${outside.id},"value":"0","reason":"미제공"}]}""")
        }.isFailure)
        assertEquals(original,file.readText())
    }

}
