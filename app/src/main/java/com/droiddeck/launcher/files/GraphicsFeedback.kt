package com.droiddeck.launcher.files

import java.util.Locale

/** One opt-in window, two independent runs. No files, session identifiers or counters
 * are written to disk. The scan includes original file digests, prefix and RUN settings. */
internal class GraphicsFeedback(private val now: () -> Long = System::nanoTime) {
    companion object {
        val local = GraphicsFeedback()
        private const val SECOND = 1_000_000_000L
        private const val RESOURCE_INTERVAL = 5 * SECOND
    }

    data class Output(val engine: String, val width: Int, val height: Int, val milliHz: Int,
                      val sessionSize: Pair<Int,Int>, val upscale: Float, val direct: Boolean)
    data class Frame(val session: String, val game: String, val pid: Int, val cap: Int,
                     val output: Output, val count: Long, val time: Long)
    data class Resources(val freeMiB: Long?, val thermal: Int?)
    private data class Profile(val key: GraphicsTarget, val snapshot: GraphicsSnapshot)
    private data class Run(val session: String, val output: Output, val fps: Double,
                           val samples: List<Resources>) {
        private val begin = samples.first()
        private val end = samples.last()
        private val free = samples.mapNotNull { it.freeMiB }
        private val thermal = samples.mapNotNull { it.thermal }
        private fun freeRange() = if (free.size == samples.size) "${free.minOrNull()}–${free.maxOrNull()}" else "미확인"
        private fun thermalRange() = if (thermal.size == samples.size) "${thermal.minOrNull()}–${thermal.maxOrNull()}" else "미확인"
        fun label() = String.format(Locale.ROOT, "%.1f FPS", fps) +
            " · 여유 RAM ${begin.freeMiB ?: "미확인"}→${end.freeMiB ?: "미확인"} MiB · 발열 단계 ${begin.thermal ?: "미확인"}→${end.thermal ?: "미확인"}" +
            " · ${samples.size}개 표본 범위 RAM ${freeRange()} MiB / 발열 ${thermalRange()}"
        // Endpoint equality does not establish that RAM/thermal conditions stayed
        // comparable during the frame window. Check every observed sample.
        fun stable(): Boolean = samples.size >= 2 && thermal.size == samples.size &&
            thermal.distinct().size == 1 && free.size == samples.size &&
            requireNotNull(free.maxOrNull()) - requireNotNull(free.minOrNull()) <= 512
        fun comparable(other: Run): Boolean = stable() && other.stable() && output == other.output &&
            begin.thermal == other.begin.thermal &&
            (free + other.free).let { requireNotNull(it.maxOrNull()) - requireNotNull(it.minOrNull()) <= 512 }
    }
    data class View(val text: String, val canArm: Boolean = false, val pending: Boolean = false,
                    val confirm: Boolean = false)

    private var profile: Profile? = null
    private var armedAt = 0L
    private var first: Frame? = null
    private var start: Frame? = null
    private val resourceSamples = mutableListOf<Resources>()
    private var lastResourceAt = 0L
    private var last: Frame? = null
    private var candidate: Run? = null
    private var verified = false
    private var rejected = false
    private val runs = mutableListOf<Run>()
    @Volatile var collecting = false
        private set

    private fun eligible(key: GraphicsTarget, scan: GraphicsSnapshot): Boolean {
        val e = scan.evidence
        val r = scan.report
        return scan.resolution.status != GraphicsInventory.PrefixStatus.AMBIGUOUS && scan.backup != null &&
            GraphicsRunEvidence.scope(key.gameId) != null && e.direct != null && e.cap != null &&
            listOf(e.gpu,e.driver,e.mode,e.android,e.linux,e.resolution,e.globalResolution)
                .none { it.isBlank() || it == "미확인" } &&
            !r.partial && r.unreadable == 0 && r.fields.isNotEmpty() && r.fields.all { it.digest.isNotBlank() }
    }

    @Synchronized fun arm(key: GraphicsTarget, scan: GraphicsSnapshot) {
        if (!eligible(key,scan) || collecting || candidate != null) return
        val next = Profile(key,scan)
        if (profile != next) runs.clear()
        profile = next
        armedAt = now()
        rejected = false
        collecting = true
    }

    private fun reset() {
        collecting = false
        first = null
        start = null
        resourceSamples.clear()
        lastResourceAt = 0L
        last = null
        candidate = null
        verified = false
    }

    @Synchronized fun discard(key: GraphicsTarget) {
        if (profile?.key == key) reset()
    }

    private fun reject() {
        reset()
        rejected = true
    }

