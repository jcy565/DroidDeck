package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class OpenTtdConfigTest {
    private val cfg = "[version]\r\nversion_string = 14.1\r\n[gui]\r\nrefresh_rate = 60\r\n" +
        "[misc]\r\nfullscreen = false\r\nvideo_vsync = false\r\n  resolution = 1920,1080 \r\n# 60\r\nlanguage = korean.lng"

    @Test fun editsOnlyTwoValueSpansAndRestoresExactly() {
        val changed = OpenTtdConfig.parse(cfg).render(OpenTtdConfig.Mode.LIGHT)
        assertEquals(cfg.replace("rate = 60","rate = 30").replace("1920,1080","1280,720"),changed)
        assertEquals(cfg,OpenTtdConfig.parse(changed).render(OpenTtdConfig.Mode.FULL))
    }

    @Test fun rejectsAmbiguityAndUnsupportedModes() {
        for (bad in listOf(cfg.replace("14.1","14.0"),cfg.replace("false","true"),cfg.replace("60","90"),
            cfg.replace("[gui]","[patches]"),cfg.replace("1920,1080","0,0"),cfg+"\n[misc]",cfg+"\nresolution=1280,720",
            cfg+"\n\"resolution\"=1280,720",cfg+"\n[patches]\nrefresh_rate=30",cfg+"\n#"+"x".repeat(1024),
            cfg.replace("resolution","Resolution"),cfg.replace("60","60\u0000"))) {
            assertTrue(runCatching { OpenTtdConfig.parse(bad) }.isFailure)
        }
    }
}
