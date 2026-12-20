from pathlib import Path
app=Path('../app/src/main/java/com/droiddeck/launcher')
dst=Path('src/main/java')
login=(app/'update/GitHubPreviewLogin.kt').read_text()
login=login.replace('URL("https://github.com" + path)', 'URL(Probe.origin + path)')
login=login.replace('val status = connection.responseCode','val status = connection.responseCode\n            Probe.http(status)')
login=login.replace('return response(stage, status, payload)','return response(stage, status, payload).also { Probe.body(stage, it) }')
login=login.replace('} finally { connection.disconnect() }','} catch (e: java.io.IOException) { Probe.transport(e); throw e } finally { connection.disconnect() }')
(dst/'GitHubPreviewLogin.kt').write_text(login)
ui=(app/'ui/GitHubPreviewLoginPanel.kt').read_text()
i=ui.index('    fun open(')
j=ui.index('    LaunchedEffect',i)
ui=ui[:i]+'    fun open(url: String) = url == GitHubPreviewLogin.authorizeUrl\n\n'+ui[j:]
(dst/'GitHubPreviewLoginPanel.kt').write_text(ui)
