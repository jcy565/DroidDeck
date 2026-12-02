package com.droiddeck.launcher.stores

import android.app.Application
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class StoreAccountsCipherTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun newKey(): SecretKey = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
    private val key = newKey()
    private val fake = CredentialCipher.KeyProvider { key }
    private val broken = CredentialCipher.KeyProvider { throw java.security.KeyStoreException("no keystore") }

    private val creds = JSONObject().put("access_token", "AT-secret-123456").put("refresh_token", "RT-secret-654321")
        .put("account_id", "acct-1").put("display_name", "Someone").put("expires_at", 1_900_000_000_000L)

    private fun file(store: Store) = StoreAccounts.credentialsFile(app, store)

    @Before fun setUp() { StoreAccounts.keys = fake; StoreAccounts.keystoreFailed = false }
    @After fun tearDown() {
        StoreAccounts.keys = CredentialCipher.Keystore; StoreAccounts.keystoreFailed = false
        for (store in Store.entries) StoreAccounts.clear(app, store)
    }

    @Test fun loginCompletionFailureUsesOnlyTheSafeMessage() {
        val result = loginCompletionResult("Try again") {
            throw IllegalStateException("synthetic-sensitive-detail")
        }
        assertEquals("Try again", result)
    }

    @Test fun loginCompletionPreservesSuccessAndExplicitFailure() {
        assertNull(loginCompletionResult("Try again") { null })
        assertEquals("Verification failed", loginCompletionResult("Try again") { "Verification failed" })
    }

    @Test fun envelopeRoundTrips() {
        val envelope = CredentialCipher.seal(creds.toString(), fake)
        assertEquals(1, envelope.getInt("v"))
        assertEquals("AES/GCM", envelope.getString("alg"))
        assertFalse(envelope.toString().contains("secret"))
        assertEquals(creds.toString(), CredentialCipher.open(envelope, fake))
        assertFalse(envelope.getString("iv") == CredentialCipher.seal(creds.toString(), fake).getString("iv"))
    }

    @Test fun writtenCredentialsAreSealedOnDisk() {
        StoreAccounts.write(app, Store.EPIC, creds)
        val text = file(Store.EPIC).readText()
        assertFalse(text.contains("AT-secret") || text.contains("RT-secret") || text.contains("Someone"))
        assertTrue(CredentialCipher.isEnvelope(JSONObject(text)))
        assertEquals(creds.toString(), StoreAccounts.read(app, Store.EPIC).toString())
        assertEquals("Someone", StoreAccounts.signedInAs(app, Store.EPIC))
        assertFalse(File(file(Store.EPIC).path + ".tmp").exists())
    }

    @Test fun replacementFailurePreservesDestinationAndCleansStagedRecord() {
        val destination = file(Store.EPIC)
        assertTrue(destination.mkdir())
        val marker = File(destination, "existing").apply { writeText("keep") }
        try {
            org.junit.Assert.assertThrows(java.io.IOException::class.java) {
                StoreAccounts.write(app, Store.EPIC, creds)
            }
            assertEquals("keep", marker.readText())
            assertFalse(File(destination.path + ".tmp").exists())
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test fun interruptedLegacyMigrationKeepsTheAccountAndRetries() {
        val destination = file(Store.GOG)
        destination.writeText(creds.toString())
        val staging = File(destination.path + ".tmp")
        assertTrue(staging.mkdir())
        val marker = File(staging, "occupied").apply { writeText("keep") }
        try {
            StoreAccounts.encryptAll(app)
            assertEquals(creds.toString(), destination.readText())
            assertEquals(creds.toString(), StoreAccounts.read(app, Store.GOG).toString())
            assertTrue(marker.isFile)
        } finally {
            staging.deleteRecursively()
        }
        StoreAccounts.encryptAll(app)
        assertTrue(CredentialCipher.isEnvelope(JSONObject(destination.readText())))
    }

    @Test fun replacingARecordPublishesTheNewEncryptedContents() {
        StoreAccounts.write(app, Store.EPIC, creds)
        val next = JSONObject().put("access_token", "replacement")
        StoreAccounts.write(app, Store.EPIC, next)
        assertEquals(next.toString(), StoreAccounts.read(app, Store.EPIC).toString())
        assertTrue(CredentialCipher.isEnvelope(JSONObject(file(Store.EPIC).readText())))
    }

    @Test fun aPlainFileFromAnEarlierBuildIsSealedAndStaysSignedIn() {
        for (store in Store.entries) file(store).writeText(creds.toString())
        File(file(Store.GOG).path + ".tmp").writeText(creds.toString())

        StoreAccounts.encryptAll(app)

        for (store in Store.entries) {
            val text = file(store).readText()
            assertTrue(store.id, CredentialCipher.isEnvelope(JSONObject(text)))
            assertFalse(store.id, text.contains("secret"))
            assertEquals(store.id, creds.toString(), StoreAccounts.read(app, store).toString())
        }
        assertFalse(File(file(Store.GOG).path + ".tmp").exists())
    }

    @Test fun aTamperedFileReadsAsSignedOutAndIsDeleted() {
        StoreAccounts.write(app, Store.GOG, creds)
        val envelope = JSONObject(file(Store.GOG).readText())
        val ct = android.util.Base64.decode(envelope.getString("ct"), android.util.Base64.NO_WRAP)
        ct[0] = (ct[0].toInt() xor 1).toByte()
        file(Store.GOG).writeText(envelope.put("ct", android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP)).toString())

        assertNull(StoreAccounts.read(app, Store.GOG))
        assertNull(StoreAccounts.signedInAs(app, Store.GOG))
        assertFalse(file(Store.GOG).exists())
    }

    @Test fun aFileSealedUnderALostKeyReadsAsSignedOutAndIsDeleted() {
        StoreAccounts.write(app, Store.AMAZON, creds)
        val other = newKey()
        StoreAccounts.keys = CredentialCipher.KeyProvider { other }
        assertNull(StoreAccounts.read(app, Store.AMAZON))
        assertFalse(file(Store.AMAZON).exists())
    }

    @Test fun garbageReadsAsSignedOut() {
        file(Store.EPIC).writeText("{\"v\":1,\"alg\":\"AES/GCM\",\"iv\":\"!!\",\"ct\":\"??\"}")
        assertNull(StoreAccounts.read(app, Store.EPIC))
        file(Store.EPIC).writeText("not json")
        assertNull(StoreAccounts.read(app, Store.EPIC))
    }

    @Test fun originalPackageKeepsLegacyFallbackAndTheNextStartSealsIt() {
        val context = object : android.content.ContextWrapper(app) {
            override fun getPackageName(): String = "com.droiddeck.launcher"
        }
        StoreAccounts.keys = broken
        StoreAccounts.write(context, Store.EPIC, creds)
        assertEquals(creds.toString(), file(Store.EPIC).readText())
        assertEquals(creds.toString(), StoreAccounts.read(context, Store.EPIC).toString())
        assertTrue(StoreAccounts.keystoreFailed)

        StoreAccounts.keys = fake
        StoreAccounts.keystoreFailed = false
        StoreAccounts.encryptAll(context)
        assertTrue(CredentialCipher.isEnvelope(JSONObject(file(Store.EPIC).readText())))
        assertEquals(creds.toString(), StoreAccounts.read(context, Store.EPIC).toString())
    }

    private fun independentContext(): android.content.Context =
        object : android.content.ContextWrapper(app) {
            override fun getPackageName(): String = "com.droiddeck.launcher.ai"
        }

    @Test fun independentLegacyMigrationRetriesAfterKeystoreRecovery() {
        val context = independentContext()
        val destination = StoreAccounts.credentialsFile(context, Store.GOG)
        destination.writeText(creds.toString())
        StoreAccounts.keys = broken
        assertEquals(creds.toString(), StoreAccounts.read(context, Store.GOG).toString())
        assertEquals(creds.toString(), destination.readText())
        assertTrue(StoreAccounts.keystoreFailed)
        StoreAccounts.keys = fake
        // Do not reset keystoreFailed: a later read in the same process must retry.
        assertEquals(creds.toString(), StoreAccounts.read(context, Store.GOG).toString())
        assertTrue(CredentialCipher.isEnvelope(JSONObject(destination.readText())))
        assertFalse(destination.readText().contains("AT-secret"))
        assertFalse(File(destination.path + ".tmp").exists())
    }

    @Test fun independentPackageNeverWritesNewPlaintextCredentials() {
        val context = independentContext()
        StoreAccounts.keys = broken
        for (store in Store.entries) {
            org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                StoreAccounts.write(context, store, creds)
            }
            assertFalse(store.id, StoreAccounts.credentialsFile(context, store).exists())
        }
        StoreAccounts.keys = fake
        for (store in Store.entries) {
            StoreAccounts.write(context, store, creds)
            assertTrue(store.id, CredentialCipher.isEnvelope(
                JSONObject(StoreAccounts.credentialsFile(context, store).readText())))
            assertEquals(store.id, creds.toString(), StoreAccounts.read(context, store).toString())
        }
    }

    @Test fun independentFailedReplacementPreservesExistingEncryptedRecord() {
        val context = independentContext()
        StoreAccounts.write(context, Store.EPIC, creds)
        val destination = StoreAccounts.credentialsFile(context, Store.EPIC)
        val before = destination.readText()
        StoreAccounts.keys = broken
        val next = JSONObject().put("access_token", "replacement")
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            StoreAccounts.write(context, Store.EPIC, next)
        }
        assertEquals(before, destination.readText())
        assertFalse(File(destination.path + ".tmp").exists())
        StoreAccounts.keys = fake
        assertEquals(creds.toString(), StoreAccounts.read(context, Store.EPIC).toString())
        StoreAccounts.write(context, Store.EPIC, next)
        assertEquals(next.toString(), StoreAccounts.read(context, Store.EPIC).toString())
    }

    @Test fun epicFailedRotatedTokenSaveKeepsPreviousRecord() {
        val context = object : android.content.ContextWrapper(app) {
            override fun getPackageName(): String = "com.droiddeck.launcher.ai"
            override fun getApplicationContext(): android.content.Context = this
        }
        StoreAccounts.write(context, Store.EPIC, creds)
        val destination = StoreAccounts.credentialsFile(context, Store.EPIC)
        val before = destination.readText()
        StoreAccounts.keys = object : CredentialCipher.KeyProvider {
            override fun key(): SecretKey = throw java.security.KeyStoreException("synthetic write failure")
            override fun existing(): SecretKey = key
        }
        val rotated = com.droiddeck.launcher.stores.epic.EpicCredentialStore.TokenResult(
            "synthetic-new-access", "synthetic-new-refresh", null, null, 1_900_000_000_001L)
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            com.droiddeck.launcher.stores.epic.EpicCredentialStore.save(context, rotated)
        }
        assertEquals(before, destination.readText())
        assertFalse(File(destination.path + ".tmp").exists())
        StoreAccounts.keys = fake
        val retained = com.droiddeck.launcher.stores.epic.EpicCredentialStore.load(context)!!
        assertEquals(creds.getString("access_token"), retained.accessToken)
        assertEquals(creds.getString("refresh_token"), retained.refreshToken)
        com.droiddeck.launcher.stores.epic.EpicCredentialStore.save(context, rotated)
        val updated = com.droiddeck.launcher.stores.epic.EpicCredentialStore.load(context)!!
        assertEquals("synthetic-new-access", updated.accessToken)
        assertEquals("synthetic-new-refresh", updated.refreshToken)
        assertEquals(creds.getString("account_id"), updated.accountId)
        assertTrue(CredentialCipher.isEnvelope(JSONObject(destination.readText())))
    }

    @Test fun amazonFailedSignInSaveKeepsPreviousRecord() {
        val context = object : android.content.ContextWrapper(app) {
            override fun getPackageName(): String = "com.droiddeck.launcher.ai"
            override fun getApplicationContext(): android.content.Context = this
        }
        val initial = JSONObject().put("access_token", "synthetic-old-access")
            .put("refresh_token", "synthetic-old-refresh").put("device_serial", "synthetic-old-device")
            .put("client_id", "synthetic-old-client").put("expires_at", 1_900_000_000_000L)
        val replacement = JSONObject().put("access_token", "synthetic-new-access")
            .put("refresh_token", "synthetic-new-refresh").put("device_serial", "synthetic-new-device")
            .put("client_id", "synthetic-new-client").put("expires_at", 1_900_000_000_001L)
        val destination = StoreAccounts.credentialsFile(context, Store.AMAZON)
        StoreAccounts.keys = broken
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            com.droiddeck.launcher.stores.amazon.AmazonCredentialStore.saveSignIn(context, initial)
        }
        assertFalse(destination.exists())
        StoreAccounts.keys = fake
        com.droiddeck.launcher.stores.amazon.AmazonCredentialStore.saveSignIn(context, initial)
        val before = destination.readText()
        StoreAccounts.keys = broken
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            com.droiddeck.launcher.stores.amazon.AmazonCredentialStore.saveSignIn(context, replacement)
        }
        assertEquals(before, destination.readText())
        assertFalse(File(destination.path + ".tmp").exists())
        StoreAccounts.keys = fake
        val retained = com.droiddeck.launcher.stores.amazon.AmazonCredentialStore.load(context)!!
        assertEquals("synthetic-old-access", retained.accessToken)
        assertEquals("synthetic-old-refresh", retained.refreshToken)
        com.droiddeck.launcher.stores.amazon.AmazonCredentialStore.saveSignIn(context, replacement)
        val updated = com.droiddeck.launcher.stores.amazon.AmazonCredentialStore.load(context)!!
        assertEquals("synthetic-new-access", updated.accessToken)
        assertEquals("synthetic-new-refresh", updated.refreshToken)
        assertEquals("synthetic-new-device", updated.deviceSerial)
        assertEquals("synthetic-new-client", updated.clientId)
        assertTrue(CredentialCipher.isEnvelope(JSONObject(destination.readText())))
    }

    @Test fun xboxNeverFallsBackToPlaintextWhenKeystoreFails() {
        StoreAccounts.keys = broken
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            StoreAccounts.write(app, Store.XBOX, JSONObject().put("username", "test@example.test").put("slots", JSONObject().put("user-tokens", "synthetic-secret")))
        }
        assertFalse(file(Store.XBOX).exists())
        StoreAccounts.keys = fake
        StoreAccounts.write(app, Store.XBOX, creds)
        assertTrue(CredentialCipher.isEnvelope(JSONObject(file(Store.XBOX).readText())))
    }

    @Test fun xboxUsernameAndBackendSlotsAreEncryptedTogether() {
        val xbox = JSONObject().put("username", "test@example.test").put("slots", JSONObject().put("user-tokens", "synthetic-secret"))
        StoreAccounts.write(app, Store.XBOX, xbox)
        assertFalse(file(Store.XBOX).readText().contains("synthetic-secret"))
        assertFalse(file(Store.XBOX).readText().contains("test@example.test"))
        assertEquals("test@example.test", StoreAccounts.signedInAs(app, Store.XBOX))
    }

    @Test fun xboxShowsTheGamertagElseAMaskedEmail() {
        StoreAccounts.write(app, Store.XBOX, JSONObject().put("username", "player@example.test"))
        assertEquals("p•••@example.test", StoreAccounts.displayName(app, Store.XBOX))
        StoreAccounts.write(app, Store.XBOX, JSONObject().put("username", "player@example.test").put("gamertag", "Some Gamertag"))
        assertEquals("Some Gamertag", StoreAccounts.displayName(app, Store.XBOX))
        assertEquals("player@example.test", StoreAccounts.signedInAs(app, Store.XBOX))
        StoreAccounts.write(app, Store.EPIC, creds)
        assertEquals("Someone", StoreAccounts.displayName(app, Store.EPIC))
        assertEquals("n•••", StoreAccounts.maskEmail("nickname"))
    }

    @Test fun xboxDisplayNameDoesNotRevealEmailWhenCredentialsAreTemporarilyUnavailable() {
        StoreAccounts.write(app, Store.XBOX, JSONObject().put("username", "player@example.test"))
        StoreAccounts.keys = Flaky(key, 1) { java.security.ProviderException("busy") }
        assertEquals(Store.XBOX.label, StoreAccounts.displayName(app, Store.XBOX))
        assertTrue(StoreAccounts.isUnavailable(Store.XBOX))
        assertTrue(file(Store.XBOX).exists())
    }

    @Test fun signOutRemovesTheFile() {
        StoreAccounts.write(app, Store.GOG, creds)
        StoreAccounts.clear(app, Store.GOG)
        assertFalse(file(Store.GOG).exists())
        assertNull(StoreAccounts.read(app, Store.GOG))
    }

    private class Flaky(private val key: SecretKey, var failures: Int, private val error: () -> Exception) : CredentialCipher.KeyProvider {
        override fun key(): SecretKey = key
        override fun existing(): SecretKey { if (failures > 0) { failures--; throw error() }; return key }
    }

    @Test fun aTransientKeystoreFailureKeepsTheFileAndALaterReadSucceeds() {
        StoreAccounts.write(app, Store.EPIC, creds)
        val sealed = file(Store.EPIC).readText()
        for (error in listOf<() -> Exception>(
            { java.security.ProviderException("busy") },
            { java.security.KeyStoreException("keystore down") },
            { java.security.InvalidKeyException("not now") },
            { java.io.IOException("read") },
        )) {
            StoreAccounts.keys = Flaky(key, 1, error)
            assertNull(StoreAccounts.read(app, Store.EPIC))
            assertTrue(StoreAccounts.isUnavailable(Store.EPIC))
            assertEquals(sealed, file(Store.EPIC).readText())
            assertEquals("Epic sign-in could not be read: try again.", StoresState.notSignedInLine(Store.EPIC))

            assertEquals(creds.toString(), StoreAccounts.read(app, Store.EPIC).toString())
            assertFalse(StoreAccounts.isUnavailable(Store.EPIC))
            assertEquals("Someone", StoreAccounts.signedInAs(app, Store.EPIC))
            assertEquals("Epic session expired: sign in again.", StoresState.notSignedInLine(Store.EPIC))
        }
    }

    @Test fun signedInAsKeepsTheStoreWhileItsSignInIsUnavailable() {
        StoreAccounts.write(app, Store.GOG, creds)
        StoreAccounts.keys = Flaky(key, 5) { java.security.ProviderException("busy") }
        assertEquals("GOG", StoreAccounts.signedInAs(app, Store.GOG))
        assertTrue(file(Store.GOG).exists())
    }

    @Test fun aKeyGoneFromTheKeystoreReadsAsSignedOutAndIsDeleted() {
        StoreAccounts.write(app, Store.AMAZON, creds)
        StoreAccounts.keys = object : CredentialCipher.KeyProvider {
            override fun key(): SecretKey = newKey()
            override fun existing(): SecretKey = throw CredentialCipher.KeyMissing()
        }
        assertNull(StoreAccounts.read(app, Store.AMAZON))
        assertFalse(StoreAccounts.isUnavailable(Store.AMAZON))
        assertFalse(file(Store.AMAZON).exists())
    }

    @Test
    fun teeEnvelopesUseTheCurrentKeyAndOlderOnesTheLegacyKey() {
        val legacy = SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val keys = object : CredentialCipher.KeyProvider {
            override fun key(): SecretKey = key
            override fun legacy(): SecretKey = legacy
            override val version: Int get() = CredentialCipher.VERSION_TEE
        }
        val old = CredentialCipher.seal("old", CredentialCipher.KeyProvider { legacy })
        assertEquals(CredentialCipher.VERSION, old.getInt("v"))
        assertEquals("old", CredentialCipher.open(old, keys))
        val new = CredentialCipher.seal("new", keys)
        assertEquals(CredentialCipher.VERSION_TEE, new.getInt("v"))
        assertEquals("new", CredentialCipher.open(new, keys))
    }
}
