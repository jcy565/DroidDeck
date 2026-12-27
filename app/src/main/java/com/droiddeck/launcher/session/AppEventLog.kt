package com.droiddeck.launcher.session

import android.content.Context
import com.droiddeck.launcher.BuildConfig
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SSLException
import java.util.IllegalFormatException
import java.util.regex.PatternSyntaxException

internal object AppEventLog {
    enum class Work(val title: String) {
        APP("앱 실행"), MODEL("내장 모델 설치"), PATCH("한패 초안"), CHAT("AI 대화"), UPDATE("앱 업데이트"), GRAPHICS("게임 최적화"), XUNITY("Unity 번역 도구")
    }

    enum class Step(val title: String) {
        RUN("실행 중"), LOOKUP("목록 확인"), DOWNLOAD("파일 다운로드"), VERIFY("기기 검증"),
        TRANSLATE("번역 생성"), REPLY("답변 생성"), LOCAL_TEST("내장 AI 대화 시험"), GRAPHICS_SCAN("게임 설정 분석"), GRAPHICS_RECOMMEND("AI 추천 검증"), GRAPHICS_APPLY("검토한 설정 적용"), GRAPHICS_RESTORE("게임 설정 복원"),
        ONLINE_REVIEW("온라인 설정 검토"), ONLINE_CHANGE("온라인 설정 변경"), ONLINE_RECOVERY("온라인 변경 복구"), UNITY_PROFILE("Proton 로더 설정")
    }

    enum class Result(val title: String) {
        DONE("완료"), FAILED("실패"), PARTIAL("일부 완료"), STOPPED("중단"), WAIT("대기")
    }

    enum class ModelPhase { FILE, PREPARE, NAME, COUNT, EDIT, SAVE }

