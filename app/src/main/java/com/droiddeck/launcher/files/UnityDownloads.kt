package com.droiddeck.launcher.files

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore

internal object UnityDownloads {
    fun save(context: Context, release: UnityRelease, bytes: ByteArray) {
        check(Build.VERSION.SDK_INT >= 29)
        release.verify(bytes)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, release.filename)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            requireNotNull(resolver.openInputStream(uri)).use {
                val copy = ByteArray(bytes.size)
                java.io.DataInputStream(it).readFully(copy)
                require(it.read() == -1)
                release.verify(copy)
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
        } catch (failure: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
    }
}
