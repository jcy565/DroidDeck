package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class WitcherModDownloadTest {
    @Test fun onlyExactInstalledSteamTitleCanExposeOfficialListing() {
        assertTrue(WitcherModDownload.available(292030))
        assertFalse(WitcherModDownload.available(2200))
        assertFalse(WitcherModDownload.available(null))
        assertEquals("https://www.nexusmods.com/witcher3/mods/13046?tab=files", WitcherModDownload.OFFICIAL_FILES)
    }
}
