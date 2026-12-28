package com.droiddeck.launcher.files

import android.content.Context
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** Conservative local profile ranking. The numbers are relative target fit, not
 * measurements of frame rate or an independently calibrated performance model. */
internal object GraphicsProfileScoring {
    data class Device(val freeMiB: Long?, val totalMiB: Long?, val cores: Int,
                      val shortEdge: Int, val thermal: Int?) {
        // Android PowerManager reports a status, not temperature. MODERATE already means
        // mitigation may be active; avoid raising GPU cost even when available RAM is ample.
        val thermalPressure: Boolean get() = (thermal ?: 0) >= 2
        val constrained: Boolean
            get() = freeMiB == null || totalMiB == null || freeMiB < 3072 ||
                totalMiB < 6144 || cores < 5 || thermalPressure
    }
    data class Evaluation(val field: GraphicsInventory.Field, val choice: String,
                          val currentScore: Int?, val proposedScore: Int?, val reason: String)
    data class Plan(val evaluations: List<Evaluation>, val changes: List<GraphicsInventory.Recommendation>,
                    val balancedTargets: Map<Int,Double> = emptyMap(),
                    val refinementBounds: Map<Int,List<String>> = emptyMap())
    fun observations(context: Context): Device {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(info)
        val display = context.resources.displayMetrics
        val thermal = if (android.os.Build.VERSION.SDK_INT >= 29) runCatching {
            context.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus
        }.getOrNull() else null
        return Device(info.availMem.takeIf { it > 0 }?.div(1048576),
            info.totalMem.takeIf { it > 0 }?.div(1048576), Runtime.getRuntime().availableProcessors(),
            minOf(display.widthPixels,display.heightPixels), thermal)
    }

    private fun key(field: GraphicsInventory.Field) = field.key.substringAfterLast('/').substringAfterLast('.')
        .lowercase(java.util.Locale.ROOT).filter(Char::isLetterOrDigit)
    private fun enabled(value: String) = when (value.lowercase(java.util.Locale.ROOT)) {
        "true","on","yes","1" -> 1.0
        "false","off","no","0" -> 0.0
        else -> null
    }
    private fun height(value: String) = value.substringAfterLast('x').toDoubleOrNull()
    private fun fit(value: Double, target: Double, range: Double) =
        (100 - 100 * abs(value-target) / range).coerceIn(0.0,100.0).toInt()

    private data class QualityFit(val target: Double,val reason: String)

    // These are relative preferences on already verified quality axes, not
    // hardware benchmarks. Protect visible detail before spending resources on
    // expensive secondary effects. GPU/driver and FPS are not inferred from a name.
    private fun qualityFit(field: GraphicsInventory.Field, goal: GraphicsGoal,
                           device: Device, baseline: Double): QualityFit {
        val memoryTight = device.freeMiB == null || device.totalMiB == null ||
            device.freeMiB < 2048 || device.totalMiB < 6144
        val hot = (device.thermal ?: 0) >= 3
        // Preserve visual clarity on moderate thermal pressure; spend less on secondary effects.
        val heatReason = if (device.thermalPressure) "발열 상태를 고려한 " else ""
        return when (key(field)) {
            "texturequality","texturedetail" -> QualityFit(
                if (memoryTight) 1.0 else if (goal == GraphicsGoal.QUALITY && !device.constrained) 3.0 else 2.0,
                if (memoryTight) "여유 메모리 부족을 고려한 텍스처 부담 감소 예상"
                else "텍스처 선명도를 우선 보존하는 절충 예상")
            "antialiasingquality" -> QualityFit(
                if (goal == GraphicsGoal.QUALITY && !device.constrained) 3.0
                else if (goal == GraphicsGoal.PERFORMANCE && (memoryTight || hot)) 1.0 else 2.0,
                "계단 현상 완화와 렌더 부하 절충 예상")
            "shadowquality","shadowdetail" -> QualityFit(
                if (goal == GraphicsGoal.PERFORMANCE) 1.0 else baseline,
                heatReason + "그림자 연산 부담 우선 감소 및 거리 표현 절충 예상")
            "reflectionquality","globalilluminationquality" -> QualityFit(
                if (goal == GraphicsGoal.PERFORMANCE) if (device.constrained) 0.0 else 1.0 else baseline,
                heatReason + "반사·간접광 렌더 비용 우선 조절 예상")
            "foliagequality","landscapequality","viewdistancequality" -> QualityFit(
                if (goal == GraphicsGoal.PERFORMANCE && device.constrained) 1.0 else baseline,
                heatReason + "식생·거리 표현의 장면 복잡도와 부하 절충 예상")
            "effectsquality","postprocessquality","shadingquality" -> QualityFit(
                if (goal == GraphicsGoal.PERFORMANCE) 1.0 else baseline,
                heatReason + "효과와 후처리 비용 우선 조절 예상")
            else -> QualityFit(baseline,"품질 단계와 기기 자원 부담 절충 예상")
        }
    }

