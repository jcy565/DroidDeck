"""Compile the app's Korean patch path and JNI engine for a local Linux fixture."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

from table import RESOURCES, create, rows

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


def compile_host(work):
    bridge = work / "HostBindings.kt"
    bridge.write_text(bindings(), encoding="utf-8")
    sources = ("KoreanBuild KoreanProperties KoreanDrafts KoreanAiTranslator HybridAi "
               "LanguageTable FolderUsage GamePatchStore LocalGameAdvisor GameConfigPreview "
               "ResourceSelection").split()
    libs = Path(os.environ["KOTLIN_HOME"]) / "lib"
    cp = os.pathsep.join(str(jar) for jar in sorted(libs.glob("*.jar")))
    jar = work / "check.jar"
    run("java", "-Xmx768m", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-cp", cp, "-d", jar, bridge,
        HERE / "Collect.kt", HERE / "Replay.kt", *(FILES / f"{name}.kt" for name in sources))
    return ["java", "-Xmx512m", "-cp", f"{jar}{os.pathsep}{cp}"]


def native(llama, build):
    git = ["git", "-C", str(llama)]
    pin = re.search(r"GIT_TAG ([0-9a-f]{40})", (NATIVE / "CMakeLists.txt").read_text())[1]
    if (subprocess.check_output(git + ["rev-parse", "HEAD"], text=True).strip() != pin
            or subprocess.check_output(git + ["status", "--porcelain"])):
        raise SystemExit(f"Expected a clean llama.cpp checkout at {pin}")
    run("cmake", "-S", HERE, "-B", build, "-DCMAKE_BUILD_TYPE=Release",
        f"-DFETCHCONTENT_SOURCE_DIR_DD_LLAMA={llama}")
    run("cmake", "--build", build, "--target", "droiddeck_offline_ai", "--parallel", "2")


def digest(data):
    return hashlib.sha256(data).hexdigest()


def archive(work):
    live = work / "live"
    results = []
    measurements = {}
    for line in (live / "measurements.tsv").read_text().splitlines():
        key, *values = line.split("\t")
        measurements[key] = values
    for row in rows():
        key = row["key"]
        prompt = digest((live / f"{key}.prompt").read_bytes())
        response = live / f"{key}.raw"
        if key not in measurements and not response.exists():
            results.append(dict(key=key, raw=None, prompt_sha256=prompt, status="no_response"))
            continue
        expected, result, ms, rss = measurements[key]
        raw = response.read_bytes()
        if prompt != expected or digest(raw) != result:
            raise ValueError(key)
        results.append(dict(key=key, raw=raw.decode("utf-8"), prompt_sha256=prompt, raw_sha256=result,
                            elapsed_ms=int(ms), peak_bytes=int(rss)))
    path = work / "recorded.json"
    data = dict(ini_sha256=digest((work / "game/locales/en.ini").read_bytes()),
                accepted_sha256=digest((live / "accepted.ddko").read_bytes()), results=results)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return path


def prepare(work, record):
    data = json.loads(record.read_text(encoding="utf-8"))
    if digest((work / "game/locales/en.ini").read_bytes()) != data["ini_sha256"]:
        raise ValueError("Language file changed")
    inputs = work / "input"
    inputs.mkdir()
    (inputs / "accepted.sha").write_text(data["accepted_sha256"])
    for row, result in zip(rows(), data["results"], strict=True):
        key = row["key"]
        if key != result["key"]:
            raise ValueError(key)
        (inputs / f"{key}.sha").write_text(result["prompt_sha256"])
        if result["raw"] is None and result["status"] == "no_response":
            (inputs / f"{key}.missing").touch()
            continue
        raw = result["raw"].encode("utf-8")
        if digest(raw) != result["raw_sha256"]:
            raise ValueError(key)
        (inputs / f"{key}.raw").write_bytes(raw)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["infer", "replay", "reference"])
    parser.add_argument("work", type=Path, help="parent directory for new temporary games")
    parser.add_argument("--model", type=Path)
    parser.add_argument("--llama", type=Path, help="clean checkout pinned by app CMake")
    args = parser.parse_args()
    if args.mode == "infer" and not (args.model and args.llama):
        parser.error("infer requires --model and --llama")
    args.work.mkdir(parents=True, exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix="ferry-", dir=args.work.resolve()))
    print("Evidence", work, flush=True)
    create(work / "game")
    java = compile_host(work)
    if args.mode == "infer":
        build = work / "native"
        native(args.llama.resolve(), build)
        run(*java, f"-Djava.library.path={build / 'offline-ai'}", "com.droiddeck.launcher.files.CollectKt",
            args.model.resolve(), work / "game", work / "live")
        prepare(work, archive(work))
    elif args.mode == "replay":
        prepare(work, HERE / "recorded.json")
    run(*java, "com.droiddeck.launcher.files.ReplayKt", work, HERE / "play.py", RESOURCES, args.mode)
    if args.mode == "replay":
        from score import score
        score(work)


if __name__ == "__main__":
    main()
