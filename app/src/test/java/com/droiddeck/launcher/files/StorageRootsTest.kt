package com.droiddeck.launcher.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageRootsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun emulatedRootRequiresACompletePathSegment() {
        assertTrue(StorageRoots.isEmulated(File("/storage/emulated")))
        assertTrue(StorageRoots.isEmulated(File("/storage/emulated/0")))
        assertFalse(StorageRoots.isEmulated(File("/storage/emulated-backup")))
        assertFalse(StorageRoots.isEmulated(File("/storage/emulated2/0")))
    }

    @Test fun canonicalContainmentRejectsSiblingPrefixesAndUnresolvedPaths() {
        val root = tmp.newFolder("volume")
        val child = File(root, "child")
        val sibling = tmp.newFolder("volume-other")
        assertTrue(StorageRoots.isWithin(root, root))
        assertTrue(StorageRoots.isWithin(child, root))
        assertFalse(StorageRoots.isWithin(sibling, root))
        val unreadableChild = object : File(child.absolutePath) {
            override fun getCanonicalPath(): String = throw IOException("unavailable")
        }
        val unreadableRoot = object : File(root.absolutePath) {
            override fun getCanonicalPath(): String = throw SecurityException("unavailable")
        }
        assertFalse(StorageRoots.isWithin(unreadableChild, root))
        assertFalse(StorageRoots.isWithin(child, unreadableRoot))
    }

    @Test fun canonicalContainmentDoesNotFollowAnAliasOutsideTheVolume() {
        val root = tmp.newFolder("volume")
        val outside = tmp.newFolder("outside")
        val alias = File(root, "alias")
        assumeTrue(runCatching { Files.createSymbolicLink(alias.toPath(), outside.toPath()) }.isSuccess)
        assertFalse(StorageRoots.isWithin(alias, root))
    }

    @Test fun usbAndSdMountsAreFound() {
        val mounts = """
            /dev/fuse /mnt/user/0/emulated fuse rw,nosuid,nodev 0 0
            /dev/block/vold/public:8,1 /mnt/media_rw/A1B2-C3D4 vfat rw,dirsync 0 0
            /mnt/media_rw/A1B2-C3D4 /storage/A1B2-C3D4 fuse rw,nosuid,nodev 0 0
            /dev/block/vold/public:179,65 /mnt/media_rw/9C33-1A2B exfat rw,dirsync 0 0
            /mnt/media_rw/9C33-1A2B /storage/9C33-1A2B fuse rw,nosuid,nodev 0 0
            /dev/block/dm-5 /data ext4 rw,seclabel 0 0
        """.trimIndent()

        val points = StorageRoots.parseExternalMounts(mounts).map { it.path }

        assertTrue(points.contains("/storage/A1B2-C3D4"))
        assertTrue(points.contains("/storage/9C33-1A2B"))
        assertTrue(points.contains("/mnt/media_rw/A1B2-C3D4"))
    }

    @Test fun voldLocationsCountWhateverTheFstypeIs() {
        val mounts = """
            /dev/block/sda1 /storage/0D19-CC0A fuse rw,nosuid,nodev 0 0
            /dev/block/sda1 /mnt/media_rw/0D19-CC0A exfat rw,dirsync 0 0
        """.trimIndent()

        val points = StorageRoots.parseExternalMounts(mounts).map { it.path }

        assertTrue(points.contains("/storage/0D19-CC0A"))
        assertTrue(points.contains("/mnt/media_rw/0D19-CC0A"))
    }

    @Test fun usbMountsDirectlyUnderMntAreFound() {
        val mounts = """
            /dev/block/sda1 /mnt/usb_storage exfat rw,dirsync 0 0
            tmpfs /mnt/media_rw tmpfs rw,seclabel 0 0
            /dev/fuse /mnt/user/0/emulated fuse rw,nosuid,nodev 0 0
        """.trimIndent()

        val points = StorageRoots.parseExternalMounts(mounts).map { it.path }

        assertTrue(points.contains("/mnt/usb_storage"))
        assertEquals(1, points.size)
    }

    @Test fun emulatedAndSystemMountsAreIgnored() {
        val mounts = """
            /dev/fuse /mnt/user/0/emulated fuse rw,nosuid,nodev 0 0
            /mnt/media_rw/emulated /storage/emulated sdcardfs rw,nosuid,nodev 0 0
            tmpfs /storage/self tmpfs rw,seclabel 0 0
            overlay /system ext4 ro,seclabel 0 0
            /dev/block/sda1 /data ext4 rw,seclabel 0 0
        """.trimIndent()

        assertEquals(emptyList<String>(), StorageRoots.parseExternalMounts(mounts).map { it.path })
    }

    @Test fun escapedSpacesAndNtfsAreHandled() {
        val mounts = "/dev/block/vold/public:8,1 /mnt/media_rw/My\\040USB ntfs rw,dirsync 0 0\n" +
            "/mnt/media_rw/My\\040USB /storage/My\\040USB fuse rw,nosuid,nodev 0 0\n"

        val points = StorageRoots.parseExternalMounts(mounts).map { it.path }

        assertTrue(points.contains("/mnt/media_rw/My USB"))
        assertTrue(points.contains("/storage/My USB"))
    }
}