    fun plan(originals: List<GraphicsInventory.Field>, goal: GraphicsGoal, device: Device): Plan {
        require(originals.map { it.id }.distinct().size == originals.size)
        val evaluations = linkedMapOf<Int,Evaluation>()
        val qualityTarget = when (goal) {
            GraphicsGoal.PERFORMANCE -> if (device.constrained) 1.0 else 2.0
            GraphicsGoal.BALANCED -> if (device.constrained) 1.0 else 2.0
            GraphicsGoal.QUALITY -> if (device.constrained) 2.0 else 3.0
        }
        val resolutionTarget = when (goal) {
            GraphicsGoal.PERFORMANCE -> if (device.shortEdge in 1..540) 540.0 else 720.0
            GraphicsGoal.BALANCED -> if (device.constrained || device.shortEdge < 900) 720.0 else 900.0
            GraphicsGoal.QUALITY -> if (device.constrained || device.shortEdge < 900) 720.0
                else if (device.shortEdge < 1080) 900.0 else 1080.0
        }
        val pixelReason = if (device.thermalPressure) "발열 상태를 고려한 출력 픽셀 부하 조절 예상"
            else "출력 픽셀 부하와 선명도 절충 예상"
        // The generic AI-only choices use a neutral midpoint. The local profile
        // must instead use its own per-axis targets, otherwise a current 720p
        // or quality level 2 is falsely treated as already optimal in balance.
        val balancedTargets = if (goal == GraphicsGoal.BALANCED) originals.mapNotNull { f ->
            val target = when (f.kind) {
                "quality" -> qualityFit(f,goal,device,qualityTarget).target
                "height","resolution_pair","runtime_resolution" -> resolutionTarget
                else -> null
            }
            target?.let { f.id to it }
        }.toMap() else emptyMap()
        val directed = GraphicsInventory.choicesForGoal(originals,goal,balancedTargets)
        fun hold(f: GraphicsInventory.Field, reason: String) {
            evaluations[f.id] = Evaluation(f,f.current,null,null,reason)
        }
        fun rank(f: GraphicsInventory.Field, target: Double, range: Double, reason: String,
                 value: (String)->Double?) {
            val current = value(f.current)
            if (current == null) { hold(f,"값의 의미를 확인하지 못해 유지"); return }
            val before = fit(current,target,range)
            val best = (listOf(f.current)+f.choices).distinct().mapNotNull { candidate ->
                value(candidate)?.let { candidate to fit(it,target,range) }
            }.maxByOrNull { it.second } ?: (f.current to before)
            evaluations[f.id] = Evaluation(f,best.first,before,best.second,
                if (best.first == f.current) "목표에 맞는 현재값 유지" else reason)
        }
        // Pair both axes or leave both unchanged. Do not score X and Y independently.
        for ((_, pair) in directed.filter { it.kind in setOf("width","height") }.groupBy { it.scope to it.file }) {
            val w = pair.singleOrNull { it.kind == "width" }
            val h = pair.singleOrNull { it.kind == "height" }
            if (w == null || h == null || pair.size != 2) {
                pair.forEach { hold(it,"해상도 쌍을 확인하지 못해 유지") }
                continue
            }
            rank(h,resolutionTarget,1080.0,pixelReason,String::toDoubleOrNull)
            val selected = evaluations.getValue(h.id)
            if (selected.choice == h.current) {
                hold(w,"해상도 쌍 유지")
            } else {
                val target = GraphicsInventory.splitResolutionWidth(w,h,selected.choice.toInt())
                if (target != null && target.toString() in w.choices) {
                    evaluations[w.id] = Evaluation(w,target.toString(),selected.currentScore,
                        selected.proposedScore,"세로 해상도와 함께 조절")
                } else {
                    hold(w,"같은 화면 비율의 허용값을 확인하지 못해 유지")
                    hold(h,"같은 화면 비율의 허용값을 확인하지 못해 유지")
                }
            }
        }
        directed.filter { it.kind == "resolution_pair" }.forEach {
            rank(it,resolutionTarget,1080.0,pixelReason,::height)
        }
        val gameResolutionChanged = evaluations.values.any { it.choice != it.field.current }
        // Runtime height represents a fixed 16:9 render size. Height alone
        // cannot establish agreement with a 16:10, 4:3 or incomplete game pair.
        val selectedSizes = mutableListOf<Pair<Int,Int>>()
        var incompleteResolution = false
        for ((_, pair) in directed.filter { it.kind in setOf("width","height") }.groupBy { it.scope to it.file }) {
            val w = pair.singleOrNull { it.kind == "width" }
            val h = pair.singleOrNull { it.kind == "height" }
            val width = w?.let { evaluations[it.id]?.choice?.toIntOrNull() }
            val height = h?.let { evaluations[it.id]?.choice?.toIntOrNull() }
            if (pair.size != 2 || w == null || h == null || width == null || height == null ||
                GraphicsInventory.splitResolutionWidth(w,h,height) != width)
                incompleteResolution = true
            else selectedSizes += width to height
        }
        for (field in directed.filter { it.kind == "resolution_pair" }) {
            val parts = evaluations[field.id]?.choice?.split('x').orEmpty()
            val width = parts.getOrNull(0)?.toIntOrNull()
            val height = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size != 2 || width == null || height == null || width <= 0 || height <= 0)
                incompleteResolution = true
            else selectedSizes += width to height
        }
        val runtimeHeight = selectedSizes.distinct().singleOrNull()?.takeIf {
            !incompleteResolution && it.first * 9 == it.second * 16
        }?.second
        for (f in directed) {
            if (f.id in evaluations) continue
            val k = key(f)
            when (f.kind) {
                "quality" -> {
                    // An overall preset may reset individual quality values
                    // when the game loads it. Do not propose both in one file.
                    if (GraphicsInventory.overlapsIndividualQuality(f,directed))
                        hold(f,"전체 프리셋이 개별 품질 설정을 덮을 수 있어 유지")
                    else {
                        val preference = qualityFit(f,goal,device,qualityTarget)
                        rank(f,preference.target,5.0,preference.reason,String::toDoubleOrNull)
                    }
                }
                "toggle" -> {
                    val upscaler = k.contains("fsr") || k.contains("dlss") || k.contains("xess")
                    val sync = k.contains("vsync") || k=="verticalsync"
                    if (upscaler || sync) hold(f,"실제 렌더러 또는 화면 동기화 호환성을 확인하지 못해 유지")
                    else {
                        val target = when {
                            GraphicsInventory.isHeavyEffect(f.key) && goal != GraphicsGoal.QUALITY -> 0.0
                            GraphicsInventory.isHeavyEffect(f.key) -> enabled(f.current)
                            goal == GraphicsGoal.PERFORMANCE -> 0.0
                            goal == GraphicsGoal.QUALITY && !device.constrained -> 1.0
                            else -> enabled(f.current)
                        }
                        if (target == null) hold(f,"효과 지원 여부 미확인")
                        else rank(f,target,1.0,"효과 비용과 화질 절충 예상",::enabled)
                    }
                }
                "scale" -> if (gameResolutionChanged) hold(f,"해상도와 렌더 배율의 중복 감소를 방지해 유지")
                    else rank(f,if (f.current.toDoubleOrNull()?.let { it>2 }==true)
                        when(goal){ GraphicsGoal.PERFORMANCE -> 75.0; GraphicsGoal.BALANCED -> 85.0; GraphicsGoal.QUALITY -> if(device.constrained)85.0 else 100.0 }
                        else when(goal){ GraphicsGoal.PERFORMANCE -> 0.75; GraphicsGoal.BALANCED -> 0.85; GraphicsGoal.QUALITY -> if(device.constrained)0.85 else 1.0 },
                        if(f.current.toDoubleOrNull()?.let {it>2}==true)100.0 else 1.0,
                        "렌더 배율의 픽셀 부하와 선명도 절충 예상",String::toDoubleOrNull)
                "runtime_resolution" -> {
                    if (runtimeHeight != null && runtimeHeight.toString() in f.choices)
                        rank(f,runtimeHeight.toDouble(),1080.0,"게임 내부 해상도와 실행 해상도 일치",String::toDoubleOrNull)
                    else hold(f,"완전한 동일 화면비·해상도의 실행값을 확인하지 못해 유지")
                }
                // A frame cap is not a rendering-cost measurement. Avoid forcing
                // an unrelated cap without measured performance or explicit choice.
                "fps","runtime_fps_limit" -> hold(f,"실행 간 차이로 적정 상한을 판단할 수 없어 유지")
                "observed_detail" -> hold(f,"실제 설정값은 확인했지만 허용 범위 및 실행 효과 미검증 · 자동 변경 보류")
                else -> hold(f,"지원 범위 또는 의미가 확인되지 않아 유지")
            }
        }
        val evaluated = originals.map { original -> evaluations.getValue(original.id).copy(field=original) }
        val selected = evaluated.filter { it.choice != it.field.current }
        val raw = JSONObject().put("changes",JSONArray().apply {
            selected.forEach { e -> put(JSONObject().put("id",e.field.id).put("value",e.choice).put("reason",e.reason)) }
        }).toString()
        val changes = GraphicsInventory.parseProposal(raw,directed,strictChoices=true,combined=true)
            .map { c -> c.copy(field=originals.single { it.id==c.field.id }) }
        // The model sees bounded choices, not a license to sacrifice the visual
        // clarity preserved by the local score or increase cost during resource pressure.
        // All observed fields still have their original local evaluation.
        val refinementBounds = evaluated.mapNotNull { row ->
            if (row.choice == row.field.current || row.field.kind != "quality") return@mapNotNull null
            val target = row.choice.toDoubleOrNull() ?: return@mapNotNull null
            val clarity = key(row.field) in setOf("texturequality","texturedetail","antialiasingquality")
            if (!clarity && !device.constrained) return@mapNotNull null
            val choices = directed.single { it.id == row.field.id }.choices.filter { candidate ->
                val value = candidate.toDoubleOrNull() ?: return@filter false
                (!clarity || value >= target) && (!device.constrained || value <= target)
            }
            row.field.id to choices
        }.toMap()
        return Plan(evaluated,changes,balancedTargets,refinementBounds)
    }
    /** Only let the model refine independently ranked, verified choices. Coupled
     * resolution/scale/FPS and renderer switches remain in the validated local plan.
     * An omitted AI row is not a new setting or proof that a value was evaluated. */
    fun refinementFields(plan: Plan, originals: List<GraphicsInventory.Field>, goal: GraphicsGoal): List<GraphicsInventory.Field> {
        val directed = GraphicsInventory.choicesForGoal(originals,goal,plan.balancedTargets).associateBy { it.id }
        return plan.evaluations.filter { row ->
            row.choice != row.field.current && row.currentScore != null &&
                row.field.kind in setOf("quality","toggle")
        }.map { row ->
            val field = directed.getValue(row.field.id)
            plan.refinementBounds[field.id]?.let { field.copy(choices=it) } ?: field
        }.filter { it.choices.isNotEmpty() }
    }

    fun refine(plan: Plan, originals: List<GraphicsInventory.Field>, goal: GraphicsGoal,
               offered: List<GraphicsInventory.Field>, raw: String): Plan {
        val allowed = refinementFields(plan,originals,goal)
        require(offered.all { it in allowed } && offered.map { it.id }.distinct().size == offered.size)
        val changes = GraphicsInventory.parseProposal(raw,offered,strictChoices=true)
        // Repeating the exact already-scored choice is not new AI evidence.
        val selected = plan.evaluations.associate { it.field.id to it.choice }
        val byId = changes.filter { it.proposed != selected[it.field.id] }.associateBy { it.field.id }
        val evaluations = plan.evaluations.map { row ->
            val override = byId[row.field.id] ?: return@map row
            row.copy(choice=override.proposed,currentScore=null,proposedScore=null,
                reason="AI 보완 · " + override.displayReason())
        }
        // Revalidate the entire combined write plan including coupled resolution
        // axes. Keep the reason length from the original safe proposal for writes.
        val directed = GraphicsInventory.choicesForGoal(originals,goal,plan.balancedTargets)
        val merged = JSONObject().put("changes",JSONArray().apply {
            evaluations.filter { it.choice != it.field.current }.forEach { row ->
                val reason = byId[row.field.id]?.reason ?: row.reason
                put(JSONObject().put("id",row.field.id).put("value",row.choice).put("reason",reason))
            }
        }).toString()
        val validated = GraphicsInventory.parseProposal(merged,directed,strictChoices=true,combined=true)
            .map { change -> change.copy(field=originals.single { it.id==change.field.id }) }
        return Plan(evaluations,validated,plan.balancedTargets,plan.refinementBounds)
    }

}
