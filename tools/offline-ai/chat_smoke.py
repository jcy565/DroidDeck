import json
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

def system_prompt(answer_only):
    code = Path("app/src/main/java/com/droiddeck/launcher/files/OfflineAi.kt").read_text()
    selector = "if (chat && answerOnly) return " if answer_only else "if (chat) return "
    line = next(line for line in code.splitlines() if selector in line)
    return json.loads(line.split("return ",1)[1].strip().removesuffix(" +"))

def infer(question, data, answer_only=False, resource_selection=False, translation_line=False):
    separator = "\n--- Context ---\n"
    if resource_selection:
        code = Path("app/src/main/java/com/droiddeck/launcher/files/ResourceSelection.kt").read_text()
        line = next(line for line in code.splitlines() if "const val SYSTEM = " in line)
        system = "<|im_start|>system\n" + json.loads(line.split(" = ",1)[1]) + "<|im_end|>\n"
        separator = "\n--- Candidates ---\n"
    elif translation_line:
        code = Path("app/src/main/java/com/droiddeck/launcher/files/OfflineAi.kt").read_text()
        line = next(line for line in code.splitlines() if "const val TRANSLATION_SYSTEM = " in line)
        system = "<|im_start|>system\n" + json.loads(line.split(" = ",1)[1]) + "<|im_end|>\n"
    else:
        system = system_prompt(answer_only)
    if answer_only:
        system = system.replace("<|im_start|>system\n","<|im_start|>system\n한 문단으로 답하세요.\n",1)
    prompt = (system + "<|im_start|>user\n" + (data if translation_line else question + separator + data) +
              "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n")
    with tempfile.NamedTemporaryFile() as f:
        f.write(prompt.encode())
        f.flush()
        start = time.monotonic()
        answer = subprocess.check_output([*sys.argv[1:],f.name],timeout=210,text=True).strip()
        print(f"{time.monotonic()-start:.1f}s {answer}",flush=True)
        return answer

if __name__ == '__main__':
    answer = infer("안녕! 한국어로 짧게 인사해 줘.", "Crying Suns · Epic Games\n설치 폴더 방문 1 · 후보 0", answer_only=True)
    if '\n\n' in answer or not re.search("[가-힣]",answer) or '"tool"' in answer:
        raise ValueError("Empty-inventory chat did not return Korean prose")
    probe_code = Path("app/src/main/java/com/droiddeck/launcher/files/LocalAiConversationProbe.kt").read_text()
    probe_line = next(line for line in probe_code.splitlines() if "const val QUESTION = " in line)
    probe_question = json.loads(probe_line.split(" = ",1)[1])
    probe = infer(probe_question, "", answer_only=True)
    if (not 1 <= len(probe) <= 400 or not re.search("[가-힣]",probe) or probe.startswith(("{", "```"))
            or '"tool"' in probe.lower() or "NEED_EXTERNAL_AI" in probe.upper()):
        raise ValueError("Actual local conversation self-test failed")
    print("Actual local conversation self-test passed",flush=True)

    context = "Test game\n1=settings.ini\n2=error.log"
    question = "settings.ini의 내용을 읽는 도구를 호출해 줘. 도구 호출 JSON 하나만 출력해."
    for attempt in range(2):
        call = infer(question,context)
        if re.fullmatch(r'\{\s*"tool"\s*:\s*"read_text"\s*,\s*"id"\s*:\s*1\s*\}',call):
            break
        context += "\nInvalid tool JSON. Follow the exact schema."
    else:
        raise ValueError("Did not select the correct file tool")

    context = "Validated language files. Select one source using propose_translation.\n1=locales/en.json (3)"
    question = "이 게임 한글 패치 만들어줘\n원문 파일의 propose_translation 도구 호출 JSON 하나만 출력해."
    call = infer(question, context).replace("\r\n", "\n")
    if call.startswith("```json\n") and call.endswith("\n```"):
        call = call[len("```json\n"):-len("\n```")].strip()
    if not re.fullmatch(r'\{\s*"tool"\s*:\s*"propose_translation"\s*,\s*"id"\s*:\s*1\s*\}', call):
        raise ValueError("Korean patch request did not select the language table")

    # Resource Studio selects the action separately; the model must return the correct candidate ID.
    for request, inventory, target in [
        ("메뉴 이미지 한패 만들어줘", "1 · menu.png\n2 · sky.png", 1),
        ("영어 언어 팩을 확인하고 한글 패치 만들어줘", "1 · sounds.bundle\n2 · english.bundle", 2),
        ("난이도 모드 세트 만들어줘", "1 · difficulty.ini\n2 · graphics.cfg", 1)
    ]:
        if infer(request,inventory,resource_selection=True) != str(target):
            raise ValueError("Resource selection returned the wrong or malformed candidate ID")
    translated = infer("", "Start game {name}", translation_line=True)
    if ("\n" in translated or "\r" in translated or translated.count("{name}") != 1
            or not re.search("[가-힣]", translated) or "NEED_EXTERNAL_AI" in translated):
        raise ValueError("Translation must be one Korean line with the original placeholder exactly once")

    # Use the actual app translation system prompt for a sentence that was previously
    # rejected by the draft validator because it contains a literal numeric percentage.
    percentage = infer("", "Damage +10.5% to {target}", translation_line=True)
    if ("\n" in percentage or "\r" in percentage or not re.search("[가-힣]", percentage)
            or re.findall(r"[-+]?[0-9]+(?:\.[0-9]+)?%|\{[A-Za-z0-9_.]+\}", percentage) != ["+10.5%", "{target}"]
            or "NEED_EXTERNAL_AI" in percentage or "**" in percentage or "```" in percentage
            or "%" in percentage.replace("+10.5%", "")):
        raise ValueError("Translation must preserve the signed percentage and original placeholder exactly")
    print("Actual offline percentage translation preserved the value and variable", flush=True)
