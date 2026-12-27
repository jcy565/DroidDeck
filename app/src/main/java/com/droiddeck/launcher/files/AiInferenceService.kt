package com.droiddeck.launcher.files

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import java.io.File

internal object AiWorkerProtocol {
    const val DESCRIPTOR = "com.droiddeck.launcher.files.AiInference"
    const val GENERATE = IBinder.FIRST_CALL_TRANSACTION
    const val STOP = IBinder.FIRST_CALL_TRANSACTION + 1
}

internal object AiNative {
    init { System.loadLibrary("droiddeck_offline_ai") }
    external fun generate(modelPath: ByteArray, prompt: ByteArray, contextSize: Int, nanbeigeCache: Boolean, verification: Boolean): ByteArray
    external fun generateObserved(modelPath: ByteArray, prompt: ByteArray, contextSize: Int,
                                  nanbeigeCache: Boolean, progress: NativeProgress): ByteArray
    external fun generateVerificationObserved(modelPath: ByteArray, prompt: ByteArray, contextSize: Int,
                                               nanbeigeCache: Boolean, progress: NativeProgress): ByteArray
    external fun lastPeakRss(): Long
    external fun setNativeCancelled(value: Boolean)
}

internal fun interface NativeProgress { fun report(stage: Int, count: Int) }

class AiInferenceService : Service() {
    private val inferenceLock = Any()
    private val endpoint = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != AiWorkerProtocol.GENERATE && code != AiWorkerProtocol.STOP)
                return super.onTransact(code, data, reply, flags)
            data.enforceInterface(AiWorkerProtocol.DESCRIPTOR)
            check(Binder.getCallingUid() == Process.myUid())
            if (code == AiWorkerProtocol.STOP) {
                Process.killProcess(Process.myPid())
                return true
            }
            val response = requireNotNull(reply)
            synchronized(inferenceLock) {
                var peak = 0L
                try {
                    val path = File(requireNotNull(data.readString())).canonicalFile
                    val directory = File(noBackupFilesDir, "offline-ai").canonicalFile
                    require(path.parentFile == directory && path.name.matches(Regex("[a-f0-9]{64}\\.gguf")) && path.isFile)
                    val prompt = requireNotNull(data.createByteArray())
                    require(prompt.size in 1..32768)
                    val context = data.readInt()
                    require(context in setOf(1024, 2048, 4096))
                    val quantized = data.readInt() != 0
                    val verification = data.readInt() != 0
                    val monitor = if (data.dataAvail() > 0) data.readStrongBinder() else null
                    AiNative.setNativeCancelled(false)
                    val output = try {
                        val bytes = path.absolutePath.toByteArray(Charsets.UTF_8)
                        if (monitor == null) AiNative.generate(bytes, prompt, context, quantized, verification)
                        else if (verification) AiNative.generateVerificationObserved(bytes,prompt,context,quantized,InferenceProgress.sender(monitor))
                        else AiNative.generateObserved(bytes,prompt,context,quantized,InferenceProgress.sender(monitor))
                    } finally { peak = AiNative.lastPeakRss() }
                    require(output.size <= 65536)
                    response.writeNoException()
                    response.writeLong(peak)
                    response.writeString(null)
                    response.writeByteArray(output)
                } catch (e: Exception) {
                    response.writeNoException()
                    response.writeLong(peak)
                    response.writeString(e.message?.take(512) ?: "AI inference failed")
                    response.writeByteArray(null)
                } catch (_: LinkageError) {
                    response.writeNoException()
                    response.writeLong(0L)
                    response.writeString("AI native library unavailable")
                    response.writeByteArray(null)
                }
            }
            return true
        }
    }

    override fun onBind(intent: Intent): IBinder = endpoint
    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }

    companion object { const val PROCESS_SUFFIX = ":offline_ai" }
}
