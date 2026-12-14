package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
class ModProjectStoreTest {
    private val source = """{"items":[{"price":100}]}"""
    private val path = "data/items.json"
    private val proposal = """{"section":null,"updates":{"/items/0/price":"50"}}"""
    @Test fun savedDraftIsRevalidatedAndRestored() {
        val draft = ModStudio.parse(path, source, proposal)
        val saved = ModProjectStore.decode(ModProjectStore.encode("가격 절반", draft), path, source)
        assertEquals("가격 절반", saved.request)
        assertEquals(draft.preview, saved.draft.preview)
    }
    @Test fun changedGameVersionCannotReuseStaleDraft() {
        val record = ModProjectStore.encode("", ModStudio.parse(path, source, proposal))
        try {
            ModProjectStore.decode(record, path, source.replace("100", "120"))
            fail("stale draft accepted")
        } catch (_: IllegalArgumentException) {}
    }
    @Test fun corruptedProposalCannotAddNewFields() {
        val record = JSONObject(ModProjectStore.encode("", ModStudio.parse(path, source, proposal)))
            .put("proposal", """{"section":null,"updates":{"/new":"1"}}""").toString()
        try {
            ModProjectStore.decode(record, path, source)
            fail("invalid draft accepted")
        } catch (_: IllegalArgumentException) {}
    }
}
