package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JsonModPreviewTest {
    @Test fun nestedGameDataChangesPreserveFormatting() {
        val source = """{ "items": [ { "price": 100, "enabled": true, "name": "Sword" } ], "untouched": 1e3 }"""
        val draft = ModStudio.parse("data/items.json", source,
            """{"section":null,"updates":{"/items/0/price":"50","/items/0/enabled":"false"}}""")
        assertEquals("""{ "items": [ { "price": 50, "enabled": false, "name": "Sword" } ], "untouched": 1e3 }""", draft.preview.proposed)
        assertEquals(2, draft.preview.changes.size)
    }
    @Test fun supportsEscapedPointerKeys() {
        val result = JsonModPreview.preview("""{"a/b~c":1}""", mapOf("/a~1b~0c" to "2"))
        assertEquals("""{"a/b~c":2}""", result.proposed)
    }
    @Test fun rejectsInvalidJsonAndDuplicateKeys() {
        for (source in listOf("""{"n":1,"n":2}""", """{"n":01}""", """{"n":1,}""",
            """{"n":1} trailing""", """{"n":1,"s":"\q"}""")) {
            try { JsonModPreview.preview(source, mapOf("/n" to "3")); fail("Accepted invalid JSON: $source") }
            catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun rejectsNewFieldsStringsAndTypeChanges() {
        val source = """{"n":1,"flag":true,"s":"abc","empty":null}"""
        for (edit in listOf("/new" to "1", "/s" to "1", "/empty" to "2", "/flag" to "2",
            "/n" to "false", "/n" to "1, \"new\": 2", "/n" to "1e999")) {
            try { JsonModPreview.preview(source, mapOf(edit)); fail("Accepted invalid edit: $edit") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
