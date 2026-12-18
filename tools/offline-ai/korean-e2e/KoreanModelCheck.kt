package com.droiddeck.launcher.files

import java.io.File
import java.security.MessageDigest
import kotlin.system.measureTimeMillis

private fun sha(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(1024 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

fun main(args: Array<String>) {
    val model = File(args[0])
    val profile = AiModelCatalog.initial
    check(profile.name == "Nanbeige4.3-3B Q6_K" && profile.template == "nanbeige43")
    check(model.length() == profile.size && sha(model) == profile.sha) { "Model size or SHA-256 mismatch" }
    println("${profile.name} bytes=${profile.size} sha256=${profile.sha}")
    val work = File(args[2])
    check(work.listFiles()?.isEmpty() == true)
    val root = work.resolve("game")
    val path = "locales/en.ini"
    val game = File(args[1]).copyTo(root.resolve("game.py"))
    val target = root.resolve(path).apply { parentFile!!.mkdirs() }
    val save = root.resolve("saves/slot1").apply { parentFile!!.mkdirs() }
    val backups = work.resolve("backups")
    val greet = "Welcome back, {name}!"
    val win = "You found the hidden number!"
    val original = "\uFEFF; Guess the number\r\n[Game]\r\ngreet = $greet\r\nwin = $win\r\n"
    val saved = "Jin\n7\n".toByteArray()
    target.writeText(original)
    save.writeBytes(saved)

    fun unchanged(expected: String) {
        check(target.readBytes().contentEquals(expected.toByteArray()))
        check(save.readBytes().contentEquals(saved))
    }

    fun play(stage: String, expected: String, greeting: String, victory: String) {
        unchanged(expected)
        val process = ProcessBuilder("python3", game.absolutePath).redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write("5\n7\n") }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0 && output == "${greeting.replace("{name}", "Jin")}\n↑\n$victory\n") { output }
        unchanged(expected)
        target.copyTo(work.resolve("$stage.ini"))
        work.resolve("$stage.txt").writeText(output)
        println("$stage locale=${sha(target)} save=${sha(save)}\n$output")
    }

    play("before", original, greet, win)
    val request = "한글 패치 만들어줘"
    check(KoreanBuild.requested(request))
    val table = KoreanBuild.scan(root, request, backups) {}.tables.single()
    check(table.path == path && table.count == 2 && !table.applied)
    val responses = linkedMapOf<String, String>()
    val draft = KoreanBuild.draft(root, work, path, {}, ::println) { source ->
        val prompt = OfflineAi.translation(source)
        check(prompt.startsWith("<|im_start|>system\nDROIDDECK_TRANSLATION_LINE\n"))
        check(prompt.endsWith("<|im_start|>user\n$source<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"))
        work.resolve("prompt-${responses.size}.txt").writeText(prompt)
        AiNative.setNativeCancelled(false)
        val answer: String
        val elapsed = measureTimeMillis {
            answer = AiNative.generate(model.absolutePath.toByteArray(), prompt.toByteArray(), 4096, true)
                .decodeToString(throwOnInvalidSequence = true).trim()
        }
        val peak = AiNative.lastPeakRss()
        println("JNI ${elapsed}ms peak_rss=$peak | $source → $answer")
        check(peak in 1 until OfflineAi.RAM_BUDGET_BYTES)
        check(responses.put(source, answer) == null)
        answer
    }
    println(draft.describe())
    check(draft.ready == 2 && draft.failed == 0 && draft.reused == 0 && responses.keys == setOf(greet, win))
    unchanged(original)
    val entries = LanguageTable.parse(path, original)
    val project = KoreanBuild.projectFile(work, root, path).inputStream().use { KoreanProperties.decode(it, path) }
    val review = KoreanDrafts.review(entries, project)
    check(review.ready.size == 2)
    val document = work.resolve("guess.ddko")
    document.writeBytes(KoreanProperties.encode(project.copy(rows = review.ready)))
    val incoming = document.inputStream().use { KoreanProperties.decode(it, path) }
    val imported = importRows(entries, KoreanProperties.Project(path, emptyMap()), incoming)
    check(imported == project)
    for (entry in entries) {
        val row = imported.rows.getValue(entry.key)
        check(row.value == responses.getValue(entry.source))
        check(row.fingerprint == KoreanProperties.digest(entry.source))
        LanguageTable.validateReplacement(path, entry.source, row.value)
    }
    val greeting = imported.rows.getValue("Game.greet").value
    val victory = imported.rows.getValue("Game.win").value
    check(runCatching { LanguageTable.validateReplacement(path, greet, greeting.replace("{name}", "")) }.isFailure)
    check(runCatching { LanguageTable.validateReplacement(path, win, "$victory ; comment") }.isFailure)
    val proposal = LanguageTable.render(original, imported)
    check(proposal == original.replace(greet, greeting).replace(win, victory))
    unchanged(original)
    val reviewed = sha(document)
    println("Review $path → $greeting / $victory")
    println("To apply to the temporary game only, enter APPLY $reviewed")
    check(readlnOrNull() == "APPLY $reviewed" && sha(document) == reviewed) { "Not approved" }
    val backup = GamePatchStore.apply(root, path, original.toByteArray(), proposal.toByteArray(), backups)
    try {
        play("patched", proposal, greeting, victory)
        check(KoreanBuild.scan(root, request, backups) {}.tables.single().applied)
        check(GamePatchStore.findMatchingBackup(root, path, backups) == backup)
    } finally {
        GamePatchStore.restore(root, backup, path)
    }
    play("restored", original, greet, win)
    check(!KoreanBuild.scan(root, request, backups) {}.tables.single().applied)
    println("PASS model → review → .ddko → approved fixture apply → gameplay → restore")
}
