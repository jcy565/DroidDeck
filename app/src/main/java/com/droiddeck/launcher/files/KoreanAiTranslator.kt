package com.droiddeck.launcher.files

import kotlinx.coroutines.CancellationException
import com.droiddeck.launcher.session.AppEventLog

/** Never applies AI output directly to the game. The caller saves a reviewable project. */
internal object KoreanAiTranslator {
    const val QUESTION = "Translate the supplied game text into Korean; return only one translated line."
    data class Draft(val text: String, val provider: String)
    private val boldMarker = Regex("\\*\\*")

    /** Worker/session or model prerequisites affect the whole batch, not a single source row. */
    internal fun blocksBatch(hint: AppEventLog.Hint): Boolean = when (hint) {
        AppEventLog.Hint.MEMORY, AppEventLog.Hint.WORKER_LOW_MEMORY,
        AppEventLog.Hint.WORKER_TIMEOUT, AppEventLog.Hint.ENGINE_DEADLINE,
        AppEventLog.Hint.BUDGET, AppEventLog.Hint.ENGINE_RSS, AppEventLog.Hint.PEAK,
        AppEventLog.Hint.WORKER_START, AppEventLog.Hint.WORKER_BINDING, AppEventLog.Hint.WORKER_PROTOCOL,
        AppEventLog.Hint.WORKER_NATIVE_CRASH, AppEventLog.Hint.WORKER_CRASH,
        AppEventLog.Hint.WORKER_DIED, AppEventLog.Hint.WORKER_LOST, AppEventLog.Hint.WORKER_STOP,
        AppEventLog.Hint.NATIVE, AppEventLog.Hint.ENGINE_LOAD, AppEventLog.Hint.ENGINE_CONTEXT,
        AppEventLog.Hint.ENGINE_CANCELLED, AppEventLog.Hint.MODEL_FILE, AppEventLog.Hint.NO_MODEL -> true
        else -> false
    }

    fun translate(source: String, local: () -> String, plan: (() -> String)? = null,
                  free: (() -> String)? = null): Draft {
        return translateRoutes(source, local.takeIf { source.length <= 2200 }, plan, free)
    }

    /** Long single-line dialogue uses complete sentence groups rather than a truncated prompt. */
    fun translateLocal(source: String, local: (String) -> String, plan: (() -> String)? = null,
                       free: (() -> String)? = null): Draft {
        if (source.length <= 2200) return translate(source, { local(source) }, plan, free)
        val parts = sentenceGroups(source)
        val segmented: (() -> String)? = parts?.let { groups ->
            {
                groups.map { (line, separator) ->
                    translate(line, { local(line) }).text + separator
                }.joinToString("")
            }
        }
        return translateRoutes(source, segmented, plan, free)
    }

    /** Apply validated review terminology only to the local route, never an external request.
     * Short hints span a whole line; long segmented input is left unchanged. */
    fun reviewPart(source: String, part: String, line: KoreanDrafts.Memory.Line,
                   local: (String) -> String): String {
        val input = if (part == source) line.input else part
        val output = local(input)
        AppEventLog.modelCheck(AppEventLog.Hint.NO_DRAFT) {
            require(line.required.all { output.contains(it) })
            if (line.required.isNotEmpty() && line.input.any { it in 'A'..'Z' || it in 'a'..'z' })
                require(output.trim() != line.input)
        }
        return output
    }

    private fun sentenceGroups(source: String): List<Pair<String, String>>? {
        // Do not split markup, multiline text, or a single unsplittable sentence.
        if (source.length !in 2201..4096 || source != source.trim() ||
            source.any { it.isISOControl() || it in "<>\\\\" } || boldMarker.containsMatchIn(source)) return null
        val boundaries = Regex("(?<=[.!?]) +(?=[A-Z0-9])").findAll(source).toList()
        val groups = mutableListOf<Pair<String, String>>()
        var start = 0
        while (source.length - start > 1000) {
            val split = boundaries.lastOrNull { it.range.first > start && it.range.first - start <= 1000 }
                ?: return null
            groups += source.substring(start, split.range.first) to split.value
            start = split.range.last + 1
            if (groups.size >= 8) return null
        }
        groups += source.substring(start) to ""
        // Each piece must independently preserve the supported variable syntax.
        if (groups.any { (line, _) -> runCatching { KoreanProperties.validate(line, line) }.isFailure }) return null
        return groups
    }

    private fun translateRoutes(source: String, local: (() -> String)?, plan: (() -> String)?,
                                free: (() -> String)?): Draft {
        require(source.isNotBlank() && source.length <= 4096)
        val routes = listOfNotNull(
            local?.let { "내장 AI" to it },
            plan?.let { "ChatGPT 구독" to it },
            free?.let { "외부 무료 AI" to it }
        )
        var firstFailure: AppEventLog.Hint? = null
        for ((name, infer) in routes) {
            try {
                val text = AppEventLog.modelCheck(AppEventLog.Hint.INFERENCE) { infer().trim() }
                AppEventLog.modelCheck(AppEventLog.Hint.NO_DRAFT) {
                    require(!text.contains(HybridAi.ESCALATE, ignoreCase = true))
                    KoreanProperties.validate(source, text)
                    // Extra Markdown would show up literally in game dialogue.
                    require(boldMarker.findAll(source).count() == boldMarker.findAll(text).count())
                    // This is only a conservative language heuristic, not a quality guarantee.
                    require(text.any { it in '\uac00'..'\ud7a3' })
                }
                return Draft(text, name)
            } catch (e: CancellationException) { throw e }
            catch (e: AppEventLog.ModelFailure) {
                if (firstFailure == null) firstFailure = e.reason
            }
        }
        // Preserve a bounded diagnostic, never raw exception messages, game text or credentials.
        throw AppEventLog.ModelFailure(firstFailure ?: AppEventLog.Hint.ENGINE_INPUT)
    }
}
