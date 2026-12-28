package com.droiddeck.launcher.files

import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale
import org.json.JSONObject
import org.json.JSONTokener

/** A bounded, read-only inventory across file formats, never a lookup by game name.
 * Only known graphics scalar fields reach the local model; files and other fields never do.
 * A file's existence does not prove it is the currently active graphics configuration.
 */
internal object GraphicsInventory {
    private const val MAX_BYTES = 24000
    private const val MAX_VISITS = 4000
    private const val MAX_FILES = 32
    private const val MAX_FIELDS = 80
    private val extensions = setOf("ini", "cfg", "json", "sjson", "settings")
    private val sensitive = Regex("(?i)^(?:save|saves|savegames|userdata|profiles?|credentials?|accounts?|auth|tokens?|cache|logs?|registry|system32|windows|screenshots?|mods?|backup|backups)$")
    private val privateName = Regex("(?i)save|credential|secret|token|password|cookie|account|license|private|login|auth|registry|keychain|anticheat")
    private val candidate = Regex("(?i)(?:graphics|graphic|video|display|render|quality|settings|config).*")
    private val userSettingsNames = setOf("user.settings", "dx11user.settings", "dx12user.settings")
    private val graphicsSections = setOf("graphics", "video", "display", "rendering", "renderer")
    // The renderer settings grammar uses exact hierarchical sections. Generic
    // scalar names do not authorize lookalikes, capability/driver switches or
    // unknown quality enums. Only these well-typed, observable values are offered.
    private val settingsHeavyEffects = setOf("rendering/rt/enablert","rendering/rt/enablertradiance",
        "rendering/rt/rtaoenabled","rendering/rt/pathtracer/ptenable",
        "rendering/ssrenabled","rendering/shadows/screenshadows")
    // Recognized renderer resource/distance observations. An exact scoped key and numeric value
    // are evidence of a setting, not evidence of its legal domain or effective runtime value.
    // Keep these read-only until a supported range and actual application are validated.
    private val observedDetails = setOf(
        "rendering/grassdensity", "rendering/maxtexturesize", "rendering/texturememorybudget",
        "rendering/textureinflightcountbudget", "rendering/textureinflightcountbudgetloadingmode",
        "rendering/texturestreamingdistancelimitsq",
        "rendering/texturestreamingcharacterdistancelimitsq", "rendering/texturestreamingheadsdistancelimitsq",
        "rendering/maxtextureanizotropy", "rendering/meshloddistancescale", "rendering/meshrenderingdistancescale",
        "rendering/terrainreadaheaddistance", "rendering/terrainscreenspaceerrorthreshold",
        "rendering/terrainscreenspaceerrorthresholdfar", "rendering/globaloceantesselationfactor",
        "rendering/cascadeshadowdistancescale0", "rendering/cascadeshadowdistancescale1",
        "rendering/cascadeshadowdistancescale2", "rendering/cascadeshadowdistancescale3",
        "rendering/decalsspawndistancecutoff", "rendering/decalschance",
        "rendering/speedtree/grassdistancescale", "rendering/speedtree/foliagedistancescale",
        "rendering/speedtree/foliageshadowdistancescale", "rendering/speedtree/srtgrassextrarange",
        "levelofdetail/decalshidedistance", "levelofdetail/dynamicdecalshidedistance",
        "levelofdetail/swarmhidedistance", "levelofdetail/stripehidedistance", "levelofdetail/dimmerhidedistance",
        "budget/terraintilemipdatabudget", "postprocess/motionblurintensity"
    )
    private val scopedSettingsKinds = mapOf(
        "viewport/vsync" to "toggle", "viewport/resolution" to "resolution_pair",
        "engine/limitfps" to "fps"
    ) + settingsHeavyEffects.associateWith { "toggle" } + observedDetails.associateWith { "observed_detail" }
    private val resolutionPair = Regex("""([0-9]{3,4})x([0-9]{3,4})""")
    private val quotedResolution = Regex("""^\s*(Resolution)\s*=\s*"([0-9]{3,4}x[0-9]{3,4})"\s*$""", RegexOption.IGNORE_CASE)
    private fun resolutionSize(value: String): Pair<Int,Int>? {
        val m = resolutionPair.matchEntire(value) ?: return null
        val w = m.groupValues[1].toInt()
        val h = m.groupValues[2].toInt()
        return (w to h).takeIf { w in 320..7680 && h in 200..4320 && w % 2 == 0 && h % 2 == 0 }
    }
    /** A split resolution is actionable only when both original dimensions
     * identify the same config section and snapshot and the new size preserves
     * the exact aspect ratio within the supported even-pixel bounds. */
    internal fun splitResolutionWidth(width: Field, height: Field, nextHeight: Int): Int? {
        if (width.kind != "width" || height.kind != "height" ||
            width.scope != height.scope || width.file != height.file || width.digest != height.digest ||
            width.key.substringBeforeLast('/', "") != height.key.substringBeforeLast('/', "")) return null
        val (w,h) = resolutionSize("${width.current}x${height.current}") ?: return null
        if (nextHeight !in 200..4320 || w * nextHeight % h != 0) return null
        val nextWidth = w * nextHeight / h
        return nextWidth.takeIf { resolutionSize("${it}x$nextHeight") != null }
    }
    private fun settingsAssignment(extension: String, section: String, line: String): MatchResult? =
        assignment(extension).matchEntire(line) ?: if (extension == "settings" &&
            section.equals("Viewport",true)) quotedResolution.matchEntire(line) else null
    internal fun isHeavyEffect(key: String) = heavy(key)
    private fun heavy(key: String) = leafKey(key) in heavyEffects || key.lowercase(Locale.ROOT) in settingsHeavyEffects
    private val scalar = Regex("(?i)(?:true|false|on|off|yes|no|[+-]?[0-9]{1,7}(?:\\.[0-9]{1,6})?)")
    private val assigned = Regex("""^\s*"?([A-Za-z][A-Za-z0-9_. -]{0,79})"?\s*=\s*(true|false|on|off|yes|no|[+-]?[0-9]{1,7}(?:\.[0-9]{1,6})?)\s*,?\s*$""", RegexOption.IGNORE_CASE)
    // Count every syntactically plausible assignment, even if its value is not a supported scalar.
    // Otherwise a second occurrence with a quoted value, comment or unsupported expression
    // could make the first occurrence look uniquely editable despite ambiguity.
    // SJSON scalar lines may have a trailing single-line comment. Keep the
    // scalar capture identical so rewriting never changes the comment.
    private val assignedSjson = Regex(assigned.pattern.removeSuffix("\\s*$") +
        """(?:[ \t]+//[^\r\n]*)?\s*$""", RegexOption.IGNORE_CASE)
    private fun assignment(extension: String) = if (extension == "sjson") assignedSjson else assigned
    private val assignmentKey = Regex("""^\s*"?([A-Za-z][A-Za-z0-9_. -]{0,79})"?\s*=""")
    private val unrealScope = "게임 전용 Unreal 사용자 그래픽 설정"
    // Official Unreal console variables and UGameUserSettings; common engine
    // fields, not a game-specific preset. Only observed, valid values are offered.
    private val unrealQuality = setOf("antialiasingquality","effectsquality","foliagequality",
        "globalilluminationquality","landscapequality","postprocessquality","reflectionquality",
        "shadingquality","shadowquality","texturequality","viewdistancequality")
    private fun unrealGroup(key: String) = key.substringAfterLast('/').lowercase(Locale.ROOT)
        .takeIf { it.startsWith("sg.") }?.removePrefix("sg.")
    private fun maxQuality(key: String) = if (unrealGroup(key) in unrealQuality) 4 else 5
    private fun unrealScale(key: String) = unrealGroup(key) == "resolutionquality"
    // Exact, observed Boolean names only. Do not infer unknown numeric upscaler
    // modes or edit an engine-specific enumeration based on a similarly named key.
    private val heavyEffects = setOf("raytracing","raytracingenabled","enableraytracing",
        "raytracedshadows","raytracedreflections","raytracedambientocclusion","raytracedglobalillumination",
        "rayshadows","rtshadows","rtreflections","rtambientocclusion","rtglobalillumination",
        "hairworks","hairworksenabled","enablehairworks","nvidiahairworks")
    private val fsrToggles = setOf("fsrenabled","enablefsr","fsr2enabled","enablefsr2","fsr3enabled","enablefsr3")
    private val otherUpscalerToggles = setOf("dlssenabled","enabledlss","xessenabled","enablexess")
    private fun leafKey(key: String) = normalized(key.substringAfterLast('/').substringAfterLast('.'))
    private val groups = mapOf(
        "shadowquality" to "quality", "shadowdetail" to "quality", "texturequality" to "quality",
        "texturedetail" to "quality", "effectsquality" to "quality", "postprocessquality" to "quality",
        "foliagequality" to "quality", "viewdistancequality" to "quality", "graphicsquality" to "quality",
        "antialiasingquality" to "quality", "reflectionquality" to "quality",
        "vsync" to "toggle", "busevsync" to "toggle", "verticalsync" to "toggle",
        "motionblur" to "toggle", "bloom" to "toggle", "ambientocclusion" to "toggle",
        "raytracing" to "toggle", "raytracingenabled" to "toggle", "shadows" to "toggle",
        "resolutionwidth" to "width", "resolutionx" to "width", "screenwidth" to "width", "resx" to "width",
        "resolutionheight" to "height", "resolutiony" to "height", "screenheight" to "height", "resy" to "height",
        "renderscale" to "scale", "resolutionscale" to "scale", "screenpercentage" to "scale",
        "framelimit" to "fps", "fpslimit" to "fps", "frameratelimit" to "fps", "maxfps" to "fps"
    ) + (heavyEffects + fsrToggles + otherUpscalerToggles).associateWith { "toggle" }

