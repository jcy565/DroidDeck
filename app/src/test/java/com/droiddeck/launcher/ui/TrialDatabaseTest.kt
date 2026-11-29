package com.droiddeck.launcher.ui

import android.content.ContentValues
import android.content.Context
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class TrialDatabaseTest {
    private lateinit var context: Context
    private val name = "trial-regression.db"

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(name)
    }

    @After fun cleanup() {
        context.deleteDatabase(name)
    }

    private fun values(fps: Double = 40.0, driver: String = "Turnip A") = ContentValues().apply {
        put("game", "steam:1")
        put("model", "device")
        put("scene", "menu")
        put("width", 1280)
        put("height", 720)
        put("recorded", 1L)
        put("frames", 400)
        put("fps", fps)
        put("p95", 25.0)
        put("gpu", "Adreno")
        put("driver", driver)
        put("proton", "GE A")
        put("coverage_version", 1)
    }

    @Test fun realHelperMigratesAllLegacyVersionsAndPreservesRecords() {
        for (version in 1..3) {
            context.deleteDatabase(name)
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                val sceneColumn = if (version >= 2) "scene TEXT," else ""
                val coverageColumn = if (version == 3) ", coverage_version INTEGER NOT NULL DEFAULT 0" else ""
                db.execSQL("""CREATE TABLE trial (id INTEGER PRIMARY KEY, game TEXT NOT NULL,
                    model TEXT NOT NULL, $sceneColumn gpu TEXT, driver TEXT, proton TEXT, width INTEGER, height INTEGER,
                    recorded INTEGER NOT NULL, frames INTEGER NOT NULL, fps REAL NOT NULL, p95 REAL NOT NULL$coverageColumn)""")
                val legacy = values(900.0).apply {
                    if (version < 3) remove("coverage_version")
                    if (version == 1) remove("scene")
                }
                db.insertOrThrow("trial", null, legacy)
                db.version = version
            }
            val history = TrialDatabase(context, name)
            try {
                assertTrue(history.record(values()).contains("첫 검증된 측정"))
                val report = history.record(values(60.0, "Turnip B"))
                assertTrue(report.contains("40.0 FPS"))
                assertTrue(report.contains("60.0 FPS"))
                assertTrue(report.contains("Turnip A"))
                assertTrue(report.contains("Turnip B"))
                assertFalse(report.contains("900.0 FPS"))
                assertEquals(4, history.writableDatabase.version)
                history.writableDatabase.rawQuery("SELECT coverage_version FROM trial ORDER BY id", null).use {
                    val versions = mutableListOf<Int>()
                    while (it.moveToNext()) versions.add(it.getInt(0))
                    assertEquals(listOf(if (version == 3) 1 else 0, 1, 1), versions)
                }
            } finally {
                history.close()
            }
        }
    }

    @Test fun differentSystemBuildIsRetainedButNotCompared() {
        TrialDatabase(context, name).use { history ->
            history.record(values(42.0))
            history.writableDatabase.execSQL("UPDATE trial SET os_build='different-system-build'")
            val first = history.record(values(55.0))
            assertTrue(first.contains("첫 검증된 측정"))
            assertFalse(first.contains("42.0 FPS"))
            assertTrue(history.record(values(60.0)).contains("55.0 FPS"))
        }
    }

    @Test fun invalidRecordCannotBecomeComparisonBaseline() {
        val history = TrialDatabase(context, name)
        try {
            history.record(values())
            val invalid = listOf(
                values().apply { put("coverage_version", 0) },
                values().apply { put("frames", 1) },
                values().apply { put("frames", 20_001) },
                values().apply { put("recorded", 0L) },
                values().apply { put("width", 0) },
                values().apply { put("scene", " ") },
                values().apply { put("p95", Double.NaN) },
                values().apply { remove("fps") },
                values(0.0)
            )
            for (bad in invalid) assertThrows(IllegalArgumentException::class.java) { history.record(bad) }
            history.writableDatabase.rawQuery("SELECT COUNT(*) FROM trial", null).use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
            assertTrue(history.record(values(60.0)).contains("40.0 FPS"))
        } finally {
            history.close()
        }
    }
}
