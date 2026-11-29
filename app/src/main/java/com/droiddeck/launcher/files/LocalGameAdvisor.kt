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

    private val lowMemoryExit = Regex("""\breason(?:[ \t]+LOW_MEMORY\b|[ \t]*=[ \t]*3[ \t]*\(LOW_MEMORY\))""", RegexOption.IGNORE_CASE)

    fun diagnose(log: String): String {
        val signals = listOf(
            "VK_ERROR_OUT_OF_DEVICE_MEMORY" to "GPU 메모리 할당 실패가 기록됐습니다. 같은 장면에서 텍스처 품질을 한 단계 낮춰 비교하세요.",
            "MemoryLimiter:AnonSwap" to "Android의 앱 메모리 제한 관련 신호입니다. 실제 종료 원인과 시각을 확인하고 선택적 분석을 줄인 상태에서 비교하세요. 이 문자열만으로 종료 원인을 확정하지 않습니다.",
            "VK_ERROR_OUT_OF_HOST_MEMORY" to "Vulkan이 호스트 메모리를 할당하지 못했습니다. 해당 프로세스 이름과 최초 오류 시각을 확인하세요.",
            "java.lang.OutOfMemoryError" to "Java 런타임이 메모리 할당 실패를 보고했습니다. 예외가 발생한 프로세스와 첫 스택 프레임을 확인하세요.",
            "AAUDIO_ERROR_DISCONNECTED" to "Android 오디오 연결이 끊겼다는 기록입니다. 오디오 출력 장치와 세션 상태를 확인하세요. 운영체제 제한이나 무음의 원인은 이 기록만으로 확정할 수 없습니다.",
            "AUDIOFOCUS_REQUEST_FAILED" to "오디오 포커스 요청이 실패했습니다. 앱이 화면에 표시된 상태에서 사용자가 시작한 재생인지 확인하세요.",
            "the AAudio fallback failed too" to "DirectAudio와 AAudio 대체 출력 모두 실패한 기록입니다. audio.log의 첫 오류와 세션 상태를 확인하세요.",
            "VK_ERROR_DEVICE_LOST" to "Vulkan 장치 연결 손실이 기록됐습니다. 드라이버 버전과 최초 오류 시각을 확인하세요.",
            "DXGI_ERROR_DEVICE_REMOVED" to "DirectX 장치 손실이 기록됐습니다. DXVK 또는 VKD3D 로그의 첫 오류를 확인하세요."
        )
        val observed = signals.filterTo(mutableListOf()) { log.contains(it.first, ignoreCase = true) }
        lowMemoryExit.find(log)?.let { match ->
            observed.add(match.value to "Android의 메모리 부족 종료 기록입니다. 기록의 프로세스 이름과 시각을 게임 종료 시점과 비교하세요.")
        }
        return observed.joinToString("\n") { (signal, advice) -> "$signal · $advice" }
            .ifBlank { "알려진 오류 신호가 없습니다. 검은 화면의 원인은 이 로그만으로 확정하기 어렵습니다." }
    }

    private const val UNREAL = "/Script/Engine.GameUserSettings"

    private val numericSetting = Regex(
        """(?<![a-z0-9.+-])([+-]?[0-9]+(?:\.[0-9]+)?)(?:[ \t]*[x×][ \t]*([+-]?[0-9]+)|[ \t]*(fps|프레임|p))?(?![a-z0-9.])""",
        RegexOption.IGNORE_CASE
    )

    private fun requestedSetting(command: String): Int {
        val settings = mutableSetOf<Int>()
        for (match in numericSetting.findAll(command)) {
            val (number, height, unit) = match.destructured
            val target = when {
                height.isNotEmpty() -> when (number to height) {
                    "1280" to "720" -> 720
                    "1600" to "900" -> 900
                    else -> null
                }
                unit.equals("p", ignoreCase = true) -> number.toIntOrNull()?.takeIf { it == 720 || it == 900 }
                unit.isNotEmpty() -> 30.takeIf { number == "30" }
                else -> number.toIntOrNull()?.takeIf { it == 30 || it == 720 || it == 900 }
            }
            require(target != null) { "지원하는 설정은 720p, 900p 또는 30 FPS입니다." }
            settings.add(target)
        }
        if ("배터리" in command) settings.add(30)
        if ("균형" in command && settings.none { it == 720 || it == 900 }) settings.add(900)
        require(settings.size <= 1) { "비교할 해상도 또는 프레임 제한을 한 가지씩 선택하세요." }
        return settings.singleOrNull() ?: 720
    }

    fun optimize(original: String, command: String = ""): GameConfigPreview.Preview {
        val unreal = original.removePrefix("\uFEFF").lineSequence().any { GameConfigPreview.sectionName(it) == UNREAL }
        val target = requestedSetting(command)
        if (target == 30) {
            require(unreal) { "이 파일에서 지원하는 프레임 제한 설정을 찾지 못했습니다." }
            val plan = GameConfigPreview.preview(original, UNREAL, mapOf("FrameRateLimit" to "30.000000"))
            val value = plan.changes.singleOrNull()?.before?.toDoubleOrNull() ?: if (plan.changes.isEmpty()) 30.0 else Double.NaN
            require(value == 0.0 || value in 30.0..1000.0) { "현재 프레임 제한을 높이거나 해석할 수 없는 값은 변경하지 않습니다." }
            return plan
        }
        val height = target
        val width = height * 16 / 9
        val plan: GameConfigPreview.Preview
        val w: Int?
        val h: Int?
        if (unreal) {
            plan = GameConfigPreview.preview(original, UNREAL, mapOf("ResolutionSizeX" to width.toString(), "ResolutionSizeY" to height.toString()))
            fun previous(key: String, same: Int) =
                plan.changes.firstOrNull { it.key == key }?.let { it.before.toIntOrNull() ?: -1 } ?: same
            w = previous("ResolutionSizeX", width)
            h = previous("ResolutionSizeY", height)
        } else {
            plan = GameConfigPreview.preview(original, "Render", mapOf("Resolution" to "${width}x$height"))
            val previous = plan.changes.singleOrNull()?.before ?: return plan
            val size = Regex("([0-9]{2,5})x([0-9]{2,5})").matchEntire(previous)
            w = size?.groupValues?.get(1)?.toInt()
            h = size?.groupValues?.get(2)?.toInt()
        }
        require(w != null && h != null && w >= width && h >= height && w.toLong() * 9 == h.toLong() * 16) {
            "현재 해상도와 화면비에는 이 제안을 적용할 수 없습니다."
        }
        return plan
    }
}
