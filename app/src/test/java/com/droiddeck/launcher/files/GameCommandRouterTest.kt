package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class GameCommandRouterTest {
    private val files = listOf("logs/session.log", "data/items.json", "config/GameUserSettings.ini", "lang/strings.properties")

    @Test fun koreanCommandsChooseCompatibleTools() {
        assertEquals(GameCommandRouter.Task.TRANSLATE, GameCommandRouter.route("한글 패치 만들어줘", files).task)
        assertEquals(listOf("lang/strings.properties"), GameCommandRouter.route("한국어 번역", files).candidates)
        assertEquals(GameCommandRouter.Task.MOD, GameCommandRouter.route("아이템 가격을 바꾸는 모드 만들어줘", files).task)
        assertEquals(listOf("config/GameUserSettings.ini"), GameCommandRouter.route("30 FPS 최적화", files).candidates)
        assertEquals(listOf("logs/session.log"), GameCommandRouter.route("게임이 튕기는 오류 분석", files).candidates)
    }

    @Test fun explicitFilenameNarrowsCandidates() {
        val route = GameCommandRouter.route("items.json 모드 제작", files)
        assertEquals(listOf("data/items.json"), route.candidates)
    }

    @Test fun multipleFilesAreNotGuessedOrCreated() {
        val route = GameCommandRouter.route("모드 제작", files)
        assertEquals(2, route.candidates.size)
        assertTrue(GameCommandRouter.route("한글 패치", listOf("game.exe")).candidates.isEmpty())
    }

    @Test fun unknownCommandUsesReadOnlyAnalysis() {
        assertEquals(GameCommandRouter.Task.ANALYZE, GameCommandRouter.route("이 파일 설명해줘", files).task)
    }

    @Test fun namedIncompatibleFileDoesNotSelectUnrelatedFile() {
        assertTrue(GameCommandRouter.route("items.json 한글 패치", files).candidates.isEmpty())
    }

    @Test fun crashTakesPriorityOverModOrTranslationKeywords() {
        assertEquals(GameCommandRouter.Task.DIAGNOSE, GameCommandRouter.route("한글 패치 모드 오류 해결", files).task)
    }

    @Test fun manualTaskChoiceOverridesHeuristic() {
        val route = GameCommandRouter.route("밸런스 모드", files, GameCommandRouter.Task.ANALYZE)
        assertEquals(GameCommandRouter.Task.ANALYZE, route.task)
        assertTrue(route.candidates.contains("logs/session.log"))
    }

    @Test fun restoreChoosesOnlyTheNamedProject() {
        val targets = files + "alternate/items.json"
        val plan = GameCommandRouter.route("data/items.json 모드 되돌려줘", targets)
        assertEquals(GameCommandRouter.Task.RESTORE, plan.task)
        assertEquals(listOf("data/items.json"), plan.candidates)
        assertEquals(2, GameCommandRouter.route("items.json 복원", targets).candidates.size)
        assertTrue(GameCommandRouter.route("session.log 복원", targets).candidates.isEmpty())
        assertEquals(GameCommandRouter.Task.RESTORE, GameCommandRouter.route("한글 패치 제거", files).task)
    }

    @Test fun missingExplicitTargetsNeverFallBack() {
        assertTrue(GameCommandRouter.route("missing.json 모드", files).candidates.isEmpty())
        assertTrue(GameCommandRouter.route("missing/items.json 모드", files).candidates.isEmpty())
        assertTrue(GameCommandRouter.route("items.json.bak 복원", files).candidates.isEmpty())
    }

    @Test fun filenameBoundariesAvoidSimilarNames() {
        val targets = files + "data/old-items.json"
        assertEquals(listOf("data/old-items.json"), GameCommandRouter.route("old-items.json 모드", targets).candidates)
        assertEquals(listOf("data/items.json"), GameCommandRouter.route("items.json 모드", targets).candidates)
    }

    @Test fun windowsPathsAndKoreanParticlesResolveExistingTargets() {
        val targets = files + "alternate/items.json"
        assertEquals(listOf("data/items.json"), GameCommandRouter.route("data\\items.json을 복원해줘", targets).candidates)
        assertEquals(listOf("config/GameUserSettings.ini"), GameCommandRouter.route("GameUserSettings.ini를 최적화", targets).candidates)
    }
}