    // Called only from the polling HUD. Never invoke inference or scan the filesystem here.
    @Synchronized fun observe(frame: Frame?, resources: () -> Resources) {
        if (!collecting) return
        val p = profile ?: return
        val clock = now()
        if (clock - armedAt !in 0..1800 * SECOND) return reject()
        val prev = last
        if (frame == null || frame.game != p.key.gameId || frame.session.isBlank() ||
            frame.pid <= 0 || frame.cap != p.snapshot.evidence.cap || frame.output.engine.isBlank() ||
            frame.output.engine == "GAMESCOPE" || !frame.output.upscale.isFinite() ||
            frame.output.sessionSize.first <= 0 || frame.output.sessionSize.second <= 0 ||
            frame.output.width <= 0 || frame.output.height <= 0 || frame.output.milliHz <= 0 ||
            frame.count <= 0 || frame.time < armedAt || clock - frame.time !in 0..SECOND / 2) {
            if (prev != null) reject()
            return
        }
        if (prev == null) {
            first = frame
            last = frame
            return
        }
        val dt = frame.time - prev.time
        val delta = frame.count - prev.count
        if (prev.session != frame.session || prev.pid != frame.pid || prev.output != frame.output ||
            dt !in 0..SECOND / 2 || delta < 0 || (dt == 0L) != (delta == 0L) || delta >= 1024) return reject()
        last = frame
        val baseline = start
        if (baseline == null) {
            if (frame.time - requireNotNull(first).time >= 10 * SECOND) {
                start = frame
                resourceSamples.add(resources())
                lastResourceAt = frame.time
            }
            return
        }
        val elapsed = frame.time - baseline.time
        if (elapsed < 30 * SECOND) {
            if (frame.time - lastResourceAt >= RESOURCE_INTERVAL) {
                resourceSamples.add(resources())
                lastResourceAt = frame.time
            }
            return
        }
        val fps = (frame.count - baseline.count) * 1e9 / elapsed
        if (fps !in 1.0..1000.0 || runs.any { it.session == frame.session }) return reject()
        resourceSamples.add(resources())
        candidate = Run(frame.session,frame.output,fps,resourceSamples.toList())
        collecting = false
    }

    /** Only a new post-run inventory can release the result for user confirmation. */
    @Synchronized fun recheck(key: GraphicsTarget, scan: GraphicsSnapshot) {
        if (profile?.key != key) return
        if (profile != Profile(key,scan)) {
            reject()
            runs.clear()
            profile = null
        } else if (candidate != null) verified = true
        else if (collecting) reject()
    }

    @Synchronized fun confirm(key: GraphicsTarget, scan: GraphicsSnapshot) {
        val run = candidate ?: return
        if (now() - armedAt > 1800 * SECOND) return reject()
        if (!verified || profile != Profile(key,scan)) return
        val old = runs.lastOrNull()
        if (old != null && !old.comparable(run)) runs.clear()
        runs.add(run)
        if (runs.size > 2) runs.removeAt(0)
        reset()
    }

    @Synchronized fun view(key: GraphicsTarget, scan: GraphicsSnapshot): View {
        if ((collecting || candidate != null) && now() - armedAt > 1800 * SECOND) reject()
        if (collecting || candidate != null) {
            if (profile?.key != key) return View("다른 게임의 측정이 대기 중이에요.")
            if (verified && profile == Profile(key,scan))
                return View("Gamescope 30초 실측 · ${requireNotNull(candidate).label()}\n같은 플레이 구간에서 측정한 경우에만 기록하세요. 메뉴나 로딩이 포함됐다면 버리세요.",pending=true,confirm=true)
            return View("측정 대기 · 게임 종료 후 설정 다시 분석을 누르세요. 연속 프레임이나 설정 확인이 부족하면 비교하지 않아요.",pending=true)
        }
        if (!eligible(key,scan)) return View("실측 필요 · 게임 식별자, 설정 파일 또는 실행 환경이 불확실해 비교를 보류했어요.")
        val matched = profile == Profile(key,scan)
        val history = when {
            !matched || runs.isEmpty() -> "실측 필요 · 현재 점수는 목표 적합도 추정이에요."
            runs.size == 1 -> {
                val run = runs.single()
                "Gamescope 30초 실측 · ${run.label()}\n" + if (run.stable())
                    "비슷한 자원 상태와 같은 출력에서 한 번 더 측정하세요."
                else "측정 중 RAM·발열 표본이 크게 달라지거나 미확인이라 비교하지 않아요."
            }
            else -> {
                val out = runs.last().output
                val delta = String.format(Locale.ROOT, "%+.1f FPS", runs.last().fps - runs.first().fps)
                "Gamescope 30초 평균 · 같은 설정과 사용자 확인 구간 · ${out.width}×${out.height}\n" +
                    "이전 ${runs.first().label()}\n최근 ${runs.last().label()}\n" +
                    "실행 간 차이 $delta · 추천 효과나 실제 설정 적용 여부는 알 수 없어요. 추정 점수는 그대로예요."
            }
        }
        return View((if (matched && rejected) "측정 불완전 · 이번 실행 제외\n" else "") + history,canArm=true)
    }
}
