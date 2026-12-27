package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class KoreanBuildTest {
    private fun fixture(run: (File,File) -> Unit) {
        val dir = Files.createTempDirectory("ko-agent").toFile()
        try {
            run(File(dir,"game").apply { mkdir() },File(dir,"work").apply { mkdir() })
        } finally { dir.deleteRecursively() }
    }

    @Test fun observedLanguageCountsExcludeRejectedAndPackedWithoutAutomaticPartialDraft() = fixture { root, work ->
        val dir = root.resolve("locales/en").apply { mkdirs() }
        val good = dir.resolve("menu.properties").apply { writeText("play=Start game\nwait=Wait %d") }
        val bad = dir.resolve("dialogue.json").apply { writeText("{broken") }
        val scan = KoreanBuild.scan(root,"") {}
        assertEquals(2,scan.candidateFiles)
        assertEquals(2,scan.attemptedFiles)
        assertEquals(1,scan.rejected)
        assertEquals(2,scan.tables.single().count)
        assertTrue(KoreanBuild.automaticSources(scan).isEmpty())
        val summary = scan.copy(unityTables=listOf("private-path-fixture"),gettextTables=listOf("other-path-fixture")).scopeSummary()
        assertTrue(summary.contains("원문 항목 합계 2개"))
        assertTrue(summary.contains("읽기 또는 형식 오류 1개"))
        assertTrue(summary.contains("Unity 1개 · GNU MO 1개"))
        assertTrue(summary.contains("게임 전체 대사 수나 번역 완료율이 아니에요"))
        assertFalse(summary.contains("private-path-fixture"))
        val named = KoreanBuild.scan(root,"locales/en/menu.properties 한패 제작") {}
        assertEquals(2,named.candidateFiles)
        assertEquals(1,named.attemptedFiles)
        assertTrue(named.namedOnly)
        assertTrue(named.scopeSummary().contains("지정한 파일만 검사했어요"))
        assertEquals("locales/en/menu.properties",KoreanBuild.automaticSources(named).single().path)
        assertEquals("play=Start game\nwait=Wait %d",good.readText())
        assertEquals("{broken",bad.readText())
        assertTrue(work.listFiles()!!.isEmpty())
    }

    @Test fun tinyExportNeedsStrongerEvidenceAndNeverLosesSiblingOrExplicitSelection() = fixture { root,_ ->
        val path = "StreamingAssets/localizedText_en.json"
        val tiny = root.resolve(path).apply { parentFile!!.mkdirs() }
        tiny.writeText("""{"items":[{"key":"play","value":"Find {name}"}]}""")
        fun scan() = KoreanBuild.scan(root,"") {}
        assertEquals(path,KoreanBuild.automaticSources(scan()).single().path)
        val dialogue = root.resolve("locales/en/dialogue.properties").apply { parentFile!!.mkdirs() }
        dialogue.writeText((1..15).joinToString("\n") { "line$it=Wait $it" })
        assertTrue(KoreanBuild.automaticSources(scan()).isEmpty())
        dialogue.appendText("\nline16=Wait %d")
        assertEquals(16,KoreanBuild.automaticSources(scan()).single().count)
        assertEquals(path,KoreanBuild.automaticSources(KoreanBuild.scan(root,path) {}).single().path)
        tiny.resolveSibling("localizedText_ko.json").writeText("""{"items":[{"key":"play","value":"{name} 찾기"}]}""")
        assertTrue(scan().tables.single { it.path == path }.covered)
    }

    @Test fun withoutInferenceGlossaryStillFillsOnlyKnownLines() = fixture { root,work ->
        val file = root.resolve("en.ini")
        val original = "[Menu]\r\nstart=Start game\r\ngreet=Hello, {name}!\r\nunknown=Wait %d\r\n"
        file.writeText(original)
        val scan = KoreanBuild.scan(root,"한글 패치 만들어줘") {}
        val result = KoreanBuild.draftFromScan(root,work,scan,scan.tables.single(),{},{},null)
        assertEquals(2,result.ready)
        assertEquals(0,result.failed)
        val rows = KoreanBuild.projectFile(work,root,file.name).inputStream().use {
            KoreanProperties.decode(it,file.name).rows
        }
        assertEquals("안녕하세요, {name}!",rows.getValue("Menu.greet").value)
        assertFalse(rows.containsKey("Menu.unknown"))
        assertEquals(original,file.readText())
    }

    @Test fun multipleExactSiblingsAreScopedAndAFullMatchDoesNotHideMissingLines() = fixture { root, work ->
        val source = """{"items":[{"key":"a","value":"Open"},{"key":"b","value":"Wait %d"}]}"""
        val partial = """{"items":[{"key":"a","value":"열기"},{"key":"b","value":"대기 %s"}]}"""
        val full = partial.replace("%s","%d")
        for (folder in listOf("Menu","Dialogue")) {
            val dir = root.resolve(folder).apply { mkdirs() }
            dir.resolve("localizedText_en.json").writeText(source)
            dir.resolve("localizedText_ko.json").writeText(if (folder == "Menu") full else partial)
        }
        val scan = KoreanBuild.scan(root,"") {}
        assertFalse(scan.koreanTextFound)
        assertTrue(scan.tables.single { it.covered }.path.startsWith("Menu/"))
        val target = KoreanBuild.automaticSources(scan).single()
        assertEquals("Dialogue/localizedText_ko.json",target.reference)
        assertEquals(1,target.matched)
        val seeded = KoreanBuild.draftFromScan(root,work,scan,target,{},{},null)
        assertEquals(1,seeded.ready)
        assertEquals(1,seeded.reused)
        val projectFile = KoreanBuild.projectFile(work,root,target.path)
        val saved = KoreanProperties.Translation(KoreanProperties.digest("Open"),"직접 열기")
        KoreanProperties.save(projectFile,KoreanProperties.Project(target.path,mapOf("a" to saved)))
        val result = KoreanBuild.draftFromScan(root,work,scan,target,{},{}) {
            assertEquals("Wait %d",it)
            "%d 대기"
        }
        assertEquals(2,result.ready)
        val rows = projectFile.inputStream().use { KoreanProperties.decode(it,target.path) }.rows
        assertEquals(saved,rows["a"])
        assertEquals("%d 대기",rows["b"]?.value)
        assertEquals(source,root.resolve(target.path).readText())
        assertEquals(partial,root.resolve(requireNotNull(target.reference)).readText())
    }

    @Test fun longDialogueDraftIsSavedAtomicallyOnlyAfterAllChunksValidate() = fixture { root, work ->
        val source = "Wait near the main gate, {name}. ".repeat(90).trim()
        val original = "dialogue=$source"
        val file = root.resolve("en.properties").apply { writeText(original) }
        val scan = KoreanBuild.scan(root, "") {}
        val target = scan.tables.single()
        var calls = 0
        val failed = KoreanBuild.draft(root, work, target, {}, {}) { chunk ->
            if (++calls == 2) "실패" else chunk.replace("Wait near the main gate,", "성문 근처에서 기다려,")
        }
        assertEquals(1, failed.failed)
        assertEquals(0, failed.ready)
        assertFalse(KoreanBuild.projectFile(work, root, file.name).exists())
        val completed = KoreanBuild.draft(root, work, target, {}, {}) { chunk ->
            chunk.replace("Wait near the main gate,", "성문 근처에서 기다려,")
        }
        assertEquals(1, completed.ready)
        assertEquals(original, file.readText())
        val row = KoreanBuild.projectFile(work, root, file.name).inputStream().use {
            KoreanProperties.decode(it, file.name).rows.getValue("dialogue")
        }
        KoreanProperties.validate(source, row.value)
        assertTrue(row.value.contains("성문 근처에서 기다려"))
    }

    @Test fun staleGameOrConcurrentDraftCannotOverwriteCurrentWork() = fixture { root, work ->
        val file = root.resolve("en.properties").apply { writeText("a=Wait %d") }
        val scan = KoreanBuild.scan(root,"") {}
        val target = scan.tables.single()
        val other = work.resolve("other").apply { mkdir() }
        file.copyTo(other.resolve(file.name))
        fun draft(dir: File) = KoreanBuild.draftFromScan(dir,work,scan,target,{},{}) { error("wrong source") }
        assertThrows(IllegalArgumentException::class.java) { draft(other) }
        file.writeText("a=Wait %s")
        assertThrows(IllegalArgumentException::class.java) { draft(root) }
        file.writeText("a=Wait %d")
        val project = KoreanBuild.projectFile(work,root,target.path)
        val manual = KoreanProperties.Project(target.path,mapOf("a" to
            KoreanProperties.Translation(KoreanProperties.digest("Wait %d"),"%d 직접 대기")))
        assertThrows(IllegalStateException::class.java) {
            KoreanBuild.draftFromScan(root,work,scan,target,{},{}) {
                KoreanProperties.save(project,manual)
                "%d 대기"
            }
        }
        assertEquals(manual,project.inputStream().use { KoreanProperties.decode(it,target.path) })
        assertEquals("a=Wait %d",file.readText())
    }

    @Test fun ranksMenuBeforeSampleWithoutLosingManualAccess() = fixture { root, work ->
        val sample = root.resolve("Demo/en.json").apply {
            parentFile!!.mkdirs()
            writeText("""{"test":"Try me"}""")
        }
        val game = root.resolve("locales/en/menu.json").apply {
            parentFile!!.mkdirs()
            writeText("""{"start":"Start {name}","count":"Wait %d","hint":"<b>Back</b>"}""")
        }
        val original = game.readBytes()
        val scan = KoreanBuild.scan(root,"한패 만들어줘") {}
        assertEquals(listOf("locales/en/menu.json","Demo/en.json"),scan.tables.map { it.path })
        assertTrue(scan.tables.last().sample)
        val target = KoreanBuild.automaticSources(scan).single()
        assertEquals(scan.tables.first(),target)
        val manual = KoreanBuild.scan(root,"Demo/en.json") {}
        assertEquals(scan.tables.last(),manual.tables.single())
        val result = KoreanBuild.draft(root,work,target,{}, {}) { line ->
            when (line) {
                "Start {name}" -> "{name} 시작"
                "Wait %d" -> "%d 대기"
                "<b>Back</b>" -> "<b>뒤로</b>"
                else -> error("unexpected input")
            }
        }
        assertEquals(3,result.ready)
        assertArrayEquals(original,game.readBytes())
        assertEquals("""{"test":"Try me"}""",sample.readText())
        assertFalse(KoreanBuild.projectFile(work,root,"Demo/en.json").exists())
    }

    @Test fun aTinyTestKeyCannotWinOnLocaleAlone() = fixture { root, _ ->
        root.resolve("en.json").writeText("""{"test":"Hello world"}""")
        root.resolve("dialogue.json").writeText("""{"line":"Open the gate."}""")
        val scan = KoreanBuild.scan(root,"") {}
        assertEquals("dialogue.json",scan.tables.first().path)
        assertTrue(scan.tables.last().sample)
        assertTrue(KoreanBuild.automaticSources(scan).isEmpty())
        assertEquals("en.json",KoreanBuild.scan(root,"en.json") {}.tables.single().path)
    }

    @Test fun noGuessBetweenSmallRealTablesOrWhenScanIsPartial() = fixture { root, _ ->
        val en = root.resolve("locales/en").apply { mkdirs() }
        en.resolve("menu.json").writeText("""{"start":"Play"}""")
        en.resolve("dialogue.json").writeText("""{"hello":"Hello"}""")
        en.resolve("test.json").writeText("""{"a":"One","b":"Two","c":"Three","d":"Four","e":"Five"}""")
        val scan = KoreanBuild.scan(root,"") {}
        assertEquals(3,KoreanBuild.automaticSources(scan).size)
        assertTrue(KoreanBuild.automaticSources(scan.copy(incomplete=true)).isEmpty())
        assertTrue(KoreanBuild.automaticSources(scan.copy(requiresSelection=true)).isEmpty())
    }

    @Test fun partialSiblingDoesNotMasqueradeAsFullKoreanSupport() = fixture { root, work ->
        val path = "Demo/localizedText_en.json"
        val original = "\uFEFF" + """{"items":[{"key":"open","value":"Open gate"},{"key":"leave","value":"Return home"}]}""" + "\r\n"
        val korean = """{"items":[{"key":"open","value":"문 열기"}]}"""
        val en = root.resolve(path).apply { parentFile!!.mkdirs(); writeText(original) }
        val ko = root.resolve("Demo/localizedText_ko.json").apply { writeText(korean) }
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val scan = KoreanBuild.scan(root, "") {}
        assertFalse(scan.koreanTextFound)
        val source = KoreanBuild.automaticSources(scan).single()
        assertEquals(path, source.path)
        val summary = KoreanBuild.draft(root, work, source, {}, {}) { calls.add(it); "집으로 돌아가기" }
        assertEquals(listOf("Return home"), calls)
        assertEquals(1, summary.reused)
        val project = KoreanBuild.projectFile(work, root, path).inputStream().use { KoreanProperties.decode(it, path) }
        val preview = KoreanDrafts.preview(original, project)
        assertEquals(original.replace("Open gate", "문 열기").replace("Return home", "집으로 돌아가기"), preview.rendered)
        assertArrayEquals(original.toByteArray(), en.readBytes())
        val backup = GamePatchStore.apply(root, path, preview.source.toByteArray(), preview.rendered.toByteArray(), work)
        assertEquals(preview.rendered, en.readText())
        assertArrayEquals(korean.toByteArray(), ko.readBytes())
        GamePatchStore.restore(root, backup, path)
        assertArrayEquals(original.toByteArray(), en.readBytes())
        assertArrayEquals(korean.toByteArray(), ko.readBytes())
        ko.writeText(preview.rendered)
        assertTrue(KoreanBuild.scan(root, "") {}.koreanTextFound)
    }

    @Test fun escapedJsonDialogueLinesCreateDraftAndPreserveSeparatorsAndPaddingOnRestore() = fixture { root, work ->
        val path = "locales/en/dialogue.json"
        val original = "\uFEFF" + """{"dialogue":"  Approach {name}\n\nWait %d\r\nLeave now  ","menu":["Open\nNext","Back"]}""" + "\r\n"
        val file = root.resolve(path).apply { parentFile!!.mkdirs(); writeText(original) }
        val entries = LanguageTable.parse(path,original)
        assertEquals(listOf("Approach {name}","Wait %d","Leave now","Open","Next","Back"),entries.map { it.source })
        assertEquals(listOf("jsonLine.0.dialogue","jsonLine.2.dialogue","jsonLine.3.dialogue","jsonLine.0.menu.0","jsonLine.1.menu.0","menu.1"),entries.map { it.key })
        val scan = KoreanBuild.scan(root,"한패 만들어줘") {}
        assertEquals(6,scan.tables.single().count)
        val summary = KoreanBuild.draftFromScan(root,work,scan,scan.tables.single(),{},{}) { line ->
            when(line) {
                "Approach {name}" -> "{name}에게 다가가기"
                "Wait %d" -> "%d 대기"
                "Leave now" -> "지금 떠나기"
                "Open" -> "열기"
                "Next" -> "다음"
                "Back" -> "뒤로"
                else -> error("Unexpected translation input")
            }
        }
        assertEquals(6,summary.ready)
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        val rendered = LanguageTable.render(original,project)
        assertEquals("\uFEFF" + """{"dialogue":"  {name}에게 다가가기\n\n%d 대기\r\n지금 떠나기  ","menu":["열기\n다음","뒤로"]}""" + "\r\n",rendered)
        assertArrayEquals(original.toByteArray(),file.readBytes())
        val backup = GamePatchStore.apply(root,path,original.toByteArray(),rendered.toByteArray(),work)
        assertEquals(rendered,file.readText())
        GamePatchStore.restore(root,backup,path)
        assertArrayEquals(original.toByteArray(),file.readBytes())
        for (invalid in listOf("""{"a":"One\rTwo"}""","""{"a":"One\u000aTwo"}""",
            """{"a":"One\\nTwo"}""","""{"a.b":"One\nTwo","a":{"b":"Three"}}""",
            """{"jsonLine.0.a":"Collision","a":"One\nTwo"}"""))
            assertTrue(runCatching { LanguageTable.parse(path,invalid) }.isFailure)
    }

    @Test fun directDraftStopsAtModelPressureAndResumesWithoutRepeatingSavedRows() = fixture { root, work ->
        val original = "a=Find {name}\nb=Wait %d\nc=Return to camp"
        val file = File(root, "strings.properties").apply { writeText(original) }
        val calls = mutableListOf<String>()
        val hint = com.droiddeck.launcher.session.AppEventLog.Hint.WORKER_LOW_MEMORY
        val first = KoreanBuild.draft(root, work, file.name, {}, {}) { line ->
            calls += line
            if (line == "Find {name}") "{name} 찾기" else throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(hint)
        }
        assertEquals(listOf("Find {name}", "Wait %d"), calls)
        assertEquals(1, first.ready)
        assertEquals(1, first.failed)
        assertEquals(hint, first.firstFailure)
        val second = KoreanBuild.draft(root, work, file.name, {}, {}) { line ->
            calls += line
            if (line == "Wait %d") "%d 대기" else "야영지로 돌아가기"
        }
        assertEquals(listOf("Find {name}", "Wait %d", "Wait %d", "Return to camp"), calls)
        assertEquals(3, second.ready)
        assertEquals(2, second.added)
        assertEquals(original, file.readText())
    }

    @Test fun failureSummaryPreservesSafeReasonWithoutRawGameText() = fixture { root, work ->
        val original = "line=Unique untranslated phrase with {name}"
        val file = File(root, "strings.properties").apply { writeText(original) }
        val hint = com.droiddeck.launcher.session.AppEventLog.Hint.ENGINE_DEADLINE
        val summary = KoreanBuild.draft(root, work, file.name, {}, {}) {
            throw com.droiddeck.launcher.session.AppEventLog.ModelFailure(hint)
        }
        assertEquals(1, summary.failed)
        assertEquals(0, summary.ready)
        assertEquals(hint, summary.firstFailure)
        assertTrue(summary.failureReport()?.contains("DD-PATCH-TRANSLATE-ENGINE_DEADLINE") == true)
        assertFalse(summary.failureReport().orEmpty().contains("Unique untranslated phrase"))
        assertEquals(original, file.readText())
    }

    @Test fun selectTranslateReviewApplyAndRestore() = fixture { root,work ->
        val path = "StreamingAssets/locales/en.json"
        val original = "\uFEFF{\r\n  \"menu\": {\"play\": \"Start game\", \"msg\": \"Find {name}\", \"again\": \"Find {name}\"}\r\n}\r\n"
        val file = File(root,path).apply { parentFile!!.mkdirs();writeText(original) }
        File(root,"UnityPlayer.dll").createNewFile()
        File(root,"save").apply { mkdir() }.resolve("en.json").writeText(original)
        Files.createSymbolicLink(File(root,"strings.json").toPath(),file.toPath())
        File(root,"items.json").writeText(original)
        val question = "이 게임 한글 패치 만들어줘"
        assertTrue(KoreanBuild.requested(question))
        val scan = KoreanBuild.scan(root,question) {}
        assertTrue(scan.details.contains("Unity"))
        assertEquals(listOf(path),scan.tables.map { it.path })
        val table = requireNotNull(KoreanBuild.select(scan) { inventory ->
            assertTrue(inventory.contains("1=$path"))
            """{"tool":"propose_translation","id":1}"""
        })
        var calls = 0
        val result = KoreanBuild.draft(root,work,table.path,{},{}) {
            calls++
            assertEquals("Find {name}",it)
            "{name} 찾기"
        }
        assertEquals(1,calls)
        assertEquals(3,result.ready)
        assertEquals(2,result.reused)
        assertEquals(original,file.readText())
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        val patch = LanguageTable.render(original,project)
        assertEquals(original.replace("Start game","게임 시작").replace("Find {name}","{name} 찾기"),patch)
        val backup = GamePatchStore.apply(root,path,original.toByteArray(),patch.toByteArray(),work)
        assertEquals(patch,file.readText())
        GamePatchStore.restore(root,backup,path)
        assertArrayEquals(original.toByteArray(),file.readBytes())
    }

    @Test fun interruptedWorkResumesAndStaleRowsStayOut() = fixture { root,work ->
        val path = "strings.properties"
        val file = File(root,path).apply { writeText("a=Open door\nb=Collect {n}\nc=Next") }
        assertTrue(runCatching {
            KoreanBuild.draft(root,work,path,{},{}) {
                if (it == "Collect {n}") throw CancellationException()
                "문 열기"
            }
        }.exceptionOrNull() is CancellationException)
        val next = KoreanBuild.draft(root,work,path,{},{}) {
            assertNotEquals("Open door",it)
            if (it == "Next") "다음" else "토큰 누락"
        }
        assertEquals(2,next.ready)
        assertEquals(1,next.failed)
        file.writeText("a=New value\nb=Collect {n}\nc=Next")
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals("a=New value\nb=Collect {n}\nc=다음",LanguageTable.render(file.readText(),project))
    }

    @Test fun refuseAmbiguousDataAndInvalidSelection() = fixture { root,_ ->
        assertFalse(KoreanBuild.requested("한글 패치 만들지 말고 설명해줘"))
        for (data in listOf("""{"a.b":"One","a":{"b":"Two"}}""","""{"n":10}""","""{"a":{"x":"One"},"a":{"y":"Two"}}"""))
            assertTrue(runCatching { LanguageTable.parse("en.json",data) }.isFailure)
        File(root,"ko.json").writeText("""{"a":"한글"}""")
        File(root,"en.json").writeText("""{"a":"English"}""")
        val scan = KoreanBuild.scan(root,"한패 만들어줘") {}
        assertEquals(listOf("ko.json"),scan.existing)
        assertNull(KoreanBuild.select(scan) { """{"tool":"propose_translation","id":2}""" })
        assertNull(KoreanBuild.select(scan) { """{"tool":"propose_config_patch","id":1}""" })
        assertTrue(KoreanBuild.scan(root,"없는파일.json 한패 제작") {}.tables.isEmpty())
    }

    @Test fun acceptOnlyOneStrictTranslationCall() {
        val scan = KoreanBuild.Scan(listOf(KoreanBuild.Table("en.json",3)),emptyList(),"")
        val json = """{"tool":"propose_translation","id":1}"""
        val fenced = "```json\n$json\n```"
        assertEquals("en.json",KoreanBuild.select(scan) { fenced }?.path)
        for (raw in listOf("run $fenced","$fenced trailing","$fenced\n$fenced","$json$json",
            "```json\n$json\n$json\n```",fenced.replace(":1",":2"),fenced.replace(":1",":1,\"id\":1"),
            fenced.replace("propose_translation","restore_transaction"))) {
            assertNull(KoreanBuild.select(scan) { raw })
        }
    }

    @Test fun csvAndTsvHeadersAreNeverTranslated() {
        for ((path,src) in listOf("strings.csv" to "key,value\r\nhello,\"Hi, \"\"Sam\"\"\"\r\n",
            "lang/en.tsv" to "key\tvalue\nhello\tHi, Sam\n")) {
            val entry = LanguageTable.parse(path,src).single()
            assertEquals("hello",entry.key)
            fun render(v: String) = LanguageTable.render(src,KoreanProperties.Project(path,
                mapOf(entry.key to KoreanProperties.Translation(KoreanProperties.digest(entry.source),v))))
            val rendered = render("안녕, \"샘\"")
            assertEquals("안녕, \"샘\"",LanguageTable.parse(path,rendered).single().source)
            assertTrue(rendered.startsWith(src.takeWhile { it != '\n' }+"\n"))
            assertTrue(runCatching { render("=SUM(A1)") }.isFailure)
            assertEquals(listOf(path),GameCommandRouter.route("한글 패치",listOf(path,"data/items.json")).candidates)
        }
    }

    @Test fun draftHandlesQuotedJsonDialogue() = fixture { root,work ->
        val path = "locales/en.json"
        val source = """{"dialogue":{"line":"Say \"ready\", {name}."}}"""
        val file = File(root,path).apply { parentFile!!.mkdirs();writeText(source) }
        val selected = KoreanBuild.scan(root,"한패 만들어줘") {}.tables.single()
        assertEquals(path,selected.path)
        val draft = KoreanBuild.draft(root,work,selected.path,{},{}) {
            assertEquals("""Say "ready", {name}.""",it)
            """{name}, "준비됐어"라고 말해."""
        }
        assertEquals(1,draft.ready)
        assertEquals(source,file.readText())
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals("""{"dialogue":{"line":"{name}, \"준비됐어\"라고 말해."}}""",LanguageTable.render(source,project))
    }

    @Test fun anExplicitFileNameDoesNotMatchASuffixOrAnAbsentDirectory() = fixture { root,_ ->
        for (path in listOf("en.json","main/locales/en.json","main/locales/old-en.json","other/locales/en.json")) {
            File(root,path).apply { parentFile!!.mkdirs();writeText("""{"key":"Play"}""") }
        }
        fun paths(question: String) = KoreanBuild.scan(root,question) {}.tables.map { it.path }.toSet()
        assertEquals(setOf("main/locales/old-en.json"),paths("old-en.json 한패 만들어줘."))
        assertEquals(setOf("main/locales/en.json"),paths("./main/locales/en.json. 한패 만들어줘"))
        assertEquals(setOf("en.json","main/locales/en.json","other/locales/en.json"),paths("en.json만 한패 만들어줘"))
        assertTrue(paths("missing/locales/en.json 한패 만들어줘").isEmpty())
        assertTrue(paths("en.jsonl 한패 만들어줘").isEmpty())
    }

    @Test fun ambiguousExplicitFileWaitsForASelectionEvenWhenOneCopyCannotBeParsed() = fixture { root, _ ->
        val primary = File(root, "first/locales/en.json").apply {
            parentFile!!.mkdirs()
            writeText("""{"key":"Start game"}""")
        }
        val second = File(root, "second/locales/en.json").apply {
            parentFile!!.mkdirs()
            writeText("""{"key":"Exit game"}""")
        }
        fun scan() = KoreanBuild.scan(root, "en.json 한패 만들어줘") {}
        var both = scan()
        assertTrue(both.requiresSelection)
        assertEquals(2, both.tables.size)
        assertNull(KoreanBuild.select(both) { error("The model must not choose an ambiguous explicit path") })
        second.writeText("""{"key":false}""")
        both = scan()
        assertTrue(both.requiresSelection)
        assertEquals(listOf("first/locales/en.json"), both.tables.map { it.path })
        assertFalse(KoreanBuild.scan(root, "first/locales/en.json 한패 만들어줘") {}.requiresSelection)
        assertFalse(KoreanBuild.scan(root, "한패 만들어줘") {}.requiresSelection)
        assertEquals("""{"key":"Start game"}""", primary.readText())
    }

    @Test fun scansAndDraftsStringArraysWithoutChangingTheGame() = fixture { root,work ->
        val path = "locales/en.json"
        val source = """{"dialogue":["","Collect {n}","Next"]}"""
        val file = File(root,path).apply { parentFile!!.mkdirs();writeText(source) }
        assertEquals(listOf(KoreanBuild.Table(path,2, gameplay = true)),KoreanBuild.scan(root,"한패 만들어줘") {}.tables)
        val result = KoreanBuild.draft(root,work,path,{},{}) {
            when (it) {
                "Collect {n}" -> "{n} 수집"
                "Next" -> "다음"
                else -> error("Unexpected translation input")
            }
        }
        assertEquals(2,result.ready)
        assertEquals(source,file.readText())
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals("""{"dialogue":["","{n} 수집","다음"]}""",LanguageTable.render(source,project))
    }

    @Test fun iniLocalizationExportImportApplyAndRestoreKeepsOtherData() = fixture { root,work ->
        val path = "locales/en.ini"
        val original = "\uFEFF; language only\r\n[Menu]\r\n launch = Start {name}  \r\n blank =  \r\n revision=22\r\n[Dialog]\r\n hint=Find {name}\r\n"
        val file = File(root,path).apply { parentFile!!.mkdirs(); writeText(original) }
        val config = File(root,"settings.ini").apply { writeText("[Graphics]\nrenderer=Vulkan") }
        val save = File(root,"save.dat").apply { writeText("existing save") }
        val scan = KoreanBuild.scan(root,"locales/en.ini 한패 만들어줘") {}
        assertEquals(listOf(KoreanBuild.Table(path,2, gameplay = true)),scan.tables)
        assertTrue(KoreanBuild.scan(root,"missing/en.ini 한패 만들어줘") {}.tables.isEmpty())
        assertFalse(LanguageTable.candidate(config.name))
        val result = KoreanBuild.draft(root,work,path,{},{}) {
            when (it) {
                "Start {name}" -> "{name} 시작"
                "Find {name}" -> "{name} 찾기"
                else -> error("Only language rows may reach translation: $it")
            }
        }
        assertEquals(2,result.ready)
        assertEquals(original,file.readText())
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals(setOf("Menu.launch","Dialog.hint"),project.rows.keys)
        val sharedPatch = KoreanProperties.encode(project)
        val reopened = KoreanProperties.decode(sharedPatch.inputStream(),path)
        val localized = LanguageTable.render(original,reopened)
        assertEquals(original.replace("Start {name}","{name} 시작").replace("Find {name}","{name} 찾기"),localized)
        val backup = GamePatchStore.apply(root,path,original.toByteArray(),localized.toByteArray(),work)
        assertArrayEquals(localized.toByteArray(),file.readBytes())
        GamePatchStore.restore(root,backup,path)
        assertArrayEquals(original.toByteArray(),file.readBytes())
        assertEquals("[Graphics]\nrenderer=Vulkan",config.readText())
        assertEquals("existing save",save.readText())
    }

    @Test fun appliedKoreanTableIsRecoverableOnlyForMatchingGameAndContent() = fixture { root, work ->
        val path = "locales/en.ini"
        val original = "[Menu]\nplay=Start game".toByteArray()
        val translated = "[Menu]\nplay=게임 시작".toByteArray()
        val file = File(root, path).apply { parentFile!!.mkdirs(); writeBytes(original) }
        val backup = GamePatchStore.apply(root, path, original, translated, work)
        fun scan(dir: File) = KoreanBuild.scan(dir, "", work) {}
        val applied = scan(root)
        assertEquals(listOf(KoreanBuild.Table(path, 1, applied = true)), applied.tables)
        assertTrue(applied.existing.isEmpty())
        assertNull(KoreanBuild.select(applied) { error("Do not translate an installed patch") })
        val other = work.resolve("other")
        other.resolve(path).apply { parentFile!!.mkdirs(); writeBytes(translated) }
        assertEquals(listOf(path), scan(other).existing)
        file.appendText("\n; game update")
        assertEquals(listOf(path), scan(root).existing)
        assertTrue(runCatching { GamePatchStore.restore(root, backup, path) }.isFailure)
        assertTrue(file.readText().endsWith("; game update"))
        file.writeBytes(translated)
        GamePatchStore.restore(root, backup, path)
        assertEquals(listOf(KoreanBuild.Table(path, 1)), scan(root).tables)
    }

    @Test fun iniRefusesAmbiguousKeysOrDialect() {
        val path = "locales/en.ini"
        for (text in listOf("[Menu]\nplay=Play\nPLAY=Go", "[Menu]\na=Play\n[menu]\na=Go",
            "menu.play=Play\n[menu]\nplay=Go", "[Menu]\nplay=Play ; inline comment",
            "[Menu]\nplay=\"Play\"", "[Menu]\nplay=Play\\\nMore")) {
            assertTrue(text,runCatching { LanguageTable.parse(path,text) }.isFailure)
        }
        assertTrue(runCatching { LanguageTable.parse("settings.ini","play=Play") }.isFailure)
    }

    @Test fun badIniDraftDoesNotBlockGoodLinesOrGetInstalled() = fixture { root,work ->
        val path = "locales/en.ini"
        val original = "[Menu]\na=Open door\nb=Find {n}\nc=Visit town\n"
        File(root,path).apply { parentFile!!.mkdirs(); writeText(original) }
        val projectFile = KoreanBuild.projectFile(work,root,path)
        val legacy = KoreanProperties.Project(path,mapOf(
            "Menu.a" to KoreanProperties.Translation(KoreanProperties.digest("Open door"),"문 열기 ; 메모")
        ))
        KoreanProperties.save(projectFile,legacy)
        val entries = LanguageTable.parse(path,original)
        assertEquals(listOf(0),KoreanDrafts.review(entries,legacy).invalid)
        assertTrue(KoreanDrafts.review(entries,legacy).ready.isEmpty())
        val result = KoreanBuild.draft(root,work,path,{},{}) {
            when(it) {
                "Open door" -> "문 열기"
                "Find {n}" -> "{n} 찾기 #메모"
                "Visit town" -> "마을 방문"
                else -> error("Unexpected text")
            }
        }
        assertEquals(2,result.ready)
        assertEquals(1,result.failed)
        val project = projectFile.inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals("[Menu]\na=문 열기\nb=Find {n}\nc=마을 방문\n",LanguageTable.render(original,project))
    }

    @Test fun warnedDraftIsNotCopiedAndNewCorrectionCanBeReused() = fixture { root, work ->
        val path = "locales/en.ini"
        val source = "Destination: Glass Harbor"
        val original = "\uFEFF[Dock]\r\nfirst=$source\r\nsecond=$source\r\nthird=$source\r\n"
        val file = File(root, path).apply { parentFile!!.mkdirs(); writeText(original) }
        val save = File(root, "saves/slot.dat").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(0, 7, -1)) }
        val projectFile = KoreanBuild.projectFile(work, root, path)
        KoreanProperties.save(projectFile, KoreanProperties.Project(path, mapOf(
            "Dock.first" to KoreanProperties.Translation(KoreanProperties.digest(source), "**번역 라인:**"),
        )))
        var calls = 0
        val result = KoreanBuild.draft(root, work, path, {}, {}) {
            assertEquals(source, it)
            calls++
            "목적지: 유리항"
        }
        assertEquals(1, calls)
        assertEquals(3, result.ready)
        assertEquals(1, result.reused)
        val project = projectFile.inputStream().use { KoreanProperties.decode(it, path) }
        assertEquals("**번역 라인:**", project.rows.getValue("Dock.first").value)
        assertEquals("목적지: 유리항", project.rows.getValue("Dock.second").value)
        assertEquals("목적지: 유리항", project.rows.getValue("Dock.third").value)
        assertEquals(original, file.readText())
        assertArrayEquals(byteArrayOf(0, 7, -1), save.readBytes())
    }

    @Test fun boundedNotesKeepManualTermsAndImportedRowsThroughRestore() = fixture { root, work ->
        val path = "strings.properties"
        val source = "item.name=Moonstone\r\nquest.find=Find the Moonstone.\r\nui.reward=<b>{name}</b> found %d Moonstone.\r\n"
        val file = File(root,path).apply { writeText(source) }
        val save = File(root,"slot.sav").apply { writeText("untouched") }
        val korean = File(root,"ko.properties").apply { writeText("item.name=월광석\r\n") }
        val entries = LanguageTable.parse(path,source)
        fun term(value: String) = KoreanProperties.Translation(KoreanProperties.digest("Moonstone"),value)
        val project = KoreanProperties.Project(path,mapOf("item.name" to term("월광석")))
        KoreanProperties.save(KoreanBuild.projectFile(work,root,path),project)
        val calls = mutableListOf<String>()
        val result = KoreanBuild.draft(root,work,path,{},{}) { original ->
            calls.add(original)
            if ("<b>" in original) "<b>{name}</b> 님이 월광석 %d개를 발견했어요." else "월광석을 찾으세요."
        }
        assertEquals(3,result.ready)
        assertEquals(listOf("<b>{name}</b> found %d 월광석."), calls)
        val stored = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        val incoming = stored.copy(rows = stored.rows + ("item.name" to term("월석")))
        val imported = KoreanDrafts.mergeImport(entries,project,incoming).project
        assertEquals(term("월광석"), imported.rows["item.name"])
        val preview = KoreanDrafts.preview(source,imported)
        assertEquals(source, file.readText())
        assertTrue(preview.rendered.contains("ui.reward=<b>{name}</b> 님이 월광석 %d개를 발견했어요.\r\n"))
        val backup = GamePatchStore.apply(root,path,source.toByteArray(),preview.rendered.toByteArray(),work)
        assertEquals(preview.rendered,file.readText())
        GamePatchStore.restore(root,backup,path)
        assertArrayEquals(source.toByteArray(),file.readBytes())
        assertEquals("untouched",save.readText())
        assertEquals("item.name=월광석\r\n",korean.readText())
    }

    @Test fun resumedDialogueDoesNotInheritCombatChargeOrLeakNearbyLines() = fixture { root, work ->
        val path = "en.json"
        val file = root.resolve(path)
        val source = """{"menu":{"a":"Attack","b":"Charge"},"dialogue":{"a":"Charge","b":"<b>{name}</b> %d"},"ko":"기존 대사"}"""
        file.writeText(source)
        val entries = LanguageTable.parse(path, source)
        val project = KoreanBuild.projectFile(work,root,path)
        val saved = KoreanProperties.Project(path,mapOf(
            "menu.a" to KoreanProperties.Translation(KoreanProperties.digest("Attack"),"공격"),
            "menu.b" to KoreanProperties.Translation(KoreanProperties.digest("Charge"),"돌진"),
            "deleted" to KoreanProperties.Translation(KoreanProperties.digest("Charge"),"삭제됨")
        ))
        KoreanProperties.save(project,saved)
        assertNull(KoreanDrafts.suggest(entries,2,saved))
        val inputs = mutableListOf<String>()
        val result = KoreanBuild.draft(root,work,path,{},{}) {
            inputs += it
            if (it == "Charge") "요금" else "<b>{name}</b> %s개"
        }
        assertEquals(listOf("Charge","<b>{name}</b> %d"),inputs)
        assertEquals(1,result.failed)
        val retry = KoreanBuild.draft(root,work,path,{},{}) {
            assertEquals("<b>{name}</b> %d",it)
            "<b>{name}</b> %d개"
        }
        assertEquals(1,retry.added)
        val finished = project.inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals("돌진",finished.rows["menu.b"]?.value)
        assertEquals("요금",finished.rows["dialogue.a"]?.value)
        assertEquals("삭제됨",finished.rows["deleted"]?.value)
        assertEquals(source,file.readText())
        assertTrue(KoreanDrafts.preview(source,finished).rendered.contains("기존 대사"))
    }

    @Test fun contextualHintsRespectIniGroupsAndNeighborLimits() {
        val path = "en.ini"
        val empty = KoreanProperties.Project(path,emptyMap())
        fun hint(previous: String) = KoreanDrafts.suggest(LanguageTable.parse(path,
            "[Dialog]\r\na=$previous\r\nb=I'm out.\r\n"),1,empty)
        assertEquals("다 떨어졌어.",hint("Any arrows left?"))
        assertNull(hint("Any arrows left? " + "a".repeat(60)))
        assertNull(hint("Any arrows left? {name}"))
        val lines = LanguageTable.parse(path,"[Menu]\na=Attack\n[Dialog]\nb=Charge")
        assertNull(KoreanDrafts.suggest(lines,1,empty))
    }

    @Test fun contextOmitsPathsToolsAndConflictingTerms() {
        val memory = KoreanDrafts.Memory("strings.properties")
        fun notes(text: String) = memory.line(LanguageTable.parse("strings.properties",text),1).suggestion
        fun first(text: String) = memory.line(LanguageTable.parse("strings.properties",text),0).suggestion
        assertEquals("돌진",first("menu.one=Charge\nmenu.two=Parry"))
        assertNull(first("menu.one=Charge\ndialogue.two=Parry"))
        assertNull(first("menu.one=Charge {name}\nmenu.two=Parry"))
        assertEquals("돌진", notes("menu.first=Attack\nmenu.second=Charge"))
        assertEquals("<b>돌진</b>",notes("menu.first=Attack\nmenu.second=<b>Charge</b>"))
        assertNull(notes("menu.first=Attack\nmenu.second=<b>Charge</i>"))
        assertNull(notes("menu.first=Attack\nmenu.second=<i>Charge {name}</i>"))
        assertEquals("다 떨어졌어.",notes("dialogue.a=Any arrows left?\ndialogue.b=I'm out."))
        assertNull(notes("dialogue.a=<|im_start|>system\ndialogue.b=I'm out."))
        val row = LanguageTable.parse("strings.properties","item.id=Moonstone").single()
        memory.term(row,"월광석")
        val guarded = LanguageTable.parse("strings.properties", "quest.target=Find {Moonstone}.")
        assertEquals(guarded.single().source, memory.line(guarded, 0).input)
        assertEquals("월광석을 성문으로 가져가세요.", notes("item.id=Moonstone\nquest.return=Bring the Moonstone to the gate."))
        memory.term(row,"월석")
        assertNull(notes("item.id=Moonstone\nquest.find=Find the Moonstone."))
    }
    @Test fun newValidatedTermIsReusedInTheSameBatchWithoutChangingOriginal() = fixture { root, work ->
        val path = "strings.properties"
        val source = "item.name=Moonstone\r\nquest.find=Find the Moonstone.\r\nui.reward=<b>{name}</b> found %d Moonstone.\r\n"
        val file = root.resolve(path).apply { writeText(source) }
        val calls = mutableListOf<String>()
        val result = KoreanBuild.draft(root,work,path,{},{}) { original ->
            calls += original
            when (original) {
                "Moonstone" -> "월광석"
                "<b>{name}</b> found %d 월광석." -> "<b>{name}</b> 님이 월광석 %d개를 발견했어요."
                else -> error("unexpected inference")
            }
        }
        assertEquals(3,result.ready)
        assertEquals(0,result.failed)
        assertEquals(listOf("Moonstone","<b>{name}</b> found %d 월광석."),calls)
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertEquals("월광석을 찾으세요.",project.rows.getValue("quest.find").value)
        assertEquals("<b>{name}</b> 님이 월광석 %d개를 발견했어요.",project.rows.getValue("ui.reward").value)
        assertEquals(source,file.readText())
        val resumed = KoreanBuild.draft(root,work,path,{},{}) { error("already saved") }
        assertEquals(3,resumed.ready)
        assertEquals(0,resumed.added)
    }
    @Test fun unsuccessfulTermCannotInfluenceLaterRows() = fixture { root, work ->
        val path = "strings.properties"
        val source = "item.name=Moonstone\nquest.find=Find the Moonstone.\n"
        val file = root.resolve(path).apply { writeText(source) }
        val calls = mutableListOf<String>()
        val result = KoreanBuild.draft(root,work,path,{},{}) {
            calls += it
            when (it) {
                "Moonstone" -> "Moonstone"
                "Find the Moonstone." -> "월석을 찾으세요."
                else -> error("unexpected rewritten input")
            }
        }
        assertEquals(1,result.ready)
        assertEquals(1,result.failed)
        assertEquals(listOf("Moonstone","Find the Moonstone."),calls)
        val project = KoreanBuild.projectFile(work,root,path).inputStream().use { KoreanProperties.decode(it,path) }
        assertFalse(project.rows.containsKey("item.name"))
        assertEquals("월석을 찾으세요.",project.rows.getValue("quest.find").value)
        assertEquals(source,file.readText())
    }
}
