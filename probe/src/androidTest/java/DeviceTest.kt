package com.droiddeck.launcher.update
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.test.platform.app.InstrumentationRegistry
import com.droiddeck.launcher.ui.GitHubPreviewLoginPanel
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import java.net.*
import kotlin.concurrent.thread

class DeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun providerBeforeApproval() {
        Probe.origin = Probe.real
        runBlocking(Dispatchers.IO) {
            try {
                val code = GitHubPreviewLogin.begin()
                Probe.trace("provider issue valid")
                GitHubPreviewLogin.finish(code)
                error("unexpected result")
            } catch (_: Probe.PollObserved) {
                Probe.trace("provider stopped after single poll")
            } catch (e: GitHubPreviewLogin.Failure) {
                Probe.trace("provider " + e.stage.name + "/" + e.reason.name)
            } catch (e: Exception) {
                Probe.trace("provider exception " + e.javaClass.simpleName)
            }
        }
    }

    private fun waitFor(label: String) {
        compose.waitUntil(35000) {
            compose.onAllNodes(hasText(label, substring = true) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun mockConnection() = flow(false)
    @Test fun mockDroppedResponse() = flow(true)

    private fun flow(drop: Boolean) {
        GitHubPreviewLogin.disconnect(ctx)
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        Probe.origin = "http://127.0.0.1:" + server.localPort
        var polls = 0
        val fake = "gho_" + "a".repeat(38)
        val worker = thread(isDaemon = true) {
            try {
                while (!server.isClosed) server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader()
                    val line = reader.readLine() ?: return@use
                    var size = 0
                    while (true) {
                        val row = reader.readLine() ?: return@use
                        if (row.isEmpty()) break
                        if (row.startsWith("Content-Length:",true)) size = row.substringAfter(":").trim().toInt()
                    }
                    check(size in 1..1024)
                    repeat(size) { check(reader.read() >= 0) }
                    val data = JSONObject()
                    if (line.startsWith("POST /login/device/code ")) {
                        data.put("verification_uri", GitHubPreviewLogin.authorizeUrl).put("user_code","TEST-0001")
                            .put("device_code","x".repeat(40)).put("interval",1).put("expires_in",60)
                    } else {
                        check(line.startsWith("POST /login/oauth/access_token "))
                        polls++
                        if (drop && polls == 1) return@use
                        if (polls == 1) data.put("error","authorization_pending")
                        else data.put("scope","").put("token_type","bearer").put("access_token",fake).put("expires_in",28800)
                    }
                    val body=data.toString().toByteArray()
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(body); flush()
                    }
                }
            } catch (_: SocketException) { }
        }
        try {
            compose.setContent { MaterialTheme { Column { GitHubPreviewLoginPanel(true,0) } } }
            waitFor("GitHub 연결 · 선택 사항")
            compose.onNodeWithText("GitHub 연결 · 선택 사항").performClick()
            waitFor("github.com에서 직접 승인")
            compose.onNodeWithText("github.com에서 직접 승인").performClick()
            if (drop) {
                waitFor("[POLL/NETWORK]")
                check(GitHubPreviewLogin.token(ctx) == null)
                Probe.trace("mock dropped reply reproduced POLL/NETWORK")
            } else {
                waitFor("GitHub 연결됨")
                check(GitHubPreviewLogin.token(ctx) == fake)
                Probe.trace("mock UI pending success and Keystore readback")
            }
        } finally {
            server.close()
            worker.join(2000)
            GitHubPreviewLogin.disconnect(ctx)
            Probe.origin = Probe.real
        }
    }
}
