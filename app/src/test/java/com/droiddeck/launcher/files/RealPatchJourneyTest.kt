package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class RealPatchJourneyTest {
    @Test fun chatToInstalledPatchAndBack() {
        val temp = File(requireNotNull(System.getenv("RUNNER_TEMP")))
        val dir = Files.createTempDirectory("patch-journey").toFile()
        try {
            val root = File(dir,"game").apply { mkdir() }
            val work = File(dir,"private").apply { mkdir() }
            val file = File(root,"locales/en.json").apply { parentFile!!.mkdirs() }
            val original = """{"menu":{"play":"Start game {name}","exit":"Exit game","config":"Settings"}}"""
            file.writeText(original)
            File(root,"UnityPlayer.dll").createNewFile()
            File(root,"save").apply { mkdir() }.resolve("en.json").writeText("private")
            val q = "이 게임 한글 패치 만들어줘"
            assertTrue(KoreanBuild.requested(q))
            val scan = KoreanBuild.scan(root,q) {}
            assertEquals(1,scan.tables.size)
            fun infer(prompt: String): String {
                val src = File(dir,"prompt")
                src.writeText(prompt+"<think>\n\n</think>\n\n")
                val output = File(dir,"answer")
                val process = ProcessBuilder(File(temp,"ai-host-build/ai_smoke").path,File(temp,"model.gguf").path,src.path)
                    .redirectOutput(output).redirectError(File(dir,"log")).start()
                try {
                    check(process.waitFor(210,java.util.concurrent.TimeUnit.SECONDS))
                    check(process.exitValue()==0)
                    return output.readText().trim().also { println("MODEL_RESULT $it") }
                } finally { process.destroyForcibly() }
            }
            val selected = requireNotNull(KoreanBuild.select(scan) {
                infer(OfflineAi.prompt(q+"\n원문 파일의 propose_translation 도구 호출 JSON 하나만 출력해.",it,chat=true))
            })
            assertEquals("locales/en.json",selected.path)
            val result = KoreanBuild.draft(root,work,selected.path,{},{}) {
                infer(OfflineAi.prompt(KoreanAiTranslator.QUESTION,it,translation=true))
            }
            assertEquals(3,result.ready)
            assertEquals(2,result.reused)
            assertEquals(original,file.readText())
            val project = KoreanBuild.projectFile(work,root,selected.path).inputStream().use { KoreanProperties.decode(it,selected.path) }
            val preview = LanguageTable.render(original,project)
            assertTrue(preview.contains("{name}") && preview.contains("설정") && preview.contains("게임 종료"))
            println("REVIEWED_DIFF $preview")
            val backup = GamePatchStore.apply(root,selected.path,original.toByteArray(),preview.toByteArray(),work)
            assertEquals(preview,file.readText())
            GamePatchStore.restore(root,backup,selected.path)
            assertArrayEquals(original.toByteArray(),file.readBytes())
            assertEquals("private",File(root,"save/en.json").readText())
            println("REAL_MODEL_PATCH_RESTORE_OK")
        } finally { dir.deleteRecursively() }
    }
}
