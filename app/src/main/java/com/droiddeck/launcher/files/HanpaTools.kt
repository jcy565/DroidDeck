package com.droiddeck.launcher.files

import java.io.File

internal object HanpaTools {
    const val VERSION = 1
    enum class Link(val url: String) {
        RELEASES(UnityToolGuide.RELEASES),
        GUIDE(UnityToolGuide.GUIDE),
        LOADER("https://docs.bepinex.dev/articles/user_guide/installation/index.html")
    }

    fun fallback(root: File, report: FolderUsage.Report): UnityToolGuide? {
        if (report.partial || report.engines != setOf("Unity")) return null
        return UnityToolGuide.detect(root)
    }
}
