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
        APP("앱 실행"), MODEL("내장 모델 설치"), PATCH("한패 초안"), CHAT("AI 대화"), UPDATE("앱 업데이트")
    }

    enum class Step(val title: String) {
        RUN("실행 중"), LOOKUP("목록 확인"), DOWNLOAD("파일 다운로드"), VERIFY("기기 검증"),
        TRANSLATE("번역 생성"), REPLY("답변 생성")
    }

    enum class Result(val title: String) {
        DONE("완료"), FAILED("실패"), PARTIAL("일부 완료"), STOPPED("중단"), WAIT("대기")
    }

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
        UNKNOWN("이 단계에서 작업을 마치지 못했어요.")
    }

    fun hint(error: Throwable): Hint {
        val chain = generateSequence(error) { it.cause?.takeUnless { cause -> cause === it } }.take(5).toList()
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

    @Synchronized
    fun record(context: Context, work: Work, step: Step, result: Result, hint: Hint = Hint.NONE) {
        runCatching {
            val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            val line = "[$stamp · 버전 ${BuildConfig.VERSION_CODE}] ${work.title} → ${step.title} · ${result.title}" +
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
