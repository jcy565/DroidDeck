package com.droiddeck.launcher.files

import com.droiddeck.launcher.core.GameResolution.Fixed
import org.junit.Assert.*
import org.junit.Test

class GameRenderRollbackTest {
    private val hd = Fixed(1280, 720)
    private val full = Fixed(1920, 1080)

    private class Store(before: Fixed, var backup: Fixed?) {
        var saved = before
        var guest = before
        var failPublish = false
        var failRollbackVerification = false

        fun saveBackup() { backup = saved }
        fun removeBackup() { backup = null }
        fun write(size: Fixed) {
            saved = size
            if (failPublish) {
                failPublish = false
                error("guest publication failed")
            }
            guest = size
        }
        fun verify(size: Fixed) {
            check(!failRollbackVerification && saved == size && guest == size)
        }
        fun commit(plan: GameRenderReview.Plan) = GameRenderReview.commit(
            plan, ::saveBackup, ::removeBackup, ::write, ::verify,
        )
    }

    @Test fun verifiedFirstRollbackDiscardsOnlyTheNewBackupAndLetsTheUserRetry() {
        val io = Store(full, null).apply { failPublish = true }
        val plan = GameRenderReview.Plan("292030", full, hd, false)
        val failure = assertThrows(IllegalStateException::class.java) { io.commit(plan) }
        assertEquals("guest publication failed", failure.message)
        assertEquals(full, io.saved)
        assertEquals(full, io.guest)
        assertNull(io.backup)
        io.commit(plan)
        assertEquals(full, io.backup)
        assertEquals(hd, io.guest)
    }

    @Test fun unsuccessfulRollbackVerificationKeepsBackupAndOriginalError() {
        val io = Store(full, null).apply {
            failPublish = true
            failRollbackVerification = true
        }
        val plan = GameRenderReview.Plan("292030", full, hd, false)
        val failure = assertThrows(IllegalStateException::class.java) { io.commit(plan) }
        assertEquals("guest publication failed", failure.message)
        assertEquals(1, failure.suppressed.size)
        assertEquals(full, io.backup)
    }

    @Test fun failedRestoreNeverDropsAnEarlierBackup() {
        val io = Store(hd, full).apply { failPublish = true }
        val plan = GameRenderReview.Plan("292030", hd, full, true)
        assertThrows(IllegalStateException::class.java) { io.commit(plan) }
        assertEquals(hd, io.saved)
        assertEquals(hd, io.guest)
        assertEquals(full, io.backup)
        io.commit(plan)
        assertEquals(full, io.guest)
        assertNull(io.backup)
    }
}
