package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import kotlinx.coroutines.CancellationException

/**
 * An individual review inference operates on the exact displayed source and
 * saved project. It has no UI state and never writes a draft or a game file.
 */
internal object ReviewSingleRunner {
    class Stale(val label: String) : IllegalStateException(label)

    fun run(path: String, original: String, saved: KoreanProperties.Project, key: String,
            readSource: () -> String, readProject: () -> KoreanProperties.Project,
            local: (String) -> String, plan: (() -> String)? = null,
            free: (() -> String)? = null): KoreanAiTranslator.Draft {
        require(saved.path == path)
        fun revalidate() {
            if (readSource() != original) throw Stale(ReviewBatchRunner.SOURCE_CHANGED)
            if (readProject() != saved) throw Stale(ReviewBatchRunner.PROJECT_CHANGED)
        }
        revalidate()
        val entries = LanguageTable.parse(path,original)
        val position = entries.indexOfFirst { it.key == key }
        require(position >= 0)
        val source = entries[position].source
        val line = KoreanDrafts.memory(entries,saved).line(entries,position)
        // The outer routes can catch normal inference errors and try another
        // provider. Check the snapshot before *each* route/part so an intervening
        // edit cannot trigger external transmission of a stale source.
        fun guarded(infer: () -> String): String {
            revalidate()
            return infer()
        }
        val result = try {
            KoreanAiTranslator.translateLocal(source,
                local = { part -> guarded {
                    val output = local(if (part == source) line.input else part)
                    AppEventLog.modelCheck(AppEventLog.Hint.NO_DRAFT) {
                        require(line.required.all { output.contains(it) })
                        if (line.required.isNotEmpty() &&
                            line.input.any { it in 'A'..'Z' || it in 'a'..'z' })
                            require(output.trim() != line.input)
                    }
                    output
                } },
                plan = plan?.let { infer -> { guarded(infer) } },
                free = free?.let { infer -> { guarded(infer) } })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A provider error must not hide a concurrent source or project edit.
            revalidate()
            throw e
        }
        revalidate()
        AppEventLog.modelCheck(AppEventLog.Hint.NO_DRAFT) {
            LanguageTable.validateReplacement(path,source,result.text)
        }
        return result
    }
}
