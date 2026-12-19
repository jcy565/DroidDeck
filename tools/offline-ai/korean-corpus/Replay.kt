package com.droiddeck.launcher.files

import java.io.File

private const val PATH = "locales/en.ini"

fun main(args: Array<String>) {
    val work = File(args[0])
    val root = work.resolve("game")
    val play = File(args[1])
    val resources = File(args[2])
    val target = root.resolve(PATH)
    val original = target.readBytes()
    val text = original.decodeToString()
    val entries = LanguageTable.parse(PATH, text)
    val lines = resources.resolve("lines.tsv").readLines().drop(1).map { it.split('\t') }
    check(entries.map { listOf(it.key, it.source) } == lines.map { it.take(2) })
    val preserved = listOf("saves/slot1", "controls.cfg").associate { root.resolve(it) to root.resolve(it).readBytes() }
    val backups = work.resolve("backups")

    fun unchanged(expected: ByteArray) {
        check(target.readBytes().contentEquals(expected))
        check(preserved.all { (file, bytes) -> bytes.contentEquals(file.readBytes()) })
    }

    fun display(stage: String, expected: ByteArray, project: KoreanProperties.Project) {
        unchanged(expected)
        val out = work.resolve(stage)
        val game = ProcessBuilder("python3", "-B", play.path, root.path, out.path)
            .redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        game.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
            for (e in entries) writer.appendLine(project.rows[e.key]?.value ?: e.source)
        }
        check(game.waitFor() == 0)
        unchanged(expected)
        println("$stage INI=${sha(target)} displays=${sha(out.resolve("screens.json"))}")
    }

    val empty = KoreanProperties.Project(PATH, emptyMap())
    val request = "한글 패치 만들어줘"
    fun scan() = KoreanBuild.scan(root, request, backups) {}.tables.single { it.path == PATH }
    check(KoreanBuild.requested(request) && !scan().applied)
    val probes = play.resolveSibling("probes.tsv").readLines().drop(1)
    val probeReport = work.resolve("probes.tsv")
    probeReport.writeText("case\texpected\tdetected\n")
    for (line in probes) {
        val (id, source, value, expected) = line.split('\t')
        LanguageTable.validateReplacement(PATH, source, value)
        probeReport.appendText("$id\t$expected\t${KoreanDrafts.hasEnglishNote(source, value)}\n")
    }
    display("original", original, empty)
    val variants = when (args[3]) {
        "reference" -> listOf("reference")
        "replay" -> listOf("raw", "recovered", "reference")
        else -> listOf("raw", "reference")
    }
    val retry = if (args[3] == "replay") {
        val file = play.resolveSibling("retry.ddko")
        check(sha(file) == "77a1b09f419a0a4a16145e93b82a628d42290817e78a14a73c0154382de35273")
        file.inputStream().use { KoreanProperties.decode(it, PATH) }
    } else empty
    for (variant in variants) {
        val rows = linkedMapOf<String, KoreanProperties.Translation>()
        val report = work.resolve("$variant.tsv")
        report.writeText("key\tformat\taccepted\tenglish\theading\texact_reference\n")
        for ((index, e) in entries.withIndex()) {
            val reference = lines[index][2]
            val value = if (variant == "reference") reference else {
                val prompt = OfflineAi.translation(e.source)
                check(KoreanProperties.digest(prompt) == work.resolve("input/${e.key}.sha").readText())
                if (variant == "recovered" && e.key in retry.rows) {
                    check(work.resolve("input/${e.key}.missing").exists())
                    retry.rows.getValue(e.key).value
                } else if (work.resolve("input/${e.key}.missing").exists()) {
                    println("$variant ${e.key} | no response, retaining source")
                    report.appendText("${e.key}\tNO_RESPONSE\tfalse\tfalse\tfalse\tfalse\n")
                    continue
                } else work.resolve("input/${e.key}.raw").readText().trim()
            }
            val format = try {
                LanguageTable.validateReplacement(PATH, e.source, value)
                "OK"
            } catch (error: IllegalArgumentException) {
                error.message ?: "Invalid"
            }
            val accepted = format == "OK" && (variant == "reference" ||
                runCatching { KoreanAiTranslator.translate(e.source, { value }).text }.getOrNull() == value)
            if (accepted) rows[e.key] = KoreanProperties.Translation(KoreanProperties.digest(e.source), value)
            val advisory = accepted && KoreanDrafts.hasEnglishNote(e.source, value)
            val heading = accepted && KoreanDrafts.hasTranslationHeading(e.source, value)
            println("$variant ${e.key} | ${e.source} → $value | $format accepted=$accepted note=$advisory heading=$heading")
            report.appendText("${e.key}\t$format\t$accepted\t$advisory\t$heading\t${value == reference}\n")
        }
        val project = KoreanProperties.Project(PATH, rows)
        val review = KoreanDrafts.review(entries, project)
        check(review.ready == rows && rows.isNotEmpty())
        if (variant == "reference") check(rows.size == entries.size)
        val document = work.resolve("$variant.ddko")
        document.writeBytes(KoreanProperties.encode(project.copy(rows = review.ready)))
        when {
            variant == "reference" -> check(document.readBytes().contentEquals(resources.resolve("reference.ddko").readBytes()))
            variant == "recovered" -> {
                val first = work.resolve("raw.ddko").inputStream().use { KoreanProperties.decode(it, PATH) }
                check(importRows(entries, first, retry) == project && rows.size == entries.size)
            }
            args[3] == "infer" -> check(document.readBytes().contentEquals(work.resolve("live/accepted.ddko").readBytes()))
            else -> {
                check(sha(document) == work.resolve("input/accepted.sha").readText())
                val dock = project.copy(rows = rows.filterKeys { it.startsWith("Dock.") })
                check(KoreanProperties.encode(dock).contentEquals(resources.resolve("dock.ddko").readBytes()))
            }
        }
        val imported = importRows(entries, empty, document.inputStream().use { KoreanProperties.decode(it, PATH) })
        check(imported == project)
        val proposed = LanguageTable.render(text, imported).toByteArray()
        unchanged(original)
        val hash = sha(document)
        val approval = "APPLY $variant $hash"
        println("Ready ${rows.size}/${entries.size}, notes=${review.englishNotes.map { entries[it].key }}")
        println("Headings=${review.translationHeadings.map { entries[it].key }}")
        println("To apply only to the temporary game, enter $approval")
        check(readlnOrNull() == approval && sha(document) == hash) { "Not approved" }
        val backup = GamePatchStore.apply(root, PATH, original, proposed, backups)
        try {
            check(scan().applied)
            display(variant, proposed, imported)
        } finally {
            GamePatchStore.restore(root, backup, PATH)
            unchanged(original)
        }
        check(!scan().applied)
        display("$variant-restored", original, empty)
        check(work.resolve("original/screens.json").readBytes().contentEquals(
            work.resolve("$variant-restored/screens.json").readBytes()))
        println("restored ${original.size} bytes, unchanged " + preserved.keys.joinToString { "${it.name}=${sha(it)}" })
    }
}
