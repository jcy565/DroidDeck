package com.droiddeck.launcher.files

import com.droiddeck.launcher.core.GameEnvironment
import org.junit.Assert.*
import org.junit.Test

class UnityLoaderProfileTest {
    @Test fun activatesOnlyTheReviewedGameAndRestoresExactly() {
        val original = GameEnvironment.Config(
            shared = mapOf("DXVK_HUD" to "fps"),
            games = mapOf("42" to mapOf("VKD3D_FRAME_RATE" to "60"),
                "43" to mapOf(UnityLoaderProfile.KEY to "dinput8=n,b")))
        val changed = UnityLoaderProfile.next(original, "42", false)
        assertEquals(original.shared, changed.shared)
        assertEquals(original.entries("43"), changed.entries("43"))
        assertEquals(UnityLoaderProfile.VALUE, changed.entries("42")[UnityLoaderProfile.KEY])
        assertEquals("60", changed.entries("42")["VKD3D_FRAME_RATE"])
        assertEquals(original, UnityLoaderProfile.next(changed, "42", true))
    }

    @Test fun rejectsSharedAndExistingValuesIncludingExplicitUnsetAndScopeAmbiguity() {
        val key = UnityLoaderProfile.KEY
        for (config in listOf(GameEnvironment.Config(shared = mapOf(key to "dinput8=n,b")),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to null))),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to UnityLoaderProfile.VALUE))))) {
            assertTrue(runCatching { UnityLoaderProfile.next(config, "42", false) }.isFailure)
        }
        assertTrue(runCatching { UnityLoaderProfile.next(GameEnvironment.Config(), "", false) }.isFailure)
        val modified = GameEnvironment.Config(games = mapOf("42" to mapOf(key to "winhttp=b")))
        assertTrue(runCatching { UnityLoaderProfile.next(modified, "42", true) }.isFailure)
        assertEquals(GameEnvironment.Config(), UnityLoaderProfile.next(GameEnvironment.Config(), "42", true))
    }
}
