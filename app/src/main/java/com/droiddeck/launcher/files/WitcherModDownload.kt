package com.droiddeck.launcher.files

internal object WitcherModDownload {
    const val OFFICIAL_FILES = "https://www.nexusmods.com/witcher3/mods/13046?tab=files"
    fun available(steamId: Int?): Boolean = steamId == 292030
}
