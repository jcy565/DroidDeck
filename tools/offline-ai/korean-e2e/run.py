"""Compile the app's Korean patch path and JNI engine for a local Linux fixture."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
MAIN = HERE.parents[2] / "app/src/main"
FILES = MAIN / "java/com/droiddeck/launcher/files"
NATIVE = MAIN / "cpp/offline-ai"


def section(file, start, end):
    source = (FILES / f"{file}.kt").read_text(encoding="utf-8")
    if source.count(start) != 1:
        raise ValueError(f"Review host binding for {file}: {start}")
    first = source.index(start)
    return source[first:source.index(end, first)]


def bindings():
    # Compile the original declarations without Android service and UI dependencies.
    return f"""package com.droiddeck.launcher.files
{section('AiInferenceService', 'internal object AiNative', 'class AiInferenceService')}
{section('AiModelCatalog', 'internal object AiModelCatalog', '    private const val ENDPOINT')}
}}
{section('GameAgent', 'internal object GameAgent', '    fun allowContent')}
}}
internal object ModStudio {{
{section('ModStudio', '    const val INSTRUCTIONS', '    data class Draft')}
}}
internal object OfflineAi {{
{section('OfflineAi', '    const val RAM_BUDGET_BYTES', '    @Volatile private var active')}
{section('OfflineAi', '    internal fun prompt(', '    private fun generateWithinBudget')}
    fun translation(excerpt: String): String {{
        val profile = AiModelCatalog.initial
        val question = KoreanAiTranslator.QUESTION
        val translation = true
        val mod = false
        val chat = false
        val answerOnly = false
        val brief = false
        val resourceSelection = false
{section('OfflineAi', '            val input = prompt(', '            val result = generateWithinBudget')}
        return input
    }}
}}
internal fun importRows(entries: List<KoreanProperties.Entry>, project: KoreanProperties.Project,
                        incoming: KoreanProperties.Project): KoreanProperties.Project {{
    val path = project.path
{section('KoreanPatchDialog', '            val merged = project.rows.toMutableMap()', '            val changed = merged.count')}
    return project.copy(rows = merged)
}}
"""


def run(*args):
    subprocess.run(args, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path)
    parser.add_argument("llama", type=Path, help="clean local checkout pinned in app CMake")
    parser.add_argument("work", type=Path, help="dedicated build and evidence directory")
    args = parser.parse_args()
    llama = args.llama.resolve()
    git = ["git", "-C", str(llama)]
    pin = re.search(r"GIT_TAG ([0-9a-f]{40})", (NATIVE / "CMakeLists.txt").read_text())[1]
    if (subprocess.check_output(git + ["rev-parse", "HEAD"], text=True).strip() != pin
            or subprocess.check_output(git + ["status", "--porcelain"])):
        raise SystemExit(f"Expected a clean llama.cpp checkout at {pin}")
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=True)
    build = work / "native"
    run("cmake", "-S", HERE, "-B", build, "-DCMAKE_BUILD_TYPE=Release",
        f"-DFETCHCONTENT_SOURCE_DIR_DD_LLAMA={llama}")
    run("cmake", "--build", build, "--target", "droiddeck_offline_ai", "--parallel", "2")
    bridge = work / "HostBindings.kt"
    bridge.write_text(bindings(), encoding="utf-8")
    sources = ("KoreanBuild KoreanProperties KoreanDrafts KoreanAiTranslator HybridAi "
               "LanguageTable FolderUsage GamePatchStore LocalGameAdvisor GameConfigPreview "
               "ResourceSelection").split()
    libs = Path(os.environ["KOTLIN_HOME"]) / "lib"
    cp = os.pathsep.join(str(jar) for jar in sorted(libs.glob("*.jar")))
    jar = work / "check.jar"
    run("java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-cp", cp, "-d", jar, bridge, HERE / "KoreanModelCheck.kt",
        *(FILES / f"{name}.kt" for name in sources))
    evidence = tempfile.mkdtemp(prefix="game-check-", dir=work)
    print(f"Evidence directory {evidence}", flush=True)
    run("java", "-Xmx512m", f"-Djava.library.path={build / 'offline-ai'}", "-cp",
        f"{jar}{os.pathsep}{cp}", "com.droiddeck.launcher.files.KoreanModelCheckKt",
        args.model.resolve(), HERE / "game.py", evidence)


if __name__ == "__main__":
    main()
