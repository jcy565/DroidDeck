package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
class ModStudioTest {
    private val source = "[Game]\nHealth=100\nEnabled=true\n"
    @Test fun validScalarEditAndZipExport() {
        val draft = ModStudio.parse("data/game.ini", source,
            """{"section":"Game","updates":{"Health":"200"}}""")
        assertEquals("[Game]\nHealth=200\nEnabled=true\n", draft.preview.proposed)
        val bytes = ByteArrayOutputStream().also { ModStudio.export(draft, it) }.toByteArray()
        ZipInputStream(bytes.inputStream()).use { zip ->
            assertEquals("game.ini", zip.nextEntry.name)
            assertEquals(draft.preview.proposed, zip.readBytes().toString(Charsets.UTF_8))
            assertNull(zip.nextEntry)
        }
    }
    @Test fun rejectsUnknownKeysAndNonScalarEdits() {
        for (raw in listOf(
            """{"section":"Game","updates":{"Missing":"1"}}""",
            """{"section":"Game","updates":{"Health":"rm -rf /"}}""",
            """{"section":"Game","updates":{"Health":"1\nOther=2"}}""")) {
            try { ModStudio.parse("game.ini", source, raw); fail("accepted invalid edit") }
            catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun rejectsNonModelUrl() {
        val m = AiModelCatalog.initial
        val json = JSONObject().put("schema", 1).put("minVersionCode", 1).put("revision", 2)
            .put("name", m.name).put("url", m.url).put("sha256", m.sha).put("size", m.size)
            .put("minRam", m.minRam).put("template", m.template)
        assertEquals(m.sha, AiModelCatalog.parse(json, 22).sha)
        json.put("url", "https://example.org/evil.gguf")
        try { AiModelCatalog.parse(json, 22); fail("accepted untrusted model host") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun localValidDraftNeverCallsExternalAi() {
        val draft = ModStudio.route("game.ini", source,
            local = { """{"section":"Game","updates":{"Health":"200"}}""" },
            plan = { throw AssertionError("unexpected remote request") },
            free = { throw AssertionError("unexpected free request") })
        assertEquals("내장 AI", draft.provider)
    }
    @Test fun invalidLocalDraftEscalatesToApprovedPlan() {
        val draft = ModStudio.route("game.ini", source,
            local = { """{"section":"Game","updates":{"Health":"true"}}""" },
            plan = { """{"section":"Game","updates":{"Health":"200"}}""" })
        assertEquals("ChatGPT 구독", draft.provider)
        assertEquals("200", draft.preview.changes.single().after)
    }
    @Test fun freeRouteOnlyUsedAfterInvalidPlan() {
        val draft = ModStudio.route("game.ini", source, local = null,
            plan = { """{"section":"Game","updates":{"Health":"abc"}}""" },
            free = { """{"section":"Game","updates":{"Health":"150"}}""" })
        assertEquals("외부 무료 AI", draft.provider)
    }
    @Test fun cancelledLocalInferenceNeverEscalates() {
        try {
            ModStudio.route("game.ini", source,
                local = { throw kotlinx.coroutines.CancellationException() },
                plan = { throw AssertionError("unexpected remote request") })
            fail("cancellation swallowed")
        } catch (_: kotlinx.coroutines.CancellationException) { }
    }
    @Test fun noAuthorizedFallbackRejectsBadOutput() {
        try {
            ModStudio.route("game.ini", source, local = { "NEED_EXTERNAL_AI" })
            fail("expected failure")
        } catch (_: IllegalStateException) { }
    }
}
