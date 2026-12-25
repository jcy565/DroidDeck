package com.droiddeck.launcher.files

import com.droiddeck.launcher.core.GameEnvironment
import org.junit.Assert.*
import org.junit.Test

class UnityLoaderProfileTest {
    private val key = UnityLoaderProfile.KEY
    private val request = UnityLoaderProfile.REQUEST

    @Test fun activatesOnlyTheReviewedGameAndRestoresExactly() {
        val original = GameEnvironment.Config(
            shared = mapOf("DXVK_HUD" to "fps", key to "dinput8=n,b"),
            games = mapOf("42" to mapOf("VKD3D_FRAME_RATE" to "60"),
                "43" to mapOf(key to "mscoree=n,b")))
        val changed = UnityLoaderProfile.next(original, "42", false)
        assertEquals(original.shared, changed.shared)
        assertEquals(original.entries("43"), changed.entries("43"))
        assertEquals("1", changed.entries("42")[request])
        assertFalse(changed.entries("42").containsKey(key))
        assertEquals("60", changed.entries("42")["VKD3D_FRAME_RATE"])
        assertEquals(original, UnityLoaderProfile.next(changed, "42", true))
    }

    @Test fun existingGameDllRulesRemainUnchangedIncludingAnAlreadyCompatibleLoader() {
        for (value in listOf("dinput8=n,b", "dinput8=n,b;WINHTTP.dll=native,builtin", "")) {
            val original = GameEnvironment.Config(shared = mapOf(key to "winhttp=b"),
                games = mapOf("42" to mapOf(key to value)))
            val changed = UnityLoaderProfile.next(original, "42", false)
            assertEquals(value, changed.entries("42")[key])
            assertEquals("1", changed.entries("42")[request])
            assertEquals(original, UnityLoaderProfile.next(changed, "42", true))
        }
    }

    @Test fun rejectsConflictingAndUnknownRulesAndExplicitUnsetAndScopeAmbiguity() {
        for (config in listOf(GameEnvironment.Config(shared = mapOf(key to "winhttp=b")),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to null))),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to "*winhttp=n,b"))),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to "winhttp=n,b;winhttp=b"))),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to "quirk=unrecognized"))),
                GameEnvironment.Config(games = mapOf("42" to mapOf(key to ("a".repeat(8188) + "=n,b")))))) {
            val result = runCatching { UnityLoaderProfile.next(config, "42", false) }.exceptionOrNull()
            assertEquals(UnityLoaderProfile.Reason.DLL, (result as UnityLoaderProfile.Blocked).reason)
        }
        assertEquals(UnityLoaderProfile.Reason.SCOPE,
            (runCatching { UnityLoaderProfile.next(GameEnvironment.Config(), "", false) }.exceptionOrNull()
                as UnityLoaderProfile.Blocked).reason)
        val modified = GameEnvironment.Config(games = mapOf("42" to mapOf(request to "0")))
        assertTrue(runCatching { UnityLoaderProfile.next(modified, "42", true) }.isFailure)
        assertEquals(GameEnvironment.Config(), UnityLoaderProfile.next(GameEnvironment.Config(), "42", true))
    }

    @Test fun legacyOwnershipRestoresOnlyTheOldExactValue() {
        val old = GameEnvironment.Config(games = mapOf("42" to mapOf(key to UnityLoaderProfile.VALUE)))
        assertEquals(GameEnvironment.Config(), UnityLoaderProfile.next(old, "42", true, legacy = true))
        assertEquals(old, UnityLoaderProfile.next(old, "42", true))
        val changed = old.withEntries("42", mapOf(key to "winhttp=b"))
        assertTrue(runCatching { UnityLoaderProfile.next(changed, "42", true, legacy = true) }.isFailure)
    }
}