    enum class Hint(val title: String) {
        NONE(""), TIMEOUT("서버 응답이 늦어 작업을 중단했어요."),
        CONNECTION("서버에 연결할 수 없었어요."),
        TRANSFER("파일을 읽거나 저장하지 못했어요."),
        MEMORY("사용 가능한 메모리가 부족했어요."),
        DISPLAY("화면에 작업 상태를 표시하는 중 문제가 생겼어요."),
        PATTERN("게임 파일 검사 규칙을 읽지 못했어요."),
        NO_MODEL("설치와 검증을 마친 내장 모델이 필요해요."),
        NO_DRAFT("사용할 수 있는 번역을 얻지 못했어요."),
        LIMIT("GitHub의 요청 한도에 도달했어요. 잠시 후 다시 확인하세요."),
        WORKER_START("AI 프로세스를 시작하지 못했어요. 다른 앱을 닫고 다시 확인하세요."),
        VERIFY_TIMEOUT("기기 검증 한 단계가 210초를 넘겨 AI 프로세스를 중지했어요. 파일을 유지했으니 다시 확인하세요."),
        WORKER_TIMEOUT("AI 프로세스가 15초 내에 연결되지 않았어요. 잠시 후 다시 확인하세요."),
        WORKER_BINDING("AI 서비스 연결을 열지 못했어요. 앱을 다시 시작하세요."),
        WORKER_PROTOCOL("AI 서비스가 요청을 지원하지 않아요. 앱을 다시 시작하세요."),
        WORKER_NATIVE_CRASH("Android가 AI 프로세스의 네이티브 충돌을 기록했어요."),
        WORKER_LOW_MEMORY("Android가 메모리 부족으로 AI 프로세스를 종료했어요."),
        WORKER_CRASH("Android가 AI 프로세스의 앱 충돌을 기록했어요."),
        WORKER_DIED("응답 전에 AI 프로세스가 종료됐어요. 종료 원인은 확인되지 않았어요."),
        WORKER_LOST("AI 프로세스와 연결이 끊겼어요. 다른 앱을 닫고 다시 확인하세요."),
        WORKER_STOP("AI 프로세스 종료를 확인하지 못했어요. 잠시 후 다시 확인하세요."),
        NATIVE("내장 AI 실행 모듈을 불러오지 못했어요. 앱 업데이트를 확인하세요."),
        INFERENCE("내장 AI 실행에 실패했지만 엔진의 세부 원인은 확인하지 못했어요."),
        ENGINE_LOAD("AI 엔진이 저장된 모델을 열지 못했어요."),
        ENGINE_CONTEXT("AI 엔진이 추론 환경을 초기화하지 못했어요."),
        ENGINE_INPUT("AI 엔진이 입력을 처리하지 못했어요."),
        ENGINE_GENERATE("AI 엔진이 답을 생성하는 중 실패했어요."),
        ENGINE_DEADLINE("AI 엔진이 180초 안에 이 요청을 끝내지 못했어요."),
        GRAPHICS_TOTAL_LIMIT("그래픽 추천 추론이 전체 한도 10분에 도달했어요."),
        GRAPHICS_DEADLINE_LOAD("모델 로드 중 180초간 진척이 없었어요."),
        GRAPHICS_DEADLINE_INPUT("추천 입력 준비 중 180초간 진척이 없었어요."),
        GRAPHICS_DEADLINE_CONTEXT("추론 환경 준비 중 180초간 진척이 없었어요."),
        GRAPHICS_DEADLINE_PROMPT("설정 후보 평가 중 180초간 진척이 없었어요."),
        GRAPHICS_DEADLINE_GENERATE("추천 답변 생성 중 180초간 진척이 없었어요."),
        ENGINE_RSS("AI 엔진이 메모리 측정 또는 제한 검사에서 중단됐어요."),
        ENGINE_CANCELLED("AI 엔진이 실행을 중단했어요."),
        MODEL_FILE("모델 파일 검증에 실패했어요. 모델 설치에서 다시 확인하세요."),
        MODEL_OUTPUT("내장 AI가 유효한 답을 반환하지 않았어요. 모델 업데이트를 확인하세요."),
        PEAK("최대 메모리 측정값을 확인할 수 없어요. 앱 업데이트를 확인하세요."),
        BUDGET("추론 메모리가 4 GB 제한에 도달했어요. 경량 모델이나 짧은 대화를 사용하세요."),
        SAMPLE_NAME("이름 변수가 있는 한국어 번역 시험에 실패했어요. 모델 업데이트를 확인하세요."),
        SAMPLE_COUNT("숫자 변수가 있는 한국어 번역 시험에 실패했어요. 모델 업데이트를 확인하세요."),
        SAMPLE_MOD("설정 변경 시험을 통과하지 못했어요. 모델 업데이트를 확인하세요."),
        MODEL_SAVE("검증 결과를 저장할 수 없어요. 저장 공간을 확인하세요."),
        MODEL_ACTIVATE("검증한 모델을 활성화하지 못했어요. 모델 목록을 다시 확인하세요."),
        MODEL_HTTP("모델 서버의 응답을 확인할 수 없어요. 연결을 확인한 뒤 다시 시도하세요."),
        MODEL_SPACE("모델을 저장할 공간이 부족해요. 여유 공간을 확보하세요."),
        MODEL_SHORT("모델 전송이 끝나기 전에 끊겼어요. 설치에서 다시 확인하세요."),
        GRAPHICS_STALE("게임 설정이 분석 이후 바뀌었어요. 다시 분석해 주세요."),
        GRAPHICS_PLAN("AI가 유효한 설정 변경안을 반환하지 않았어요. 파일은 변경하지 않았어요."),
        GRAPHICS_BACKUP("이전 설정 백업의 경로 또는 기록을 확인하지 못했어요. 백업을 보존했어요."),
        GRAPHICS_BACKUP_EXISTS("이전에 적용한 변경의 백업이 있어 먼저 원복해야 해요."),
        GRAPHICS_SOURCE("선택한 설정 파일 또는 변경할 항목을 다시 확인하지 못했어요."),
        GRAPHICS_WRITE("설정 파일 또는 실행 설정 저장에 실패했어요. 백업 상태를 확인해 주세요."),
        GRAPHICS_ROLLBACK("변경 또는 원복이 중단됐어요. 기존 백업을 보존했어요."),
        ON_CONSENT("오프라인 게임 확인과 문구 전송 동의가 필요해요."),
        ON_SESSION("게임을 완전히 종료한 뒤 다시 시도하세요."),
        ON_STALE("검토 이후 설치 상태가 달라졌어요. 다시 검토하세요."),
        ON_DOWNLOAD("공식 ZIP을 받지 못했어요. 연결을 확인하세요."),
        ON_ZIP("공식 ZIP 검증에 실패했어요."),
        ON_PLUGIN("번역 플러그인 파일 또는 폴더를 확인하세요. 기존 파일은 덮어쓰지 않아요."),
        ON_CONFIG("번역 설정 형식이나 쓰기 권한을 확인하세요."),
        ON_JOURNAL("변경 기록을 저장하지 못했어요. 앱 저장 공간을 확인하세요."),
        ON_RECEIPT("설치 기록을 갱신하지 못했어요. 앱 저장 공간을 확인하세요."),
        ON_RECOVERY("설정과 복구 기록을 확인하세요. 변경된 파일을 자동으로 덮어쓰지 않아요."),
        PROFILE_SESSION("게임과 실행 세션을 종료한 뒤 다시 시도하세요."),
        PROFILE_SCOPE("이 게임의 등록된 실행 프로필을 확인하지 못했어요."),
        PROFILE_ROUTE("기존 Steam 실행 경로를 보존했어요."),
        PROFILE_LAUNCH("사용자 지정 DLL 실행 옵션을 보존했어요."),
        PROFILE_FILES("설치 경로 또는 파일을 확인하지 못했어요."),
        PROFILE_RECEIPT("완료된 DroidDeck 로더 설치 기록을 확인하지 못했어요."),
        PROFILE_RECOVERY("중단된 설치 또는 온라인 설정 복구 기록을 확인하세요."),
        PROFILE_CONFIG("번역 설정과 설치 기록의 일치를 확인하지 못했어요."),
        PROFILE_BINARY("공식 DLL 또는 로더 파일의 원본 일치를 확인하지 못했어요."),
        PROFILE_LAYOUT("설치 폴더 구성 또는 누락 파일을 확인하세요."),
        PROFILE_DLL("기존 winhttp 설정과 충돌하거나 형식을 확인하지 못했어요."),
        PROFILE_OWNER("이전 로더 설정의 소유 기록을 확인하지 못했어요."),
        PROFILE_STORE("실행 프로필 저장 결과를 확인하지 못했어요."),
        UNKNOWN("이 단계에서 작업을 마치지 못했어요.")
    }

