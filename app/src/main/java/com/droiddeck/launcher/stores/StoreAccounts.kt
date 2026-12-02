package com.droiddeck.launcher.stores

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.nio.file.StandardCopyOption

object StoreAccounts {
    private const val TAG = "StoreAccounts"
    private const val FILE = "credentials.json"

    @VisibleForTesting
    @Volatile
    internal var keys: CredentialCipher.KeyProvider = CredentialCipher.Keystore

    @VisibleForTesting
    @Volatile
    internal var keystoreFailed = false

    fun dir(context: Context, store: Store): File = File(File(context.filesDir, "stores"), store.id).apply { mkdirs() }

    fun credentialsFile(context: Context, store: Store): File = File(dir(context, store), FILE)

    private val unavailable = java.util.concurrent.ConcurrentHashMap.newKeySet<Store>()

    @Volatile
    private var unavailableLogged = false

    @Synchronized
    fun read(context: Context, store: Store): JSONObject? {
        val f = credentialsFile(context, store)
        if (!f.isFile) { unavailable.remove(store); return null }
        val text = try { f.readText() } catch (e: Exception) { return markUnavailable(store, e) }
        val json = try { JSONObject(text) } catch (e: Exception) { return unreadable(f, store, e) }
        if (!CredentialCipher.isEnvelope(json)) {
            unavailable.remove(store)
            try {
                seal(f, json, retry = context.packageName == "com.droiddeck.launcher.ai")
                    ?.let { Log.i(TAG, "stores: credentials encrypted ${store.id}") }
            } catch (e: IOException) {
                Log.w(TAG, "stores: credential migration deferred for ${store.id} (${e.javaClass.simpleName})")
            }
            return json
        }
        return try {
            JSONObject(CredentialCipher.open(json, keys)).also { unavailable.remove(store) }
        } catch (e: Exception) {
            if (CredentialCipher.isPermanent(e)) unreadable(f, store, e) else markUnavailable(store, e)
        }
    }

    fun isUnavailable(store: Store): Boolean = store in unavailable

    private fun unreadable(f: File, store: Store, e: Exception): JSONObject? {
        Log.w(TAG, "stores: credentials for ${store.id} cannot be opened (${e.javaClass.simpleName}); signed out")
        f.delete()
        unavailable.remove(store)
        return null
    }

    private fun markUnavailable(store: Store, e: Exception): JSONObject? {
        unavailable.add(store)
        if (!unavailableLogged) {
            unavailableLogged = true
            Log.w(TAG, "stores: credentials unreadable this start (${e.javaClass.simpleName})")
        }
        return null
    }

    @Synchronized
    fun write(context: Context, store: Store, json: JSONObject) {
        val f = credentialsFile(context, store)
        val requireEncryption = store == Store.XBOX || context.packageName == "com.droiddeck.launcher.ai"
        if (seal(f, json, retry = requireEncryption) == null) {
            check(!requireEncryption) { "Android Keystore is unavailable for credentials" }
            put(f, json.toString())
        }
        unavailable.remove(store)
    }

    @Synchronized
    fun clear(context: Context, store: Store) {
        unavailable.remove(store)
        val file = credentialsFile(context, store)
        withStagingLock(file) {
            file.delete()
            Files.deleteIfExists(it.toPath())
        }
    }

    @Synchronized
    fun encryptAll(context: Context) {
        Store.entries.forEach { store ->
            val file = credentialsFile(context, store)
            if (File(file.path + ".tmp").exists()) {
                try {
                    withStagingLock(file) { Files.deleteIfExists(it.toPath()) }
                } catch (e: IOException) {
                    Log.w(TAG, "stores: staged credential cleanup deferred for ${store.id} (${e.javaClass.simpleName})")
                }
            }
            read(context, store)
        }
    }

    fun signedInAs(context: Context, store: Store): String? {
        val json = read(context, store) ?: return if (isUnavailable(store)) store.label else null
        if (store == Store.XBOX) return json.optString("username").takeIf { it.isNotBlank() }
        if (store == Store.BATTLENET) return json.optString("display_name").takeIf { it.isNotBlank() }
        if (json.optString("access_token", "").isEmpty()) return null
        return json.optString("display_name", "").ifEmpty { json.optString("username", "") }.ifEmpty { store.label }
    }

    fun displayName(context: Context, store: Store): String? {
        if (store != Store.XBOX) return signedInAs(context, store)
        val json = read(context, store) ?: return if (isUnavailable(store)) store.label else null
        val signedIn = json.optString("username").takeIf { it.isNotBlank() } ?: return null
        json.optString("gamertag").takeIf { it.isNotBlank() }?.let { return it }
        return maskEmail(signedIn)
    }

    internal fun maskEmail(name: String): String {
        val at = name.indexOf('@')
        return if (at <= 0) name.take(1) + "•••" else name.take(1) + "•••" + name.substring(at)
    }

    private fun seal(f: File, json: JSONObject, retry: Boolean = false): File? {
        if (keystoreFailed && !retry) return null
        val text = json.toString()
        val envelope = try {
            CredentialCipher.seal(text, keys).also { check(CredentialCipher.open(it, keys) == text) { "check failed" } }
        } catch (e: Exception) {
            keystoreFailed = true
            Log.w(TAG, "stores: keystore unavailable (${e.javaClass.simpleName})")
            return null
        }
        put(f, envelope.toString())
        return f
    }

    private fun withStagingLock(file: File, action: (File) -> Unit) {
        RandomAccessFile(File(file.path + ".lock"), "rw").use { lockFile ->
            lockFile.channel.lock().use { action(File(file.path + ".tmp")) }
        }
    }

    private fun put(f: File, text: String) = withStagingLock(f) { tmp ->
        val target = f.toPath()
        val staged = tmp.toPath()
        Files.deleteIfExists(staged)
        Files.createFile(staged, PosixFilePermissions.asFileAttribute(
            PosixFilePermissions.fromString("rw-------")
        ))
        try {
            FileOutputStream(staged.toFile()).use { output ->
                output.write(text.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(staged)
        }
    }
}