    data class Field(val id: Int, val scope: String, val file: String, val key: String, val current: String, val kind: String, val digest: String, val choices: List<String> = emptyList())
    // A file-level graphics preset may overwrite individually stored quality values.
    // Prefer concrete observed axes; a genuinely standalone preset remains eligible.
    internal fun overlapsIndividualQuality(field: Field, fields: List<Field>): Boolean =
        field.kind == "quality" && leafKey(field.key) == "graphicsquality" &&
            fields.any { it.id != field.id && it.scope == field.scope && it.file == field.file &&
                it.kind == "quality" && leafKey(it.key) != "graphicsquality" }

    data class Report(val fields: List<Field>, val examined: Int, val partial: Boolean, val prefixVerified: Boolean,
                      val unreadable: Int = 0, val documentsScanned: Boolean = false)

    enum class PrefixStatus(val label: String) {
        CARD("등록된 게임 프로필 확인"),
        INSTALL_LIBRARY("게임 설치 라이브러리의 전용 프로필 확인"),
        REGISTERED_LIBRARY("등록된 Steam 라이브러리의 전용 프로필 확인"),
        INVALID_ID("게임 식별 정보를 확인하지 못했어요."),
        ROOTS_UNAVAILABLE("등록된 Steam 저장소 목록을 확인하지 못했어요."),
        NO_ROOTS("접근 가능한 등록 Steam 저장소가 없어요."),
        NO_MATCH("이 게임 ID의 전용 프로필을 찾지 못했어요."),
        AMBIGUOUS("같은 게임 ID의 전용 프로필이 여러 개라 선택하지 않았어요.")
    }
    data class PrefixResolution(val path: File?, val status: PrefixStatus)
    data class Recommendation(val field: Field, val proposed: String, val reason: String) {
        // A real local model can return Chinese or English despite a Korean
        // prompt. Keep the validated value and original explanation; never
        // invent a Korean rationale or rerun an expensive inference for display.
        fun displayReason(): String =
            if (reason.any { it in '가'..'힣' } &&
                reason.none { it in '\u3400'..'\u9fff' || it in '\u3040'..'\u30ff' || it in '\uf900'..'\ufaff' })
                reason
            else "AI 추천 이유를 한국어로 생성하지 못했어요."
    }
    private data class Found(val key: String, val value: String, val kind: String)

