package com.droiddeck.launcher.files

import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class ChatGptTokenFlowTest {
    private val login get() = ChatGptPlanAi(RuntimeEnvironment.getApplication())

    @Test fun tokenTransportFailuresHaveSeparateRedactedCodes() {
        val secret = "PRIVATE_FIXTURE"
        for ((error, reason) in listOf(
            UnknownHostException(secret) to "DNS",
            SSLHandshakeException(secret) to "TLS",
            IOException(secret,SocketTimeoutException(secret)) to "TIMEOUT",
            ConnectException(secret) to "CONNECT",
            EOFException(secret) to "INTERRUPTED"
        )) {
            val failure = login.loginFailure(ChatGptPlanAi.LoginStage.TOKEN,error)
            assertEquals("DD-GPT-LOGIN-TOKEN-$reason",failure.message)
            assertFalse(failure.label.contains(secret))
        }
    }

    private val redirect = "http://127.0.0.1:54321/auth/callback"
    private val callback = ChatGptPlanAi.Callback("fixture+code=","oaiapp_fixture")

    private class FakeHttp(val status: Int = 200, val body: String = "{}",
                           val failAt: String = "", val onOpen: () -> Unit = {}) : java.net.HttpURLConnection(
        java.net.URL("https://auth.openai.com/api/accounts/oauth/token")
    ) {
        var closed = false
        val sent = object : java.io.ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (failAt == "SEND") throw java.net.SocketException("PRIVATE")
                super.write(b,off,len)
            }
        }
        override fun connect() = error("live HTTP forbidden")
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getOutputStream(): java.io.OutputStream {
            onOpen()
            if (failAt == "OPEN") throw UnknownHostException("PRIVATE")
            return sent
        }
        override fun getResponseCode(): Int {
            if (failAt == "STATUS") throw SocketTimeoutException("PRIVATE")
            return status
        }
        override fun getInputStream(): java.io.InputStream {
            if (failAt == "BODY") throw EOFException("PRIVATE")
            return body.byteInputStream()
        }
        override fun getErrorStream() = body.byteInputStream()
    }

    @Test fun callbackAndCodeExchangeBindStateClientVerifierAndRedirect() {
        val ai = login
        val path = "/auth/callback?state=s&code=fixture%2Bcode%3D"
        val fresh = requireNotNull(ai.parseCallback("$path&client_id=oaiapp_fixture","s","").accepted)
        assertEquals(callback.code,fresh.code)
        assertEquals(callback.client,ai.parseCallback(path,"s",callback.client).accepted?.client)
        assertNull(ai.parseCallback(path,"s","").accepted)
        assertNull(ai.parseCallback("$path&client_id=oaiapp_other","s",callback.client).accepted)
        assertNull(ai.parseCallback(path,"wrong",callback.client).accepted)
        assertNull(ai.parseCallback("$path&state=s","s",callback.client).accepted)
        assertNull(ai.parseCallback("$path&code=replay","s",callback.client).accepted)
        assertEquals(ChatGptPlanAi.LoginReason.DECLINED,
            ai.parseCallback("/auth/callback?state=s&error=access_denied","s","").failure)
        assertEquals(ChatGptPlanAi.LoginReason.SERVICE,
            ai.parseCallback("/auth/callback?state=s&error=server_error","s","").failure)
        assertNull(ai.parseCallback("/auth/callback?state=wrong&error=access_denied","s","").failure)
        assertEquals(ChatGptPlanAi.LoginReason.RESPONSE,ai.parseCallback(path,"s","").failure)
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",ChatGptPlanAi.challenge(verifier))
        val http = FakeHttp(body = """{"scope":"openid"}""")
        assertEquals("openid",ai.exchangeCode(fresh,verifier,redirect) { http }.getString("scope"))
        assertEquals("POST",http.requestMethod)
        assertFalse(http.instanceFollowRedirects)
        assertTrue(http.closed)
        val form = http.sent.toString("UTF-8").split('&').associate {
            it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='),"UTF-8")
        }
        assertEquals(mapOf("grant_type" to "authorization_code","code" to callback.code,
            "client_id" to callback.client,"code_verifier" to verifier,"redirect_uri" to redirect,
            "resource" to "https://api.openai.com/v1"),form)
    }

    @Test fun exchangeDoesNotReplayOneTimeCodeOrRevealTransportDetails() {
        for ((step,reason) in mapOf("OPEN" to "DNS","SEND" to "INTERRUPTED",
            "STATUS" to "TIMEOUT","BODY" to "INTERRUPTED")) {
            val http = FakeHttp(failAt = step)
            var calls = 0
            val error = assertThrows(ChatGptPlanAi.LoginFailure::class.java) {
                login.exchangeCode(callback,"PRIVATE",redirect) { calls++; http }
            }
            assertEquals(if (step == "OPEN") 2 else 1,calls)
            if (step == "OPEN") assertEquals(0,http.sent.size())
            assertTrue(http.closed)
            assertEquals("DD-GPT-LOGIN-TOKEN-$reason-$step",error.message)
            assertFalse(error.label.contains("PRIVATE"))
            assertNull(error.cause)
        }
    }

    @Test fun malformedAndRedirectedResponsesAreNotReportedAsNetworkOrLoginSuccess() {
        for ((http,reason) in listOf(
            FakeHttp(200,"not-json PRIVATE") to "RESPONSE-BODY",
            FakeHttp(-1) to "PROTOCOL-STATUS",
            FakeHttp(302) to "REDIRECT-302",
            FakeHttp(400,"""{"error":"invalid_grant"}""") to "INVALID_GRANT-400",
            FakeHttp(403,"""{"error":{"code":"PRIVATE"}}""") to "AUTH-403",
            FakeHttp(429) to "LIMIT-429",FakeHttp(503) to "SERVICE-503")) {
            val error = assertThrows(ChatGptPlanAi.LoginFailure::class.java) {
                login.exchangeCode(callback,"PRIVATE",redirect) { http }
            }
            assertEquals("DD-GPT-LOGIN-TOKEN-$reason",error.message)
            assertFalse(error.label.contains("PRIVATE"))
            assertFalse(http.instanceFollowRedirects)
            assertTrue(http.closed)
        }
    }

    @Test fun identityOnlyConsentDoesNotNeedRefreshOrAuthorizeInference() {
        val response = org.json.JSONObject().put("access_token","fake").put("token_type","Bearer")
            .put("scope","openid email profile").put("expires_in",3600)
        val record = login.updateTokens(org.json.JSONObject(),response,true)
        assertFalse(ChatGptPlanAi.planGranted(record.getString("scope")))
        assertEquals("",record.getString("refresh"))
        response.put("scope","openid offline_access resource.invoke chatgpt.tokens.use.direct")
        assertThrows(IllegalArgumentException::class.java) { login.updateTokens(record,response,true) }
        response.put("refresh_token","first")
        login.updateTokens(record,response,true)
        assertTrue(ChatGptPlanAi.planGranted(record.getString("scope")))
        response.remove("scope")
        response.put("refresh_token","replacement")
        login.updateTokens(record,response,false)
        assertEquals("replacement",record.getString("refresh"))
        assertTrue(ChatGptPlanAi.planGranted(record.getString("scope")))
    }

    @Test fun retainedRegistrationStatusDoesNotImplyLoginOrExposeRegistrationId() {
        val retained=ChatGptPlanAi.Account("",false,false,false,true)
        assertTrue(retained.signInLabel.contains("등록 정보 보존"))
        assertTrue(retained.signInLabel.contains("미연결"))
        assertFalse(retained.connected)
        assertFalse(retained.signedIn)
        assertEquals("ChatGPT 미연결",ChatGptPlanAi.Account("",false,false).signInLabel)
    }

    @Test fun loginOrPartialTextCannotStandInForAnInferenceResult() {
        val identityOnly = ChatGptPlanAi.Account("",false,false,true)
        assertTrue(identityOnly.signInLabel.contains("권한 없음"))
        val authorized = ChatGptPlanAi.Account("",true,false)
        assertFalse(authorized.signInLabel.contains(ChatGptPlanAi.ConnectionTest.SUCCESS.label))
        fun event(body: String) = "data: $body\r\n\r\n"
        val text = event("""{"type":"response.output_text.delta","delta":"안녕하세요"}""")
        val done = event("""{"type":"response.completed"}""")
        val invalid = event("""{"type":"response.output_text.delta","delta":null}""")
        for (stream in listOf(text,done,invalid+done,text+event("""{"type":"response.incomplete"}"""),
            text+event("""{"type":"response.failed","response":{"error":{"code":"subscription_sharing_usage_limit_exceeded"}}}"""))) {
            assertTrue(runCatching { login.readCompletedResponse(stream.byteInputStream()) }.isFailure)
        }
        assertEquals("안녕하세요",login.readCompletedResponse((text+done).byteInputStream()))
    }

    @Test fun cancellationDoesNotSendOrReturnServerDetails() {
        val cancelled = java.util.concurrent.CancellationException()
        assertSame(cancelled,assertThrows(java.util.concurrent.CancellationException::class.java) {
            login.exchangeCode(callback,"PRIVATE",redirect) { throw cancelled }
        })
        val failed = login.loginFailure(ChatGptPlanAi.LoginStage.SAVE, IOException("PRIVATE"))
        assertEquals(ChatGptPlanAi.LoginReason.LOCAL,failed.reason)
        assertFalse(failed.label.contains("PRIVATE"))
    }

    @Test fun cancelledOwnerDuringDnsFailureNeverOpensRetry() {
        val owner = kotlinx.coroutines.Job()
        val attempt = ChatGptPlanAi.LoginAttempt(owner)
        val first = FakeHttp(failAt = "OPEN", onOpen = { owner.cancel() })
        var retries = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            login.exchangeCode(callback, "PRIVATE", redirect,
                retryOpen = { retries++; FakeHttp() }, login = attempt) { first }
        }
        assertTrue(first.closed)
        assertEquals(0, first.sent.size())
        assertEquals(0, retries)
    }

    @Test fun cancelBeforeOpeningAndWhileOpeningStopsPayloadAndClosesConnection() {
        val attempt = ChatGptPlanAi.LoginAttempt(kotlin.coroutines.EmptyCoroutineContext)
        val first = FakeHttp(failAt = "OPEN")
        val second = FakeHttp(onOpen = { assertTrue(attempt.cancel()) })
        val cancelled = assertThrows(java.util.concurrent.CancellationException::class.java) {
            login.exchangeCode(callback, "PRIVATE", redirect, retryOpen = { second }, login = attempt) { first }
        }
        assertFalse(cancelled.message.orEmpty().contains("PRIVATE"))
        assertTrue(first.closed && second.closed)
        assertEquals(0, first.sent.size() + second.sent.size())
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            login.exchangeCode(callback, "PRIVATE", redirect, login = attempt) { error("must not reopen") }
        }
    }

    @Test fun lateCancellationCannotClaimToUndoOrReplaySubmission() {
        for (fault in listOf("", "SEND", "STATUS")) {
            val attempt = ChatGptPlanAi.LoginAttempt(kotlin.coroutines.EmptyCoroutineContext)
            val http = FakeHttp(failAt = fault)
            val result = runCatching {
                login.exchangeCode(callback, "PRIVATE", redirect, login = attempt) { http }
            }
            if (fault.isEmpty()) assertTrue(result.isSuccess)
            else assertTrue(result.exceptionOrNull() is ChatGptPlanAi.LoginFailure)
            assertTrue(http.closed)
            assertFalse(attempt.cancel())
            assertFalse(attempt.cancelled)
            val replay = FakeHttp()
            assertThrows(ChatGptPlanAi.LoginFailure::class.java) {
                login.exchangeCode(callback, "PRIVATE", redirect, login = attempt) { replay }
            }
            assertEquals(0, replay.sent.size())
        }
    }

    @Test fun gameStartedAndEndedDuringOpenStillInvalidatesTheAttempt() {
        val attempt = ChatGptPlanAi.LoginAttempt(kotlin.coroutines.EmptyCoroutineContext)
        val http = FakeHttp(onOpen = { AiGameGate.cancelForGame() })
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            login.exchangeCode(callback, "PRIVATE", redirect, login = attempt) { http }
        }
        assertTrue(http.closed)
        assertEquals(0, http.sent.size())
    }

    @Test fun optionalSystemDefaultRetryUsedOnlyOnDnsBeforePayload() {
        val first=FakeHttp(failAt="OPEN")
        val second=FakeHttp(body="""{"scope":"openid"}""")
        var retries=0
        var initial=0
        val result=login.exchangeCode(callback,"verifier",redirect,
            retryOpen={ retries++; second }) { initial++; first }
        assertEquals(1,initial)
        assertEquals(1,retries)
        assertEquals(0,first.sent.size())
        assertEquals("openid",result.getString("scope"))
        assertTrue(second.closed)
        for (step in listOf("SEND","STATUS","BODY")) {
            val error=FakeHttp(failAt=step)
            assertThrows(ChatGptPlanAi.LoginFailure::class.java) {
                login.exchangeCode(callback,"verifier",redirect,
                    retryOpen={ kotlin.error("never replay after possible code submission") }) { error }
            }
            assertTrue(error.closed)
        }
    }

    @Test fun transientDnsBeforeAnyCodeByteUsesOneFreshConnectionOnly() {
        val first=FakeHttp(failAt="OPEN")
        val second=FakeHttp(body="""{"scope":"openid"}""")
        var calls=0
        val result=login.exchangeCode(callback,"verifier",redirect) {
            calls++
            if(calls==1) first else second
        }
        assertEquals(2,calls)
        assertEquals(0,first.sent.size())
        assertTrue(first.closed)
        assertEquals("openid",result.getString("scope"))
        assertTrue(second.closed)
        assertTrue(second.sent.toString("UTF-8").contains("code=fixture%2Bcode%3D"))
    }
}
