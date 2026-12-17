package com.droiddeck.launcher.files

/** Relative, on-device comparison. A small fixture suite is not a general intelligence benchmark. */
internal object ModelQualityGate {
    data class Measurement(val quality: Int, val peakRss: Long, val elapsedMs: Long) {
        init {
            require(quality in 0..3 && peakRss in 1 until OfflineAi.RAM_BUDGET_BYTES && elapsedMs > 0)
        }
    }
    data class Decision(val accepted: Boolean, val reason: String)
    fun compare(current: Measurement, candidate: Measurement): Decision {
        if (candidate.quality != 3) return Decision(false, "필수 추가 품질 시험 미통과")
        if (candidate.quality < current.quality) return Decision(false, "기존 모델보다 품질 하락")
        // Avoid automatically trading away excessive memory or speed for one fixture improvement.
        if (candidate.peakRss > current.peakRss * 115 / 100 ||
            candidate.elapsedMs > current.elapsedMs * 120 / 100)
            return Decision(false, "기존 모델 대비 메모리 또는 응답시간 악화")
        val better = candidate.quality > current.quality ||
            candidate.peakRss <= current.peakRss * 90 / 100 ||
            candidate.elapsedMs <= current.elapsedMs * 85 / 100
        return if (better) Decision(true, "품질·메모리·속도 비교 통과")
        else Decision(false, "측정 가능한 개선 부족 · 기존 모델 유지")
    }
    fun toolMatches(raw: String, id: Int): Boolean =
        runCatching { GameAgent.parse(raw, 2) == GameAgent.Call("read_text", id) }.getOrDefault(false)
}
