package com.droiddeck.launcher.files

import java.io.File
import java.security.MessageDigest
import kotlin.system.measureTimeMillis

internal fun sha(file: File): String {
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
    val root = File(args[1])
    val work = File(args[2])
    check(work.mkdir())
    val path = "locales/en.ini"
    val file = root.resolve(path)
    val original = file.readBytes()
    val entries = LanguageTable.parse(path, original.decodeToString())
    val request = "한글 패치 만들어줘"
    check(KoreanBuild.requested(request))
    val table = KoreanBuild.scan(root, request) {}.tables.single()
    check(table.path == path && table.count == entries.size && !table.applied)
    val collected = mutableSetOf<String>()
    val draft = KoreanBuild.draft(root, work, path, {}, ::println) { source ->
        val id = entries.single { it.source == source }.key
        check(collected.add(id))
        val prompt = OfflineAi.translation(source)
        check(prompt.startsWith("<|im_start|>system\nDROIDDECK_TRANSLATION_LINE\n"))
        check(prompt.endsWith("<|im_start|>user\n$source<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"))
        val input = work.resolve("$id.prompt").apply { writeText(prompt) }
        AiNative.setNativeCancelled(false)
        val bytes: ByteArray
        val elapsed = try {
            measureTimeMillis {
                bytes = AiNative.generate(model.absolutePath.toByteArray(), prompt.toByteArray(), 4096, true)
            }
        } catch (error: IllegalStateException) {
            println("$id no JNI response: ${error.message}")
            throw error
        }
        val peak = AiNative.lastPeakRss()
        val output = work.resolve("$id.raw").apply { writeBytes(bytes) }
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        work.resolve("measurements.tsv").appendText("$id\t${sha(input)}\t${sha(output)}\t$elapsed\t$peak\n")
        println("$id ${elapsed}ms peak=$peak | $source → $text")
        check(peak in 1 until OfflineAi.RAM_BUDGET_BYTES)
        text.trim()
    }
    println(draft.describe())
    check(original.contentEquals(file.readBytes()))
    check(draft.reused == 0 && collected.size == entries.size)
    check(entries.all { work.resolve("${it.key}.prompt").isFile })
    check(entries.count { !work.resolve("${it.key}.raw").isFile } <= draft.failed)
    KoreanBuild.projectFile(work, root, path).copyTo(work.resolve("accepted.ddko"))
}
