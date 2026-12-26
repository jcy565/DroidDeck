package com.droiddeck.launcher.files

import java.util.concurrent.CancellationException

internal enum class OnlineStage(val detail: String) {
    CONSENT("오프라인 게임 확인과 문구 전송 동의 후 다시 시도하세요."),
    SESSION("게임을 완전히 종료한 뒤 다시 시도하세요."),
    STALE("검토 후 설치 상태가 달라졌어요. 설정을 다시 검토하세요."),
    DOWNLOAD("공식 ZIP을 받지 못했어요. 연결을 확인하세요."),
    ZIP("공식 ZIP 검증에 실패했어요. 공식 배포 파일을 확인하세요."),
    PLUGIN("번역 플러그인 파일 또는 폴더를 확인하세요. 기존 파일은 덮어쓰지 않아요."),
    CONFIG("번역 설정 형식이나 쓰기 권한을 확인하세요."),
    JOURNAL("변경 기록을 저장하지 못했어요. 앱 저장 공간을 확인하세요."),
    RECEIPT("설치 기록 갱신에 실패했어요. 앱 저장 공간을 확인하세요."),
    RECOVERY("설정·플러그인과 복구 기록을 확인하세요. 변경된 파일은 자동으로 덮어쓰지 않아요.");

    fun fail(): Nothing = throw OnlineFailure(this)
    inline fun <T> guard(block: () -> T): T = try { block() }
    catch (e: CancellationException) { throw e }
    catch (e: OnlineFailure) { throw e }
    catch (e: UnityRelease.Failure) { throw e }
    catch (_: Exception) { fail() }
}

internal class OnlineFailure(val stage: OnlineStage, val evidence: String? = null) :
    IllegalStateException("${stage.detail} [DD-XUNITY-ON-${stage.name}]" +
        (evidence?.let { "\n확인한 항목: " + it } ?: ""))
