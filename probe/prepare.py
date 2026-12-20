from pathlib import Path
import shutil
app=Path('../app/src/main/java/com/droiddeck/launcher')
dst=Path('src/main/java')
dst.mkdir(exist_ok=True,parents=True)
shutil.copyfile(app/'files/AiWorkerClient.kt',dst/'AiWorkerClient.kt')
shutil.copyfile(app/'session/AppEventLog.kt',dst/'AppEventLog.kt')
service=(app/'files/AiInferenceService.kt').read_text()
i=service.index('internal object AiNative {')
j=service.index('class AiInferenceService',i)
# Simulate non-cooperative native work only. Leave production service and stop IPC untouched.
service=service[:i]+'''internal object AiNative {
    fun generate(path: ByteArray, prompt: ByteArray, contextSize: Int, quantized: Boolean, verification: Boolean): ByteArray {
        File(String(path)+".started").writeText(Process.myPid().toString())
        check(verification)
        if (String(prompt) == "sample") { Thread.sleep(3200); return Process.myPid().toString().toByteArray() }
        Thread.sleep(300_000)
        return ByteArray(0)
    }
    fun lastPeakRss() = 1024L
    fun setNativeCancelled(value: Boolean) {}
}

'''+service[j:]
(dst/'AiInferenceService.kt').write_text(service)
(dst/'SessionState.kt').write_text('package com.droiddeck.launcher.session\ninternal object SessionState { val startLock = Any(); @Volatile var running = false }\n')

panel=(app/'files/AiModelPanel.kt').read_text()
(dst/'ModelTransfer.kt').write_text(panel[:panel.index('// Only the application context')])
