package com.droiddeck.launcher.files

import android.Manifest
import android.app.Application
import android.content.pm.ProviderInfo
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AppFilesProviderRemovalTest {
    @Test fun removalRequiresTheImmediateParent() {
        val context = RuntimeEnvironment.getApplication()
        val provider = AppFilesProvider()
        provider.attachInfo(context, ProviderInfo().apply {
            authority = context.packageName + ".test.documents"
            exported = true
            grantUriPermissions = true
            readPermission = Manifest.permission.MANAGE_DOCUMENTS
            writePermission = Manifest.permission.MANAGE_DOCUMENTS
        })
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "provider").toFile()
        try {
            val parent = File(root, "games").apply { assertTrue(mkdir()) }
            val sibling = File(root, "other").apply { assertTrue(mkdir()) }
            val document = File(parent, "settings.ini").apply { writeText("keep") }

            for (incorrectParent in listOf(sibling, root)) {
                assertThrows(FileNotFoundException::class.java) {
                    provider.removeDocument(document.path, incorrectParent.path)
                }
                assertEquals("keep", document.readText())
            }
            provider.removeDocument(document.path, parent.path)
            assertFalse(document.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
