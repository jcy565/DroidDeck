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
