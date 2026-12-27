package com.droiddeck.launcher.files

import com.droiddeck.launcher.core.GameEnvironment
import com.droiddeck.launcher.core.GameResolution

internal data class GraphicsRunEvidence(
    val direct: Boolean?,
    val resolution: String,
    val cap: Int?,
    val gpu: String,
    val driver: String,
    val mode: String,
    val android: String,
    val linux: String,
    val globalResolution: String,
) {
    fun summary() = "게임별 저장값 · 직접 실행 " + when (direct) {
        true -> "켜짐"
        false -> "꺼짐"
        null -> "미확인"
    } + " · 해상도 $resolution · FPS 상한 " + when (cap) {
        null -> "미확인"
        0 -> "해제"
        else -> cap.toString()
    } + "\nAndroid Vulkan GPU $gpu · 드라이버 $driver" +
        "\n전역 RUN 설정 · 해상도 $globalResolution · GPU 모드 $mode · Android $android · Linux $linux" +
        "\n실제 게임 렌더러·드라이버·출력 해상도·FPS 미확인"

    fun prompt() = "Saved game direct=${direct ?: "unknown"}, resolution=$resolution, game FPS limit=${cap ?: "unknown"} (0=off, not measured). " +
        "Android Vulkan GPU=$gpu driver=$driver. Game driver/output unknown. " +
        "Global RUN only: mode=$mode Android=$android Linux=$linux res=$globalResolution. "

    companion object {
        private fun label(value: String?) = value?.trim()?.takeIf {
            it.length in 1..64 && it.all { c -> c.isLetterOrDigit() || c in " ._()+-" }
        } ?: "미확인"

        fun scope(id: String?): String? {
            val number = id?.toULongOrNull()?.takeIf { it > 0uL && it.toString() == id } ?: return null
            if (number <= 0xffffffffuL) return id
            val app = number shr 32
            return app.toString().takeIf { app >= 0x80000000uL && (number and 0xffffffffuL) == 0x02000000uL }
        }

        fun from(id: String?, config: GameEnvironment.Config?, cap: Int?, vk: Map<String,String>,
                 mode: String, android: String, linux: String, globalResolution: String): GraphicsRunEvidence {
            val key = scope(id)
            val direct = if (key != null && config != null) GameEnvironment.gameNoSteam(config,key) else null
            val resolution = if (key == null || config == null) "미확인" else {
                val choice = GameEnvironment.gameResolution(config,key)
                when {
                    choice != null -> GameResolution.format(choice)
                    GameEnvironment.GAME_RESOLUTION in config.entries(key) -> "미확인"
                    else -> "별도 설정 없음"
                }
            }
            val device = vk.takeUnless { "error" in it }.orEmpty()
            val driver = listOfNotNull(device["driver_name"],device["driver_version"]).joinToString(" ")
            return GraphicsRunEvidence(direct,resolution,cap,label(device["device"]),label(driver),
                label(mode),label(android.ifEmpty { "미지정" }),label(linux.ifEmpty { "미지정" }),label(globalResolution))
        }
    }
}
