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

    private val lowMemoryExit = Regex(
        """\breason[ \t]+LOW_MEMORY\b|^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}[ \t]+\S+[ \t]+LOW_MEMORY[ \t]+status=-?\d+\b""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    fun diagnose(log: String): String {
        val signals = listOf(
            "VK_ERROR_OUT_OF_DEVICE_MEMORY" to "GPU 메모리 할당 실패가 기록됐습니다. 같은 장면에서 텍스처 품질을 한 단계 낮춰 비교하세요.",
            "MemoryLimiter:AnonSwap" to "Android의 앱 메모리 제한 관련 신호입니다. 실제 종료 원인과 시각을 확인하고 선택적 분석을 줄인 상태에서 비교하세요. 이 문자열만으로 종료 원인을 확정하지 않습니다.",
            "LOW_MEMORY" to "Android의 메모리 부족 종료 기록입니다. 기록 시각과 게임 종료 시각을 비교하세요.",
            "AAUDIO_ERROR_DISCONNECTED" to "Android 오디오 연결이 끊겼다는 기록입니다. 오디오 출력 장치와 세션 상태를 확인하세요. 운영체제 제한이나 무음의 원인은 이 기록만으로 확정할 수 없습니다.",
            "AUDIOFOCUS_REQUEST_FAILED" to "오디오 포커스 요청이 실패했습니다. 앱이 화면에 표시된 상태에서 사용자가 시작한 재생인지 확인하세요.",
            "the AAudio fallback failed too" to "DirectAudio와 AAudio 대체 출력 모두 실패한 기록입니다. audio.log의 첫 오류와 세션 상태를 확인하세요.",
            "VK_ERROR_DEVICE_LOST" to "Vulkan 장치 연결 손실이 기록됐습니다. 드라이버 버전과 최초 오류 시각을 확인하세요.",
            "DXGI_ERROR_DEVICE_REMOVED" to "DirectX 장치 손실이 기록됐습니다. DXVK 또는 VKD3D 로그의 첫 오류를 확인하세요."
        )
        return signals.filter { (signal, _) ->
            if (signal == "LOW_MEMORY") lowMemoryExit.containsMatchIn(log)
            else log.contains(signal, ignoreCase = true)
        }
            .joinToString("\n") { (signal, advice) -> "$signal · $advice" }
            .ifBlank { "알려진 오류 신호가 없습니다. 검은 화면의 원인은 이 로그만으로 확정하기 어렵습니다." }
    }

    private const val UNREAL = "/Script/Engine.GameUserSettings"

    private enum class Preset { HD, BALANCED, BATTERY }

    private val numericTarget = Regex(
        """(?<![a-z0-9.+−-])([0-9]+(?:\.[0-9]+)?)(?:\s*[x×]\s*([0-9]+))?\s*(fps|프레임|p|픽셀)?(?![a-z0-9]|\.[0-9])""",
        RegexOption.IGNORE_CASE
    )

    // A time duration or a relative bound is not an exact supported setting target.
    private val durationTarget = Regex(
        """[0-9]+(?:\.[0-9]+)?\s*(?:밀리초|초(?!과)|분|시간|ms\b|sec(?:ond)?s?\b|min(?:ute)?s?\b|hours?\b)""",
        RegexOption.IGNORE_CASE
    )
    private val relativeTarget = Regex("""이상|이하|초과|미만|부터|까지|말고|제외|하지\s*마|[~～]""")

    private fun preset(command: String): Preset {
        require(!durationTarget.containsMatchIn(command) && !relativeTarget.containsMatchIn(command)) {
            "시간, 범위 또는 제외 조건 대신 정확한 설정 목표 하나를 요청하세요."
        }
        val choices = mutableSetOf<Preset>()
        val remainder = numericTarget.replace(command) { match ->
            val (number, height, unit) = match.destructured
            val choice = when {
                height.isNotEmpty() && unit.isEmpty() -> when (number to height) {
                    "1280" to "720" -> Preset.HD
                    "1600" to "900" -> Preset.BALANCED
                    else -> null
                }
                height.isNotEmpty() -> null
                number == "30" && unit.lowercase() in setOf("", "fps", "프레임") -> Preset.BATTERY
                unit.lowercase() in setOf("", "p", "픽셀") && number == "720" -> Preset.HD
                unit.lowercase() in setOf("", "p", "픽셀") && number == "900" -> Preset.BALANCED
                else -> null
            }
            choices += requireNotNull(choice) { "지원하는 목표는 720p, 900p, 30 FPS입니다." }
            " "
        }
        require(remainder.none { it.isDigit() }) { "요청한 설정값을 확인하세요." }
        if (Regex("fps|프레임", RegexOption.IGNORE_CASE).containsMatchIn(remainder)) {
            require(choices == setOf(Preset.BATTERY) || (choices.isEmpty() && "배터리" in remainder)) {
                "프레임 제한은 30 FPS만 지원합니다."
            }
        }
        require("해상도" !in remainder || Preset.BATTERY !in choices && "배터리" !in remainder) {
            "해상도와 프레임 제한을 따로 요청하세요."
        }
        if ("균형" in remainder) choices += Preset.BALANCED
        if ("배터리" in remainder) choices += Preset.BATTERY
        require(choices.size <= 1) { "비교할 설정 목표를 한 번에 하나씩 선택하세요." }
        return choices.singleOrNull() ?: Preset.HD
    }

    fun optimize(original: String, command: String = ""): GameConfigPreview.Preview {
        val unreal = original.removePrefix("\uFEFF").lineSequence().any { GameConfigPreview.sectionName(it) == UNREAL }
        val requested = preset(command)
        if (requested == Preset.BATTERY) {
            require(unreal) { "이 파일에서 지원하는 프레임 제한 설정을 찾지 못했습니다." }
            val plan = GameConfigPreview.preview(original, UNREAL, mapOf("FrameRateLimit" to "30.000000"))
            val value = plan.changes.singleOrNull()?.before?.toDoubleOrNull() ?: if (plan.changes.isEmpty()) 30.0 else Double.NaN
            require(value == 0.0 || value in 30.0..1000.0) { "현재 프레임 제한을 높이거나 해석할 수 없는 값은 변경하지 않습니다." }
            return plan
        }
        val height = if (requested == Preset.BALANCED) 900 else 720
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