    class ModelFailure(val reason: Hint) : IllegalStateException(reason.title)

    inline fun <T> modelCheck(fallback: Hint, block: () -> T): T = try {
        block()
    } catch (cancel: java.util.concurrent.CancellationException) {
        throw cancel
    } catch (known: ModelFailure) {
        throw known
    } catch (error: Exception) {
        throw ModelFailure(hint(error).takeUnless { it == Hint.UNKNOWN } ?: fallback)
    }

    fun hint(error: Throwable): Hint {
        val chain = generateSequence(error) { it.cause?.takeUnless { cause -> cause === it } }.take(5).toList()
        chain.filterIsInstance<ModelFailure>().firstOrNull()?.let { return it.reason }
        return when {
            chain.any { it is PatternSyntaxException } -> Hint.PATTERN
            chain.any { it is IllegalFormatException } -> Hint.DISPLAY
            chain.any { it is OutOfMemoryError } -> Hint.MEMORY
            chain.any { it is SocketTimeoutException } -> Hint.TIMEOUT
            chain.any { it is UnknownHostException || it is SSLException || it is java.net.ConnectException } -> Hint.CONNECTION
            chain.any { it is IOException } -> Hint.TRANSFER
            else -> Hint.UNKNOWN
        }
    }

    // Enum names in these IDs are support identifiers; keep them stable.
    internal fun errorCode(work: Work, step: Step, result: Result, hint: Hint, phase: ModelPhase? = null): String? =
        if (result != Result.FAILED && result != Result.WAIT && result != Result.PARTIAL) null
        else listOfNotNull("DD", work.name, step.name, phase?.name, if (hint == Hint.NONE) "UNKNOWN" else hint.name).joinToString("-")

    @Synchronized
    fun record(context: Context, work: Work, step: Step, result: Result, hint: Hint = Hint.NONE,
               phase: ModelPhase? = null, stageSeconds: Long? = null) {
        runCatching {
            val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            val line = "[$stamp · 버전 ${BuildConfig.VERSION_CODE}] ${work.title} → ${step.title} · ${result.title}" +
                errorCode(work, step, result, hint, phase)?.let { " · [$it]" }.orEmpty() +
                stageSeconds?.let { " · 이번 단계 ${it.coerceAtLeast(0)}초" }.orEmpty() +
                hint.title.takeIf { it.isNotEmpty() }?.let { "\n$it" }.orEmpty()
            val prefs = context.getSharedPreferences("dd_local_app_events", Context.MODE_PRIVATE)
            val old = prefs.getString("recent", "").orEmpty().split("\n\n").filter { it.isNotBlank() }
            prefs.edit().putString("recent", (listOf(line) + old).take(24).joinToString("\n\n")).commit()
        }
    }

    fun read(context: Context): String? = runCatching {
        context.getSharedPreferences("dd_local_app_events", Context.MODE_PRIVATE)
            .getString("recent", null)?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
