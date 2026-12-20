package com.droiddeck.launcher.files

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LightModelChoiceTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    @Test fun defaultModelRemainsAndLightUsesIndependentSmallerPinnedFile() {
        assertEquals(AiModelCatalog.initial, AiModelCatalog.selected(ctx))
        assertTrue(AiModelCatalog.light.size < AiModelCatalog.initial.size)
        assertNotEquals(AiModelCatalog.initial.sha, AiModelCatalog.light.sha)
    }

    @Test fun lightProfileIsNotSelectedBeforeLocalVerification() {
        val failure = runCatching { AiModelCatalog.selectTestedProfile(ctx, true, AiModelCatalog.light) }
        assertTrue(failure.isFailure)
        assertEquals(AiModelCatalog.initial, AiModelCatalog.selected(ctx))
    }

    @Test fun rollbackCannotUseTheWrongModelIdentity() {
        val failure = runCatching { AiModelCatalog.selectTestedProfile(ctx, false, AiModelCatalog.light) }
        assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
        assertEquals(AiModelCatalog.initial, AiModelCatalog.selected(ctx))
    }
}
