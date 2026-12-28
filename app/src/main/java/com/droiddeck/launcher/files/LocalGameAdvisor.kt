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

    /** Exact known tokens only, not a guess about a game or health of a driver. */
    fun knownLogFindings(log: String): List<String> {
        val signals = listOf(
            "GPU does not meet minimal requirements. Support for DirectX 12 is required." to "DX12 장치 요구 사항 오류입니다. 실제 실행 Proton·VKD3D·드라이버와 기능 수준을 확인하세요. 해상도를 낮춰도 해결된다는 근거는 없습니다.",
            "No available D3D12 adapter found" to "D3D12 장치를 찾지 못했다는 기록입니다. 현재 GPU 성능 부족으로 단정하지 말고 실제 실행 환경을 확인하세요.",
            "D3D FeatureLevel 12.0 is required" to "D3D12 기능 수준 12_0 요구 사항입니다. 기능 수준을 임의로 강제하지 마세요.",
            "VK_ERROR_OUT_OF_DEVICE_MEMORY" to "GPU 메모리 할당 실패가 기록됐습니다. 같은 장면에서 텍스처 품질을 한 단계 낮춰 비교하세요.",
            "reason LOW_MEMORY" to "Android의 메모리 부족 종료 기록입니다. 기록 시각과 게임 종료 시각을 비교하세요.",
            "VK_ERROR_DEVICE_LOST" to "Vulkan 장치 연결 손실이 기록됐습니다. 드라이버 버전과 최초 오류 시각을 확인하세요.",
            "DXGI_ERROR_DEVICE_REMOVED" to "DirectX 장치 손실이 기록됐습니다. DXVK 또는 VKD3D 로그의 첫 오류를 확인하세요."
        )
        val matched = signals.filter { log.contains(it.first, ignoreCase = true) }
        return buildList {
            addAll(matched.map { (signal, advice) -> "$signal · $advice" })
            val dx12 = matched.any { (signal, _) -> signal.contains("D3D12") || signal.contains("DirectX 12") || signal.contains("FeatureLevel") }
            if (dx12 && log.contains("DroidDeck-Bionic", ignoreCase = true)) {
                add("Bionic 이름도 로그에서 발견됐습니다. 실제 실행 Proton을 확인하고, NPU를 끈 상태로 게임별 기존 일반 Proton을 선택해 다른 설정을 유지한 채 비교하세요. Bionic이 원인이라고 확정하지 않습니다.")
            }
            if (log.contains("Reporting feature level 12_0 without Tiled Resources Tier 2.", ignoreCase = true)) {
                add("VKD3D 기능 수준 보정 기록이 있습니다. 실제 게임 실행 또는 NPU 작동 성공을 의미하지는 않습니다.")
            }
        }
    }

    fun diagnose(log: String): String =
        knownLogFindings(log).joinToString("\n").ifBlank {
            "알려진 오류 신호가 없습니다. 검은 화면의 원인은 이 로그만으로 확정하기 어렵습니다."
        }

    private const val UNREAL = "/Script/Engine.GameUserSettings"

    fun optimize(original: String, command: String = ""): GameConfigPreview.Preview {
        val unreal = original.lineSequence().any { it.trim() == "[$UNREAL]" }
        if (command.contains("30") || command.contains("배터리")) {
            require(unreal) { "이 파일에서 지원하는 프레임 제한 설정을 찾지 못했습니다." }
            val plan = GameConfigPreview.preview(original, UNREAL, mapOf("FrameRateLimit" to "30.000000"))
            val value = plan.changes.singleOrNull()?.before?.toDoubleOrNull() ?: if (plan.changes.isEmpty()) 30.0 else Double.NaN
            require(value == 0.0 || value in 30.0..1000.0) { "현재 프레임 제한을 높이거나 해석할 수 없는 값은 변경하지 않습니다." }
            return plan
        }
        val height = if ("900" in command || "균형" in command) 900 else 720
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
