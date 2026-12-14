package com.droiddeck.launcher.files

import java.nio.ByteBuffer

internal object LocalGameAdvisor {
    fun decode(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().also {
            require(it.none { c -> c.isISOControl() && c !in "\t\r\n" }) { "UTF-8 텍스트 파일만 지원합니다." }
        }

    fun replacement(target: String, source: String?, input: java.io.InputStream): String {
        require(target.substringAfterLast('.').lowercase() in GamePatchStore.extensions)
        val payload = GamePatchStore.readLimited(input)
        if (target.equals(source, ignoreCase = true)) return decode(payload)
        require(source?.endsWith(".zip", ignoreCase = true) == true) { "이름이 같은 텍스트 파일이나 단일 파일 ZIP을 선택하세요." }
        return java.util.zip.ZipInputStream(payload.inputStream()).use { zip ->
            val entry = zip.nextEntry ?: error("빈 ZIP 파일입니다.")
            require(!entry.isDirectory && entry.name == target && '/' !in entry.name && '\\' !in entry.name) {
                "ZIP 최상위에 대상과 이름이 같은 파일 하나만 지원합니다."
            }
            val text = decode(GamePatchStore.readLimited(zip))
            require(zip.nextEntry == null) { "여러 파일을 포함한 ZIP은 지원하지 않습니다." }
            text
        }
    }

    fun diagnose(log: String): String {
        val signals = listOf(
            "VK_ERROR_OUT_OF_DEVICE_MEMORY" to "GPU 메모리 할당 실패가 기록됐습니다. 같은 장면에서 텍스처 품질을 한 단계 낮춰 비교하세요.",
            "reason LOW_MEMORY" to "Android의 메모리 부족 종료 기록입니다. 기록 시각과 게임 종료 시각을 비교하세요.",
            "VK_ERROR_DEVICE_LOST" to "Vulkan 장치 연결 손실이 기록됐습니다. 드라이버 버전과 최초 오류 시각을 확인하세요.",
            "DXGI_ERROR_DEVICE_REMOVED" to "DirectX 장치 손실이 기록됐습니다. DXVK 또는 VKD3D 로그의 첫 오류를 확인하세요."
        )
        return signals.filter { log.contains(it.first, ignoreCase = true) }
            .joinToString("\n") { (signal, advice) -> "$signal · $advice" }
            .ifBlank { "알려진 오류 신호가 없습니다. 검은 화면의 원인은 이 로그만으로 확정하기 어렵습니다." }
    }

    private const val UNREAL = "/Script/Engine.GameUserSettings"

    /** Combine explicitly requested resolution and frame limit in one reviewed plan.
     * Unknown configurations are rejected instead of inventing settings.
     */
    fun optimize(original: String, command: String = ""): GameConfigPreview.Preview {
        val unreal = original.lineSequence().any { it.trim() == "[$UNREAL]" }
        val q = command.lowercase()
        val fpsMatch = Regex("(?<![0-9])([0-9]{1,3})\\s*(?:fps|프레임)").find(q)
        val fps = fpsMatch?.groupValues?.get(1)?.toInt()
            ?: if ("30" in q || "배터리" in q) 30 else null
        require(fps == null || fps in 15..120) { "지원 프레임 제한은 15~120 FPS입니다." }
        val resolution = Regex("(?<![0-9])(720|900|1080)\\s*p").find(q)?.groupValues?.get(1)?.toInt()
            ?: if ("900" in q || "균형" in q) 900 else if ("720" in q) 720 else null
        val height = resolution ?: if (fps == null) 720 else null
        val updates = linkedMapOf<String, String>()
        if (fps != null) {
            require(unreal) { "이 파일에서 지원하는 프레임 제한 설정을 찾지 못했습니다." }
            updates["FrameRateLimit"] = "$fps.000000"
        }
        if (height != null) {
            val width = height * 16 / 9
            if (unreal) {
                updates["ResolutionSizeX"] = width.toString()
                updates["ResolutionSizeY"] = height.toString()
            } else updates["Resolution"] = "${width}x$height"
        }
        val plan = GameConfigPreview.preview(original, if (unreal) UNREAL else "Render", updates)
        if (fps != null) {
            val previous = plan.changes.firstOrNull { it.key == "FrameRateLimit" }?.before
            val value = if (previous == null) fps.toDouble() else previous.toDoubleOrNull()
            require(value != null && (value == 0.0 || value in fps.toDouble()..1000.0)) {
                "현재 프레임 제한을 높이거나 해석할 수 없는 값은 변경하지 않습니다."
            }
        }
        if (height != null) {
            val width = height * 16 / 9
            val w: Int?
            val h: Int?
            if (unreal) {
                fun previous(key: String, same: Int) =
                    plan.changes.firstOrNull { it.key == key }?.let { it.before.toIntOrNull() ?: -1 } ?: same
                w = previous("ResolutionSizeX", width)
                h = previous("ResolutionSizeY", height)
            } else {
                val previous = plan.changes.firstOrNull { it.key == "Resolution" }?.before ?: return plan
                val size = Regex("([0-9]{2,5})x([0-9]{2,5})").matchEntire(previous)
                w = size?.groupValues?.get(1)?.toInt()
                h = size?.groupValues?.get(2)?.toInt()
            }
            require(w != null && h != null && w >= width && h >= height && w.toLong() * 9 == h.toLong() * 16) {
                "현재 해상도와 화면비에는 이 제안을 적용할 수 없습니다."
            }
        }
        return plan
    }
}
