package com.droiddeck.launcher.files

internal enum class GraphicsGoal(val title: String) {
    PERFORMANCE("성능 우선"), BALANCED("균형"), QUALITY("화질 우선");

    companion object {
        fun suggestion(lowRam: Boolean, shortEdge: Int, available: Set<GraphicsGoal>): String? {
            val (goal, reason) = when {
                lowRam -> PERFORMANCE to "Android 저메모리 기기"
                shortEdge in 1..720 -> PERFORMANCE to "화면 짧은 변 ${shortEdge}px"
                shortEdge >= 1080 -> QUALITY to "화면 짧은 변 ${shortEdge}px · 선명도 중심"
                else -> BALANCED to "화질과 부하 절충"
            }
            return if (goal in available) "추천 · ${goal.title} ($reason) · FPS 미측정" else null
        }
    }
}