    internal fun userSettingsName(field: Field): String? =
        field.file.substringAfterLast('/').lowercase(Locale.ROOT).takeIf {
            field.scope == "게임 전용 Documents" && it in userSettingsNames
        }

    private fun safeName(name: String) = name.length in 1..160 && name.none { it.isISOControl() || it in "\\:" } &&
        name !in setOf(".", "..") && !privateName.containsMatchIn(name)
    private fun normalized(s: String) = s.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    private fun graphicsKind(key: String): String? {
        if (key.split('/').any { privateName.containsMatchIn(it) }) return null
        unrealGroup(key)?.let { group ->
            return when(group) {
                "resolutionquality" -> "scale"
                in unrealQuality -> "quality"
                else -> null
            }
        }
        val leaf = key.substringAfterLast('/').substringAfterLast('.')
        // Only use the actual requested screen size, not desired/last-confirmed fields.
        if (key.substringBeforeLast('/').endsWith("GameUserSettings",true)) {
            if (leaf.equals("ResolutionSizeX",true)) return "width"
            if (leaf.equals("ResolutionSizeY",true)) return "height"
        }
        return groups[normalized(leaf)]
    }

    private val iniHeader = Regex("""^\[([^\[\]]+)]([ \t]+[;#][^\[\]\r\n]*)?$""")
    private val commentedIniScalar = Regex(
        """^[ \t]*([A-Za-z][A-Za-z0-9_. -]{0,79})[ \t]*=[ \t]*(${scalar.pattern})[ \t]+[;#][^=\r\n]*$""",
        RegexOption.IGNORE_CASE
    )
    private val iniSections = graphicsSections + setOf("scalabilitygroups", "/script/engine.gameusersettings")

