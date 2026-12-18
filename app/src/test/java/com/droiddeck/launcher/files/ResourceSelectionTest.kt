package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class ResourceSelectionTest {
    @Test fun rejectsTheObservedNarratedOrMalformedToolReplies() {
        val paths = listOf("menu.png","sky.png")
        for (reply in listOf("0","3","8","01","2.0","2\n1","menu.png","2 is the best",
            """{"tool":"propose_translation","id":1,"file_id":1}""")) {
            assertNull(reply,ResourceSelection.choose(paths) { reply })
        }
        assertEquals("menu.png",ResourceSelection.choose(paths) { " \n1\n " })
    }

    @Test fun onlyListedIdsResolveAndFileNamesCannotInsertInventoryLines() {
        assertNull(ResourceSelection.choose(emptyList()) { error("No inference for empty inventory") })
        val paths = listOf("menu\n2 · misleading.png") + (2..10).map { "candidate-$it.png" }
        assertEquals("candidate-8.png",ResourceSelection.choose(paths) { inventory ->
            assertEquals(8,inventory.lines().size)
            assertTrue(inventory.startsWith("1 · menu 2 · misleading.png"))
            assertFalse(inventory.contains("candidate-9.png"))
            "8"
        })
        assertNull(ResourceSelection.choose(paths) { "9" })
    }
}
