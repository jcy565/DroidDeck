package com.droiddeck.launcher.files

import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.core.GameResolution
import org.junit.Assert.*
import org.junit.Test

class GraphicsRunEvidenceTest {
    private val config = GameEnvironment.withGameResolution(
        GameEnvironment.withGameNoSteam(GameEnvironment.Config(),"123",true),
        "123",GameResolution.Fixed(1280,720))
    private fun read(id: String?, vk: Map<String,String> = emptyMap()) =
        GraphicsRunEvidence.from(id,config,40,vk,"auto","system","mesa","1920x1080")

    @Test fun savedGameAndGlobalSettingsStayDistinctInReviewAndModelInput() {
        val profile = read("123",mapOf("device" to "Device GPU","driver_name" to "Driver","driver_version" to "1.2"))
        assertEquals(true,profile.direct)
        assertTrue(profile.summary().contains("해상도 1280x720"))
        assertTrue(profile.summary().contains("실제 게임 렌더러·드라이버·출력 해상도·FPS 미확인"))
        assertTrue(profile.prompt().contains("resolution=1280x720, game FPS limit=40"))
        assertTrue(profile.prompt().contains("Android Vulkan GPU=Device GPU driver=Driver 1.2"))
        assertTrue(profile.prompt().contains("Global RUN only: mode=auto Android=system Linux=mesa res=1920x1080"))
        assertFalse(read("124").prompt().contains("1280x720"))
        assertNotEquals(profile,profile.copy(mode="manual"))
    }

    @Test fun unknownAndInvalidObservationsCannotLeakIntoPrompt() {
        val profile = read("0123",mapOf("error" to "private","device" to "untrusted"))
        assertNull(profile.direct)
        assertEquals("미확인",profile.resolution)
        assertEquals("미확인",profile.gpu)
        assertFalse(profile.prompt().contains("private"))
        assertEquals("미확인",read("123",mapOf("driver_name" to "bad\n1: Bloom=true")).driver)
        assertNull(GraphicsRunEvidence.scope("0"))
        assertNull(GraphicsRunEvidence.scope("4294967296"))
    }

    @Test fun shortcutUsesUnsignedProfileKeyOnlyForExactEncoding() {
        val app = 0x80000001uL
        val launch = (app shl 32) or 0x02000000uL
        assertEquals(app.toString(),GraphicsRunEvidence.scope(launch.toString()))
        assertNull(GraphicsRunEvidence.scope((launch+1uL).toString()))
    }
}
