package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class UnityChatIntegrityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun manualMenuTranslationCannotReplaceBundleIfCatalogAppearsAfterReview() {
        val game = temp.newFolder()
        val storage = temp.newFolder()
        val path = "Game_Data/StreamingAssets/Menu/main.bundle"
        val csv = "Key,Id,English(en),Korean(ko)\r\nstart,1,Start,\r\n"
        val original = EnginePack.buildUnity(listOf(
            EnginePack.Entry("CAB-a",UnityHanpaTest().asset("MainMenu",csv))
        ),listOf(4),7,"5.x.x","2020.3.0f1")
        val file = game.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        val proposal = GameAgent.run(game,"Menu",{}, {}) {
            """{"tool":"propose_translation","id":1}"""
        }
        assertEquals("propose_translation",proposal.review)
        assertEquals(path,proposal.path)
        UnityBundle.checkIfBundle(game,requireNotNull(proposal.path),original)
        val source = PackedLanguage.sources(EnginePack.read(original)).single()
        val preview = PackedLanguage.generate(storage,path,original,source,{},{}) { "시작" }
        assertArrayEquals(original,file.readBytes())
        game.resolve("Game_Data/StreamingAssets/catalog.json").writeText("{}")
        assertThrows(IllegalArgumentException::class.java) { UnityBundle.checkIfBundle(game,path,original) }
        assertThrows(IllegalArgumentException::class.java) { PackedLanguage.discovered(game,path,original) }
        assertThrows(IllegalArgumentException::class.java) {
            ContentTransactions.install(storage,game,listOf(preview.edit),"Unity CSV")
        }
        assertArrayEquals(original,file.readBytes())
        assertTrue(ContentTransactions.records(storage,game).isEmpty())
    }

    @Test fun manualSelectionChecksActualFormatAndStillAllowsExactRestore() {
        val game = temp.newFolder()
        val storage = temp.newFolder()
        val path = "Menu/content.assets"
        val original = UnityBundleTest().bundle()
        val file = game.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        val sidecar = file.resolveSibling("content.sig").apply { writeText("managed") }
        assertThrows(IllegalArgumentException::class.java) { UnityBundle.checkIfBundle(game,path,original) }
        assertTrue(sidecar.delete())
        UnityBundle.checkIfBundle(game,path,original)
        val source = PackedLanguage.sources(EnginePack.read(original)).single()
        val preview = PackedLanguage.generate(storage,path,original,source,{},{}) { "대기 {name} %d" }
        val backup = ContentTransactions.install(storage,game,listOf(preview.edit),"Unity CSV")
        assertArrayEquals(preview.edit.next,file.readBytes())
        sidecar.writeText("managed")
        ContentTransactions.restore(storage,game,backup)
        assertArrayEquals(original,file.readBytes())
        assertEquals("managed",sidecar.readText())
    }
}
