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

    private fun waitFor(label: String) {
        compose.waitUntil(35000) {
            compose.onAllNodes(hasText(label, substring = true) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun mockConnection() = flow(false)
    @Test fun mockDroppedResponse() = flow(true)

    @Test fun redirectIsTerminal() = flow(false, true)

    private fun flow(drop: Boolean, redirect: Boolean = false) {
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
                        if (redirect) {
                            socket.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: https://example.invalid/\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            return@use
                        }
                        if (drop && polls == 1) return@use
                        if (polls == 1) data.put("error","authorization_pending")
                        else data.put("scope","").put("token_type","bearer").put("access_token",fake).put("expires_in",28800)
                    }
                    val body=data.toString().toByteArray()
                    val status = if (polls == 1) "400 Bad Request" else "200 OK"
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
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
            if (redirect) {
                waitFor("[POLL/SERVICE]")
                check(GitHubPreviewLogin.token(ctx) == null)
                check(polls == 1)
                Probe.trace("mock redirect rejected")
            } else {
                waitFor("GitHub 연결됨")
                check(GitHubPreviewLogin.token(ctx) == fake)
                check(polls == 2)
                Probe.trace(if (drop) "mock dropped reply recovered same challenge with Keystore" else "mock HTTP 400 pending success and Keystore")
            }
        } finally {
            server.close()
            worker.join(2000)
            GitHubPreviewLogin.disconnect(ctx)
            Probe.origin = Probe.real
        }
    }
}
