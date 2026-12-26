package com.droiddeck.launcher.files

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process

// One endpoint per generation. A synchronous, rate-limited transaction orders the
// final measured count before the GENERATE reply. Never take the worker lock here.
internal class InferenceProgress(private val event: (WorkStage,Long?) -> Unit) : Binder() {
    private var phase = 0
    private var measured = -1
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code != IBinder.FIRST_CALL_TRANSACTION) return super.onTransact(code,data,reply,flags)
        data.enforceInterface(DESCRIPTOR)
        check(Binder.getCallingUid() == Process.myUid())
        val step = data.readInt()
        val count = data.readInt()
        if (data.dataAvail() != 0) return false
        val stage = when (step) {
            1 -> WorkStage.LOAD
            2 -> WorkStage.INPUT
            3 -> WorkStage.CONTEXT
            4 -> WorkStage.PROMPT
            5 -> WorkStage.GENERATE
            else -> return false
        }
        if (step < phase || count !in 0..4096 || (step == 1 && count > 100) ||
            (step in 2..3 && count != 0)) return false
        if (step != phase || count > measured) {
            phase = step
            measured = count
            event(stage,count.toLong().takeIf { step >= 4 || (step == 1 && count > 0) })
        }
        reply?.writeNoException()
        return true
    }

    companion object {
        private const val DESCRIPTOR = "com.droiddeck.launcher.files.InferenceProgress"
        fun sender(remote: IBinder) = NativeProgress { stage,count ->
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(DESCRIPTOR)
                data.writeInt(stage)
                data.writeInt(count)
                if (remote.transact(IBinder.FIRST_CALL_TRANSACTION,data,reply,0)) reply.readException()
            } catch (_: android.os.RemoteException) {
                // Monitoring cannot change the inference result.
            } finally {
                reply.recycle()
                data.recycle()
            }
        }
    }
}
