package com.droiddeck.launcher.update

import java.net.URL
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class AiReleaseTest {
    @Test fun trustAndReplay() {
        assertTrue(AiRelease.allowed(URL("https://release-assets.githubusercontent.com/x")))
        for (host in listOf("http://github.com", "https://github.com:444/x","https://github.com.evil.test","https://evil@github.com"))
            assertFalse(AiRelease.allowed(URL(host)))
        assertTrue(runCatching { AiRelease.verify("""{"certificate":"eA=="}""") }.isFailure)
        val sha = "a".repeat(40)
        val root = JSONObject("""{"channel":"preview","sequence":24,"minVersionCode":22,
            "preview":{"version":"1","versionCode":24,"upstream":"$sha","commit":"$sha",
            "url":"https://github.com/jcy565/DroidDeck/releases/tag/ai-$sha",
            "apks":{"com.droiddeck.launcher.ai":{"size":5000}}}}""")
        AiRelease.validate(root,23,null,23)
        AiRelease.validate(root,24,root.toString(),23)
        assertTrue(runCatching { AiRelease.validate(root,25,null,23) }.isFailure)
        assertTrue(runCatching { AiRelease.validate(root,24,"{}",23) }.isFailure)
    }
}
