package com.droiddeck.launcher.files

import android.Manifest
import android.app.Application
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Root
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
    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun provider(packageId: String): AppFilesProvider {
        val context = object : ContextWrapper(app) {
            override fun getPackageName() = packageId
        }
        return AppFilesProvider().apply {
            attachInfo(context, ProviderInfo().apply {
                authority = packageId + ".test.documents"
                exported = true
                grantUriPermissions = true
                readPermission = Manifest.permission.MANAGE_DOCUMENTS
                writePermission = Manifest.permission.MANAGE_DOCUMENTS
            })
        }
    }

    private fun root(provider: AppFilesProvider): File =
        provider.queryRoots(null).use {
            assertTrue(it.moveToFirst())
            File(it.getString(it.getColumnIndexOrThrow(Root.COLUMN_DOCUMENT_ID)))
        }

    @Test fun independentPickerSharesOnlySelectedFolderContents() {
        val provider = provider("com.droiddeck.launcher.ai")
        val folder = root(provider)
        assertEquals(File(app.dataDir, "shared-documents"), folder)
        val id = provider.createDocument(folder.path, "text/plain", "note.txt")
        ParcelFileDescriptor.AutoCloseOutputStream(provider.openDocument(id, "w", null)).use {
            it.write("shared".toByteArray())
        }
        ParcelFileDescriptor.AutoCloseInputStream(provider.openDocument(id, "r", null)).use {
            assertEquals("shared", it.bufferedReader().readText())
        }
        val privateFile = File(app.filesDir, "private-note.txt").apply { writeText("private") }
        for (oldId in listOf(app.dataDir.path, privateFile.path)) {
            assertThrows(FileNotFoundException::class.java) { provider.queryDocument(oldId, null) }
            assertFalse(provider.isChildDocument(oldId, id))
        }
        assertThrows(FileNotFoundException::class.java) { provider.openDocument(privateFile.path, "rw", null) }
        provider.querySearchDocuments("shared-documents", "note", null).use { assertEquals(1, it.count) }
        provider.querySearchDocuments("app", "note", null).use { assertEquals(0, it.count) }
        assertEquals("private", privateFile.readText())
    }

    @Test fun redirectedShareFolderIsUnavailable() {
        val path = File(app.dataDir, "shared-documents").toPath()
        Files.createSymbolicLink(path, app.filesDir.toPath())
        val provider = provider("com.droiddeck.launcher.ai")
        provider.queryRoots(null).use { assertEquals(0, it.count) }
        assertThrows(FileNotFoundException::class.java) { provider.queryDocument(path.toString(), null) }
    }

    @Test fun originalPackageKeepsItsDocumentRoot() {
        assertEquals(app.dataDir, root(provider("com.droiddeck.launcher")))
    }

    @Test fun removalRequiresTheImmediateParent() {
        val provider = provider("com.droiddeck.launcher.ai")
        val root = Files.createTempDirectory(root(provider).toPath(), "provider").toFile()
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
