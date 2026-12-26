package com.droiddeck.launcher.files
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import com.droiddeck.launcher.session.SessionState
class UnityPinnedHostTest {
    @get:Rule val temp=TemporaryFolder()
    val zip=File(requireNotNull(System.getenv("XUNITY_MONO_ZIP"))).readBytes()
    lateinit var root:File
    lateinit var files:File
    lateinit var config:File
    lateinit var dll:File
    lateinit var receipt:File
    private lateinit var review:UnitySetup.OnlineReview
    val original="[Service]\r\nEndpoint=\r\nFallbackEndpoint=\r\n[General]\r\nLanguage=ko\r\nFromLanguage=en\r\n[Generated]\r\nPrivate=yes\r\n"
    @Before fun setup() {
        root=temp.newFolder().canonicalFile
        files=temp.newFolder().canonicalFile
        for ((path,data) in UnitySetup.stage(zip)-UnityPins.GOOGLE)
            root.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(data) }
        receipt=files.resolve("xunity-564-"+UnityRelease.sha(root.path.toByteArray())).apply { writeText("en0") }
        config=root.resolve(UnitySetup.CONFIG).apply { parentFile!!.mkdirs();writeText(original) }
        dll=root.resolve(UnityPins.GOOGLE)
        review=UnitySetup.reviewOnline(root,files,true)
    }
    fun apply(check:()->Unit={},download:()->ByteArray={zip}) =
        UnitySetup.changeOnline(root,files,review,true,true,check) { download() }
    @Test fun onOff() {
        apply()
        assertEquals(UnitySetup.OnlineStatus.ON,UnitySetup.onlineStatus(root,files))
        val plugin=dll.readBytes()
        review=UnitySetup.reviewOnline(root,files,false)
        apply { throw AssertionError() }
        assertArrayEquals(plugin,dll.readBytes())
        assertEquals(original,config.readText())
        assertEquals("en1",receipt.readText())
    }
    @Test fun denied() {
        SessionState.running=true
        try { assertEquals(OnlineStage.SESSION,assertThrows(OnlineFailure::class.java) { apply { throw AssertionError() } }.stage) }
        finally {SessionState.running=false}
        assertEquals(OnlineStage.DOWNLOAD,assertThrows(OnlineFailure::class.java) { apply { error("sensitive") } }.stage)
        assertEquals(OnlineStage.ZIP,assertThrows(OnlineFailure::class.java) { apply { byteArrayOf(1) } }.stage)
        assertEquals(OnlineStage.STALE,assertThrows(OnlineFailure::class.java) { apply { config.appendText("new");zip } }.stage)
        assertFalse(dll.exists())
        assertEquals(original+"new",config.readText())
    }
    @Test fun rollbackAfterDll() {
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            apply({ if(dll.exists()) throw java.util.concurrent.CancellationException() })
        }
        assertFalse(dll.exists())
        assertEquals(original,config.readText())
        assertEquals(UnitySetup.OnlineStatus.OFF,UnitySetup.onlineStatus(root,files))
    }
    @Test fun rollbackAfterConfig() {
        assertEquals(OnlineStage.CONFIG,assertThrows(OnlineFailure::class.java) {
            apply({ if(config.readText()!=original) error("injected") })
        }.stage)
        assertFalse(dll.exists())
        assertEquals(original,config.readText())
        assertEquals(UnitySetup.OnlineStatus.OFF,UnitySetup.onlineStatus(root,files))
    }
    @Test fun preserveChangesDuringRollback() {
        assertEquals(OnlineStage.RECOVERY,assertThrows(OnlineFailure::class.java) {
            apply({ if(config.readText()!=original) {config.appendText("manual");error("injected")} })
        }.stage)
        assertTrue(dll.exists())
        assertTrue(config.readText().endsWith("manual"))
        assertEquals(UnitySetup.OnlineStatus.PENDING,UnitySetup.onlineStatus(root,files))
    }
    @Test fun pluginCollisionAndMissingOwnershipPreserveFiles() {
        dll.parentFile!!.mkdirs()
        val extra=dll.resolveSibling("custom.txt").apply { writeText("custom") }
        assertEquals(OnlineStage.PLUGIN,assertThrows(OnlineFailure::class.java) {
            UnitySetup.reviewOnline(root,files,true)
        }.stage)
        assertEquals("custom",extra.readText())
        dll.writeBytes(UnitySetup.stage(zip).getValue(UnityPins.GOOGLE))
        val pending=File(receipt.path+".online-pending")
        pending.writeText(org.json.JSONObject().put("record","en0").put("createdDir",false)
            .put("before",java.util.Base64.getEncoder().encodeToString(original.toByteArray())).toString())
        assertEquals(OnlineStage.RECOVERY,assertThrows(OnlineFailure::class.java) {
            UnitySetup.reviewRecovery(root,files)
        }.stage)
        assertTrue(dll.exists())
        assertTrue(pending.exists())
    }
}