    // Discovery and edits must agree on section boundaries and exact value offsets.
    // A null match still counts as an occurrence for duplicate detection.
    private fun settingsRows(text: String, extension: String, visit: (String, MatchResult?, Int) -> Unit) {
        var section = ""
        var skipSection = false
        for (line in Regex("[^\\r\\n]+").findAll(text)) {
            val raw = line.value
            require(raw.length <= 4096)
            val trimmed = raw.trim()
            if (extension == "ini") require(!trimmed.endsWith('\\'))
            if (extension == "ini" && trimmed.startsWith("[")) {
                val header = requireNotNull(iniHeader.matchEntire(trimmed))
                section = header.groupValues[1].trim()
                require(section.isNotEmpty())
                skipSection = header.groups[2] != null && section.lowercase(Locale.ROOT) !in iniSections
                continue
            }
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                section = trimmed.drop(1).dropLast(1)
                continue
            }
            val observed = assignmentKey.find(raw)?.groupValues?.get(1)?.trim() ?: continue
            val qualified = if (section.isEmpty()) observed else "$section/$observed"
            val match = when {
                skipSection -> null
                extension == "ini" && (section.isEmpty() || section.lowercase(Locale.ROOT) in iniSections) ->
                    assigned.matchEntire(raw) ?: commentedIniScalar.matchEntire(raw)
                else -> settingsAssignment(extension, section, raw)
            }
            visit(qualified, match, line.range.first)
        }
    }

    private fun fields(text: String, extension: String): List<Found> {
        require(text.length <= MAX_BYTES && '\u0000' !in text)
        // The bounded line parser cannot safely locate values inside block comments
        // or multiline strings. Do not offer any values from such files.
        if (extension == "sjson" || extension == "ini") require("/*" !in text && "*/" !in text && "\"\"\"" !in text)
        val values = mutableListOf<Pair<String, String>>()
        val occurrences = mutableMapOf<String, Int>()
        if (extension == "json") {
            values.addAll(JsonModPreview.scalarValues(text).toList())
        } else {
            settingsRows(text, extension) { key, match, _ ->
                val normalizedKey = key.lowercase(Locale.ROOT)
                occurrences[normalizedKey] = (occurrences[normalizedKey] ?: 0) + 1
                if (match != null) values += key to match.groupValues[2]
            }
        }
        // Ambiguous keys (including repeated ones in unparsed SJSON nested blocks) are not offered.
        val unique = values.groupBy { it.first.lowercase(Locale.ROOT) }.values.filter { rows ->
            rows.size == 1 && (extension == "json" || occurrences[rows.single().first.lowercase(Locale.ROOT)] == 1)
        }.map { it.single() }
        return unique.mapNotNull { (key,value) ->
            if (key.length > 100 || key.any(Char::isISOControl)) return@mapNotNull null
            val scopedKind = if (extension == "settings") scopedSettingsKinds[key.lowercase(Locale.ROOT)] else null
            val kind = scopedKind ?: graphicsKind(key) ?: return@mapNotNull null
            if (kind != "resolution_pair" && !scalar.matches(value)) return@mapNotNull null
            val number = value.toDoubleOrNull()
            val valid = when(kind) {
                "toggle" -> if (scopedKind == "toggle") value.lowercase(Locale.ROOT) in setOf("true","false")
                    else if (leafKey(key) in (heavyEffects - setOf("raytracing","raytracingenabled")) + fsrToggles + otherUpscalerToggles)
                        number == null else number == null || number == 0.0 || number == 1.0
                "resolution_pair" -> resolutionSize(value) != null
                "quality" -> number != null && number in 0.0..maxQuality(key).toDouble() && number % 1.0 == 0.0
                "width" -> number != null && number in 320.0..7680.0 && number % 1.0 == 0.0
                "height" -> number != null && number in 200.0..4320.0 && number % 1.0 == 0.0
                "scale" -> number != null && number in (if (unrealScale(key)) 10.0..100.0 else 0.25..200.0)
                "fps" -> number != null && number in 0.0..360.0 && number % 1.0 == 0.0
                "observed_detail" -> number != null && number in 0.0..9999999.0
                else -> false
            }
            if (valid) Found(key,value,kind) else null
        }
    }

    private fun canonicalDir(file: File): File? = runCatching {
        file.absoluteFile.takeIf { it == it.canonicalFile && Files.isDirectory(it.toPath(), NOFOLLOW_LINKS) }
    }.getOrNull()

    private fun prefixNames(gameId: String?): Set<String> {
        if (gameId == null || !gameId.matches(Regex("[0-9]{1,20}"))) return emptySet()
        val id = gameId.toULongOrNull()?.takeIf { it.toString() == gameId && it > 0uL } ?: return emptySet()
        // AddedGames stores the shortcut launch ID as (appId << 32) | 0x02000000.
        // Library.protonPrefix uses its 32-bit appId and also recognizes the signed
        // legacy directory name. Keep the original launch ID for the runtime cap
        // and transaction receipt; only derive the exact allowed prefix names.
        return when {
            id <= 0xffffffffuL -> setOf(gameId)
            (id and 0xffffffffuL) == 0x02000000uL && (id shr 32) >= 0x80000000uL -> {
                val appId = id shr 32
                setOf(appId.toString(), appId.toInt().toString())
            }
            else -> emptySet()
        }
    }

    internal fun verifiedPrefix(prefix: File?, gameId: String?): File? {
        val names = prefixNames(gameId)
        if (names.isEmpty()) return null
        val dir = prefix?.let(::canonicalDir) ?: return null
        // Do not read a shared prefix or a different game's profile.
        if (dir.name != "pfx" || dir.parentFile?.name !in names || dir.parentFile?.parentFile?.name != "compatdata") return null
        return dir
    }

    /** A stale library card can lack protonPrefix even after Steam creates it.
     * Resolve the exact ID inside currently registered compatdata roots only.
     * Reject symlinks and ambiguous multiple profiles; no arbitrary folder search.
     */
    internal fun resolvePrefix(supplied: File?, gameId: String?, appFiles: File? = null,
                               installRoot: File? = null, roots: () -> List<File>): File? =
        resolvePrefixDetails(supplied,gameId,appFiles,installRoot,roots).path

    /** Status contains only a fixed label. Never include profile IDs, paths or file contents in the UI. */
    internal fun resolvePrefixDetails(supplied: File?, gameId: String?, appFiles: File? = null,
                                      installRoot: File? = null, roots: () -> List<File>?): PrefixResolution {
        // Android may expose its own app storage through an OS-level alias.
        // Reuse the install-folder resolver, which canonicalizes only that
        // trusted anchor and rejects every descendant symlink.
        fun storageDir(file: File): File? = if (appFiles == null) canonicalDir(file)
            else runCatching { UnitySetup.resolve(file,appFiles) }.getOrNull()?.let(::canonicalDir)
        val names = prefixNames(gameId)
        if (names.isEmpty()) return PrefixResolution(null,PrefixStatus.INVALID_ID)
        supplied?.let(::storageDir)?.let { verifiedPrefix(it,gameId) }?.let {
            return PrefixResolution(it,PrefixStatus.CARD)
        }
        // An ordinary Steam installation has a game-specific compatdata
        // sibling. This avoids depending on stale cards and VDF enumeration.
        // Only the exact canonical steamapps/common layout and exact ID qualify.
        val sibling = installRoot?.let(::storageDir)?.parentFile
            ?.takeIf { it.name == "common" }?.parentFile?.takeIf { it.name == "steamapps" }
            ?.resolve("compatdata")?.let(::storageDir)
        fun owned(base: File): List<File> = names.mapNotNull { name ->
            verifiedPrefix(File(base,"$name/pfx"),gameId)
        }.distinct()
        // A verified sibling is the install library's preferred profile; do
        // not select between conflicting signed/unsigned path aliases.
        sibling?.let { base ->
            val matches = owned(base)
            if (matches.size > 1) return PrefixResolution(null,PrefixStatus.AMBIGUOUS)
            matches.singleOrNull()?.let { return PrefixResolution(it,PrefixStatus.INSTALL_LIBRARY) }
        }
        val registered = roots() ?: return PrefixResolution(null,PrefixStatus.ROOTS_UNAVAILABLE)
        val bases = registered.mapNotNull(::storageDir).filter { it.name == "compatdata" }.distinct()
        if (bases.isEmpty()) return PrefixResolution(null,PrefixStatus.NO_ROOTS)
        val candidates = bases.flatMap(::owned).distinct()
        return when (candidates.size) {
            1 -> PrefixResolution(candidates.single(),PrefixStatus.REGISTERED_LIBRARY)
            0 -> PrefixResolution(null,PrefixStatus.NO_MATCH)
            else -> PrefixResolution(null,PrefixStatus.AMBIGUOUS)
        }
    }

    /** Only a single unambiguous observed GameUserSettings.ini in the existing
     * game-owned prefix. Never open the surrounding Saved directory or SaveGames.
     * The exact Config child becomes its own transaction scope, so the common
     * sensitive path filter for "save" remains unchanged everywhere else. */
    private fun unrealUserSettings(prefix: File): File? = runCatching {
        val local = canonicalDir(File(prefix,"drive_c/users/steamuser/AppData/Local")) ?: return null
        val children = Files.newDirectoryStream(local.toPath()).use { stream ->
            stream.asSequence().take(65).toList()
        }
        if (children.size > 64) return null
        val found = children.filter {
            val name = it.fileName.toString()
            safeName(name) && GameAgent.safe(name) && !sensitive.matches(name)
        }.mapNotNull { canonicalDir(it.toFile()) }
            .flatMap { game ->
                listOf("Windows","WindowsNoEditor").mapNotNull { platform ->
                    canonicalDir(File(game,"Saved/Config/$platform"))?.takeIf { dir ->
                        val target = File(dir,"GameUserSettings.ini")
                        target.absoluteFile == target.canonicalFile &&
                            Files.isRegularFile(target.toPath(),NOFOLLOW_LINKS) &&
                            target.length() in 1..MAX_BYTES.toLong()
                    }
                }
            }
        found.singleOrNull()
    }.getOrNull()

    internal fun scopedRoots(root: File, prefix: File?, gameId: String?): List<Pair<String,File>> {
        val base = requireNotNull(canonicalDir(root))
        val ownedPrefix = verifiedPrefix(prefix,gameId)
        val scanRoots = mutableListOf("설치 폴더" to base)
        ownedPrefix?.let {
            for (dir in listOf("Documents", "Saved Games", "AppData/Local", "AppData/Roaming", "AppData/LocalLow")) {
                canonicalDir(File(it,"drive_c/users/steamuser/$dir"))?.let { f -> scanRoots += "게임 전용 $dir" to f }
            }
            unrealUserSettings(it)?.let { f -> scanRoots += unrealScope to f }
        }
        return scanRoots
    }

    fun inspect(root: File, prefix: File?, gameId: String?, check: () -> Unit = {}): Report {
        // Search the verified per-game user settings before a potentially huge
        // installation tree. Give each available scope a share of the remaining
        // global budget, so one large folder cannot starve every later scope.
        val scanRoots = scopedRoots(root,prefix,gameId).sortedBy { if (it.first == unrealScope) 0 else if (it.first == "설치 폴더") 2 else 1 }
        val ownedPrefix = verifiedPrefix(prefix,gameId)
        val out = mutableListOf<Field>()
        var visits = 0
        var examined = 0
        var unreadable = 0
        var documentsScanned = false
        var partial = false
        for ((index, entry) in scanRoots.withIndex()) {
            val (scope, folder) = entry
            val start = folder.toPath()
            if (visits >= MAX_VISITS || examined >= MAX_FILES || out.size >= MAX_FIELDS) { partial = true; break }
            if (scope == "게임 전용 Documents") documentsScanned = true
            val remaining = scanRoots.size - index
            val visitLimit = visits + ((MAX_VISITS - visits) / remaining).coerceAtLeast(1)
            val fileLimit = examined + ((MAX_FILES - examined) / remaining).coerceAtLeast(1)
            val share = ((MAX_FIELDS - out.size) / remaining).coerceAtLeast(1)
            // Renderer documents often contain more useful fields than the
            // surrounding app-data roots. Reserve capacity while still leaving
            // each later scope at least one field under the global bound.
            val allowance = if (scope == "게임 전용 Documents")
                maxOf(share,minOf(56,MAX_FIELDS-out.size-(remaining-1))) else share
            val fieldLimit = out.size + allowance
            Files.walkFileTree(start, emptySet(), 6, object : SimpleFileVisitor<Path>() {
                private fun advance(): FileVisitResult {
                    check()
                    if (visits >= visitLimit || examined >= fileLimit || out.size >= fieldLimit) {
                        partial = true; return FileVisitResult.TERMINATE
                    }
                    visits++
                    return FileVisitResult.CONTINUE
                }
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val step = advance()
                    if (step != FileVisitResult.CONTINUE) return step
                    if (dir != start && (scope == unrealScope || !safeName(dir.fileName.toString()) || sensitive.matches(dir.fileName.toString()))) return FileVisitResult.SKIP_SUBTREE
                    return step
                }
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val step = advance()
                    if (step != FileVisitResult.CONTINUE) return step
                    if (attrs.isDirectory) { partial = true; return step }
                    if (!attrs.isRegularFile || attrs.size() !in 1L..MAX_BYTES.toLong()) return step
                    val name = file.fileName.toString()
                    if (scope == unrealScope && (file.parent != start || name != "GameUserSettings.ini")) return step
                    val ext = name.substringAfterLast('.').lowercase(Locale.ROOT)
                    val basename = name.lowercase(Locale.ROOT)
                    val userSettings = basename in userSettingsNames &&
                        scope == "게임 전용 Documents" && file.parent != start
                    if (!safeName(name) || ext !in extensions || !userSettings && !candidate.matches(name.substringBeforeLast('.')) &&
                        !Regex("(?i).*(?:graphics|video|display|render|settings|config).*").matches(name.substringBeforeLast('.'))) return step
                    val path = start.relativize(file).toString()
                    if (path.length > 180 || !GameAgent.safe(path) || path.split('/').any { !safeName(it) }) return step
                    examined++
                    val found = runCatching {
                        val target = file.toFile()
                        require(target.absoluteFile == target.canonicalFile && Files.isRegularFile(file, NOFOLLOW_LINKS))
                        val bytes = ContentTransactions.read(target,MAX_BYTES)
                        val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
                        require(target.absoluteFile == target.canonicalFile)
                        val parsed = fields(text,ext)
                        // A generic filename gives no evidence for numeric quality ranges.
                        val observed = if (!userSettings) parsed else parsed.filter { field ->
                            scopedSettingsKinds[field.key.lowercase(Locale.ROOT)] == field.kind ||
                                (field.key.substringBeforeLast('/', "").lowercase(Locale.ROOT) in graphicsSections &&
                                 (basename == "user.settings" || groups[field.key.substringAfterLast('/').lowercase(Locale.ROOT)] == "toggle") &&
                                 field.kind == "toggle" && field.value.lowercase(Locale.ROOT) in setOf("true", "false"))
                        }
                        observed to ContentTransactions.hash(bytes)
                    }.getOrNull() ?: run {
                        unreadable++
                        partial = true
                        return step
                    }
                    for (field in found.first) {
                        if (out.size == fieldLimit) { partial = true; break }
                        out += Field(out.size + 1, scope, path, field.key, field.value, field.kind, found.second)
                    }
                    return step
                }
                override fun visitFileFailed(file: Path, exc: java.io.IOException): FileVisitResult {
                    partial = true; return advance()
                }
            })
        }
        return Report(out.toList(),examined,partial,ownedPrefix != null,unreadable,documentsScanned)
    }

    internal fun rewrite(original: ByteArray, extension: String, changes: List<Recommendation>): ByteArray {
        require(changes.isNotEmpty() && changes.all { it.field.kind != "observed_detail" && it.field.digest == ContentTransactions.hash(original) })
        val raw = original.decodeToString(throwOnInvalidSequence = true)
        val text = raw.removePrefix("\uFEFF")
        val before = fields(text,extension).associate { it.key to it.value }
        val updates = changes.associate { it.field.key to it.proposed }
        require(updates.size == changes.size && changes.all { before[it.field.key] == it.field.current })
        val changed = if (extension == "json") JsonModPreview.preview(text,updates).proposed else {
            val seen = mutableSetOf<String>()
            val replacements = mutableListOf<Pair<IntRange,String>>()
            settingsRows(text, extension) { key, match, offset ->
                val after = updates[key] ?: return@settingsRows
                require(seen.add(key))
                val value = requireNotNull(match?.groups?.get(2)).range
                replacements += (offset + value.first..offset + value.last) to after
            }
            require(seen == updates.keys)
            StringBuilder(text).apply {
                replacements.sortedByDescending { it.first.first }.forEach { (range,value) ->
                    replace(range.first,range.last+1,value)
                }
            }.toString()
        }
        require(fields(changed,extension).associate { it.key to it.value } == before + updates)
        return ((if (raw.startsWith("\uFEFF")) "\uFEFF" else "") + changed).toByteArray(Charsets.UTF_8)
    }

    /** Conservative allowed scalar alternatives, not a game profile and not an AI answer.
     * The model decides which of these existing keys should change and explains why.
     * Empty alternatives are visible as "none" and cannot be selected by the model.
     */
    internal fun choicesForGoal(fields: List<Field>, goal: GraphicsGoal,
                                balancedTargets: Map<Int,Double> = emptyMap()): List<Field> {
        fun directed(old: Double, next: Double, midpoint: Double): Boolean = when (goal) {
            GraphicsGoal.PERFORMANCE -> next < old
            GraphicsGoal.QUALITY -> next > old
            GraphicsGoal.BALANCED -> kotlin.math.abs(next-midpoint) < kotlin.math.abs(old-midpoint)
        }
        val pairs = fields.filter { it.kind in setOf("width","height") }.groupBy { it.scope to it.file }
        return fields.map { f ->
            val old = f.current.toDoubleOrNull()
            val choices = when(f.kind) {
                "quality" -> if (old != null && !overlapsIndividualQuality(f,fields))
                    (0..maxQuality(f.key)).filter { directed(old,it.toDouble(),balancedTargets[f.id] ?: 2.0) }.map(Int::toString)
                    else emptyList()
                "toggle" -> {
                    // Lower expensive effects for performance. Preserve the observed boolean representation.
                    val key = leafKey(f.key)
                    // Enabling RT/hair simulation needs real performance support; a
                    // quality request alone is not evidence. Prefer an explicit
                    // observed FSR enable switch for performance/balance, never
                    // invent an FSR mode or enable two observed upscalers at once.
                    val desired = when {
                        heavy(f.key) && goal == GraphicsGoal.QUALITY -> null
                        heavy(f.key) -> false
                        key in otherUpscalerToggles -> null
                        key in fsrToggles -> {
                            val upscalers = fields.filter { it.scope == f.scope && it.file == f.file &&
                                leafKey(it.key) in (fsrToggles + otherUpscalerToggles) }
                            if (goal == GraphicsGoal.QUALITY || upscalers.count { leafKey(it.key) in fsrToggles } != 1 ||
                                upscalers.any { it.id != f.id && it.current.lowercase(Locale.ROOT) in setOf("true","on","yes","1") }) null
                            else true
                        }
                        goal == GraphicsGoal.QUALITY -> true
                        else -> false
                    }
                    val pair = listOf(listOf("false","true"),listOf("off","on"),listOf("no","yes"),listOf("0","1"))
                        .firstOrNull { f.current.lowercase(Locale.ROOT) in it }
                    val before = f.current
                    val lower = before.lowercase(Locale.ROOT)
                    val next = desired?.let { enabled -> pair?.get(if (enabled) 1 else 0) }?.takeUnless { it == lower }
                    listOfNotNull(next?.let {
                        when {
                            before == lower -> it
                            before == lower.uppercase(Locale.ROOT) -> it.uppercase(Locale.ROOT)
                            before == lower.replaceFirstChar { c -> c.uppercaseChar() } -> it.replaceFirstChar { c -> c.uppercaseChar() }
                            else -> null
                        }
                    })
                }
                "scale" -> if (old == null) emptyList() else {
                    val values = if (old <= 2) listOf("0.5","0.67","0.75","0.85","1.0") else listOf("50","67","75","85","100")
                    values.filter { directed(old,it.toDouble(),if (old<=2) 0.85 else 85.0) }
                }
                "resolution_pair" -> {
                    val size = resolutionSize(f.current)
                    if (size == null) emptyList() else {
                        val (w,h) = size
                        listOf(540,720,900,1080).filter { directed(h.toDouble(),it.toDouble(),balancedTargets[f.id] ?: 720.0) }
                            .mapNotNull { nextH ->
                                if (w * nextH % h != 0) null else "${w * nextH / h}x$nextH".takeIf { resolutionSize(it) != null }
                            }
                    }
                }
                "width","height" -> {
                    val pair = pairs[f.scope to f.file].orEmpty()
                    val width = pair.singleOrNull { it.kind == "width" }
                    val height = pair.singleOrNull { it.kind == "height" }
                    val oldHeight = height?.current?.toDoubleOrNull()
                    if (width == null || height == null || oldHeight == null) emptyList()
                    else listOf(540,720,900,1080).filter { directed(oldHeight,it.toDouble(),balancedTargets[height.id] ?: 720.0) }
                        .mapNotNull { nextH ->
                            splitResolutionWidth(width,height,nextH)?.let { nextW ->
                                (if (f.kind == "height") nextH else nextW).toString()
                            }
                        }
                }
                "fps" -> if (old == null || goal == GraphicsGoal.QUALITY) emptyList()
                         else listOf("30","40","45","60").filter { old == 0.0 || it.toDouble()<old }
                "runtime_resolution" -> f.choices.filter { old != null && directed(old,it.toDouble(),balancedTargets[f.id] ?: 720.0) }
                "runtime_fps_limit" -> if(old==null || goal==GraphicsGoal.QUALITY) emptyList()
                                       else f.choices.filter { it.toDouble() > 0 && (old==0.0 || it.toDouble()<old) }
                else -> emptyList()
            }
            f.copy(choices=choices)
        }
    }

    // Local AI sees bounded observations, never raw config, absolute paths, saves or credentials.
    fun excerpt(report: Report, runtime: String, compact: Boolean = false): Pair<String,List<Field>> {
        val out = StringBuilder("Device/runtime data: ").append(runtime.take(if (compact) 450 else 950)).append("\nGraphics scalar candidates:\n")
        val offered = mutableListOf<Field>()
        for (field in report.fields) {
            val source = userSettingsName(field)?.let { " file=$it (active unknown)" }.orEmpty()
            // Small models were observed returning only the width when given
            // WxH strings. Expose unique offered heights as numeric choice
            // tokens. The transaction still uses and validates the exact full
            // same-aspect pair from field.choices, never an invented width.
            val pair = if (field.kind == "resolution_pair") resolutionSize(field.current) else null
            val row = if (pair != null) {
                val heights = field.choices.mapNotNull { resolutionSize(it)?.second?.toString() }
                "${field.id}: ${field.key} height=${pair.second} (resolution_pair_height)" +
                    " allowed=" + (heights.takeIf { it.isNotEmpty() }?.joinToString(",") ?: "none") + source + "\n"
            } else "${field.id}: ${field.key}=${field.current} (${field.kind})" +
                " allowed=" + (field.choices.takeIf { it.isNotEmpty() }?.joinToString(",") ?: "none") + source + "\n"
            if (out.length + row.length > (if (compact) 1200 else 2050) || (compact && offered.size >= 6)) break
            out.append(row)
            offered += field
        }
        return out.toString() to offered
    }

    /** No-op observations are not choices. Do not ask the model to invent a change. */
    internal fun actionableExcerpt(report: Report, runtime: String, compact: Boolean = false): Pair<String,List<Field>>? {
        // Send the known high-impact knobs first; a large list of lower-impact
        // toggles or runtime caps must not crowd out observed graphics options.
        fun order(field: Field): Int = when {
            heavy(field.key) -> 0
            leafKey(field.key) in fsrToggles || field.kind == "scale" -> 1
            field.kind in setOf("width","height","resolution_pair","runtime_resolution") -> 2
            field.kind == "quality" -> 3
            field.kind == "toggle" -> 4
            else -> 5
        }
        var eligible = report.fields.filter { it.choices.isNotEmpty() }
            .sortedWith(compareBy<Field>({order(it)}, {it.scope}, {it.file}, {it.id}))
        var result = excerpt(report.copy(fields = eligible),runtime,compact)
        // The excerpt byte/character budget can cut a pair. Never show only one
        // axis to the model. Rebuild the bounded excerpt without incomplete pairs.
        while (true) {
            val incomplete = result.second.filter { it.kind in setOf("width","height") }
                .groupBy { it.scope to it.file }
                .filterValues { it.size != 2 || it.map { row -> row.kind }.toSet() != setOf("width","height") }
                .keys
            if (incomplete.isEmpty()) break
            eligible = eligible.filterNot { it.kind in setOf("width","height") && (it.scope to it.file) in incomplete }
            result = excerpt(report.copy(fields = eligible),runtime,compact)
        }
        if (result.second.none { !it.kind.startsWith("runtime_") }) return null
        return result
    }

    fun parseProposal(raw: String, offered: List<Field>, strictChoices: Boolean = false, combined: Boolean = false): List<Recommendation> {
        require(raw.length <= (if (combined) 20000 else 8000))
        val clean = raw.trim().let {
            if (it.startsWith("```json\n") && it.endsWith("\n```")) it.substringAfter('\n').removeSuffix("\n```") else it
        }
        val reader = JSONTokener(clean)
        val obj = reader.nextValue() as? JSONObject ?: error("Invalid plan")
        require(reader.nextClean() == '\u0000' && obj.keys().asSequence().toSet() == setOf("changes"))
        val rows = obj.getJSONArray("changes")
        require(rows.length() in 0..(if (combined) MAX_FIELDS+2 else 6))
        val seen = mutableSetOf<Int>()
        val recommendations = (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            require(row.keys().asSequence().toSet() == setOf("id","value","reason"))
            val id = (row.get("id") as? Number)?.toInt() ?: error("Invalid ID")
            require(row.get("id").toString() == id.toString() && seen.add(id))
            val field = offered.single { it.id == id }
            require(field.kind != "observed_detail") { "Unverified range: read-only graphics observation" }
            require(!overlapsIndividualQuality(field,offered)) { "Overall preset overlaps individual quality fields" }
            val response = row.get("value") as? String ?: error("Invalid value")
            val proposed = if (strictChoices && field.kind == "resolution_pair" && response !in field.choices)
                requireNotNull(field.choices.singleOrNull { resolutionSize(it)?.second?.toString() == response })
            else response
            val reason = row.get("reason") as? String ?: error("Invalid reason")
            if (strictChoices || field.choices.isNotEmpty()) require(proposed in field.choices)
            require(proposed.length <= 16 && proposed != field.current &&
                reason.length in 1..160 && reason.none(Char::isISOControl))
            if (field.kind == "resolution_pair") {
                val (w,h) = requireNotNull(resolutionSize(field.current))
                val (newW,newH) = requireNotNull(resolutionSize(proposed))
                require(newW * h == w * newH && newH in setOf(540,720,900,1080) &&
                    field.key.equals("Viewport/Resolution",true))
                return@map Recommendation(field,proposed,reason)
            }
            require(scalar.matches(proposed))
            val a = field.current.toDoubleOrNull()
            val b = proposed.toDoubleOrNull()
            require((a == null) == (b == null))
            if (a == null) {
                val family = listOf(setOf("true","false"),setOf("on","off"),setOf("yes","no")).single { field.current.lowercase(Locale.ROOT) in it }
                require(proposed.lowercase(Locale.ROOT) in family)
            } else require(b != null && when (field.kind) {
                "toggle" -> b in setOf(0.0,1.0)
                "quality" -> b in 0.0..maxQuality(field.key).toDouble() && b % 1.0 == 0.0
                "width" -> b in 320.0..7680.0 && b % 1.0 == 0.0
                "height" -> b in 200.0..4320.0 && b % 1.0 == 0.0
                "scale" -> b in (if (unrealScale(field.key)) 10.0..100.0 else 0.25..200.0) && (a <= 2.0) == (b <= 2.0)
                "fps" -> b in 0.0..360.0 && b % 1.0 == 0.0
                "runtime_resolution", "runtime_fps_limit" -> proposed in field.choices
                else -> false
            })
            Recommendation(field,proposed,reason)
        }
        val resolution = recommendations.filter { it.field.kind in setOf("width","height") }
        for ((scopeFile, pair) in resolution.groupBy { it.field.scope to it.field.file }) {
            require(pair.map { it.field.kind }.toSet() == setOf("width","height") && pair.size == 2)
            require(offered.count { it.kind in setOf("width","height") && (it.scope to it.file) == scopeFile } == 2)
            val w = pair.single { it.field.kind == "width" }
            val h = pair.single { it.field.kind == "height" }
            val proposedHeight = h.proposed.toInt()
            require(proposedHeight in setOf(540,720,900,1080) &&
                splitResolutionWidth(w.field,h.field,proposedHeight) == w.proposed.toInt())
        }
        return recommendations
    }
}
