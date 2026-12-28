package com.droiddeck.launcher.files

/** Only closed stage codes and measured counters may cross into the in-memory history. */
internal enum class WorkStage(val label: String, val unit: String = "") {
    QUEUED("작업 시작 요청"), READ("게임 설정 읽기"), FILES("설정 파일 확인", "개"),
    RUNTIME("실행 환경 탐색"), PREPARE("AI 모델 준비"), LOAD("모델 로드", "%"),
    INPUT("입력 처리"), CONTEXT("추론 환경 준비"), PROMPT("프롬프트 평가", "토큰"),
    GENERATE("출력 생성", "토큰"), VALIDATE("추천값 검증"), REVIEW("적용 승인 대기"),
    SCAN("번역할 파일 찾기"), SELECT_SOURCE("한글 패치 원문 선택 중"), DRAFT("검토 가능한 초안", "건"),
    DOWNLOAD("모델 다운로드", "%"), INTEGRITY("저장된 모델 무결성 확인", "%"), TEST("기기 검증 준비"),
    NAME("검증 1/3 · 이름 변수 번역"), COUNT("검증 2/3 · 숫자 변수 번역"), EDIT("검증 3/3 · 설정 변경 시험"),
    SAVE("검증 결과 저장"),
    UNITY_CHECK("번역 도구 상태 확인"), UNITY_ZIP("공식 번역 도구 다운로드", "%"),
    UNITY_LOADER("공식 로더 다운로드", "%"), UNITY_WRITE("승인한 변경 저장 및 검증"),
    INVENTORY("게임 파일 탐색"), MOD_PLAN("모드 변경안 생성"), ANSWER("대화 답변 검증"), STOPPING("중단 요청"), CANCELLED("중단됨"), FAILED("실패"), DONE("완료"), ENDED("작업 종료")
}

internal data class WorkLog(val id: String, val entries: List<Entry> = emptyList(), val omittedEntries: Int = 0) {
    data class Entry(val stage: WorkStage, val count: Long?, val started: Long, val confirmed: Long,
                     val wall: Long, val lastWall: Long)

    fun record(stage: WorkStage, count: Long? = null, now: Long = System.nanoTime(),
               wall: Long = System.currentTimeMillis()): WorkLog {
        val last = entries.lastOrNull()
        val next = if (last?.stage == stage) {
            if (count == null || count <= (last.count ?: -1L)) return this
            entries.dropLast(1) + last.copy(count = count, confirmed = now, lastWall = wall)
        } else entries + Entry(stage,count,now,now,wall,wall)
        val omitted = (next.size - 20).coerceAtLeast(0)
        return copy(entries = if (omitted == 0) next else next.take(1) + next.takeLast(19),
            omittedEntries = omittedEntries + omitted)
    }

    fun display(now: Long, active: Boolean, expanded: Boolean): String {
        val clock = java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.KOREA)
        val last = entries.last()
        val end = if (active) now else last.confirmed
        fun seconds(start: Long) = (end - start).coerceAtLeast(0) / 1_000_000_000
        return buildString {
            append("경과 ${seconds(entries.first().started)}초 · 최근 확인 ${clock.format(last.lastWall)}")
            if (active) append(" (${seconds(last.confirmed)}초 전)")
            for ((index,e) in entries.withIndex()) {
                if (!expanded && index != entries.lastIndex) continue
                if (expanded && omittedEntries > 0 && index == 1) append("\n중간 작업 기록 ${omittedEntries}개 생략")
                append("\n${clock.format(e.wall)}  ${e.stage.label}")
                if (e.count != null) append(" ${e.count}${e.stage.unit}")
                // A gap in retained history makes the first stage duration unknown.
                val stageEnd = if (index == entries.lastIndex) end else if (index == 0 && omittedEntries > 0) null else entries[index + 1].started
                if (stageEnd != null) append(" · 단계 경과 ${(stageEnd - e.started).coerceAtLeast(0) / 1_000_000_000}초")
            }
        }
    }
}
