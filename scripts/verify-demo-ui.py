#!/usr/bin/env python3
# Author: JunyoungJung
# Date: 2026-09-16
"""설치된 데모의 화면 회귀 검사. 사용: python3 scripts/verify-demo-ui.py emulator-5554

앱 데이터는 유지하며 데모 화면만 재실행한다. 캡처/XML은 검증된 외장 SSD에 저장한다.
"""
import hashlib
import json
import pathlib
import plistlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

SERIAL = sys.argv[1]
PACKAGE = "io.github.jimmyjung.richmarkdown.demo"
PROJECT = pathlib.Path(__file__).resolve().parents[1]
VOLUME = pathlib.Path("/Volumes/990EVO-1TB")
info = plistlib.loads(subprocess.check_output(["diskutil", "info", "-plist", str(VOLUME)]))
assert (info["MountPoint"], info["VolumeUUID"], info["Internal"], info["WritableVolume"]) == (
    str(VOLUME), "85D9ECCC-1754-48CD-856D-C41DC3D56220", False, True,
), "외장 SSD 검증 실패"
key = PROJECT.name + "-" + hashlib.sha256(str(PROJECT).encode()).hexdigest()[:12]
OUTPUT = VOLUME / "Developer/AgentBuilds" / key / "ui-parity"
assert OUTPUT.resolve().is_relative_to(VOLUME)
OUTPUT.mkdir(parents=True, exist_ok=True)


def adb(*args):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], timeout=30)


def screen(name):
    # 화면 전환 중에는 덤프가 "null root node"로 실패하고 이전 덤프 파일이 남는다. 새 덤프가 나올 때까지 다시 받는다.
    for _ in range(20):
        adb("shell", "rm", "-f", "/sdcard/richmarkdown-ui.xml")
        if b"dumped to" in adb("shell", "uiautomator", "dump", "/sdcard/richmarkdown-ui.xml"):
            break
        time.sleep(0.5)
    else:
        raise AssertionError("화면 덤프 실패: " + name)
    data = adb("shell", "cat", "/sdcard/richmarkdown-ui.xml")
    (OUTPUT / (name + ".xml")).write_bytes(data)
    (OUTPUT / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))
    return ET.fromstring(data)


def find(tree, label):
    for node in tree.iter("node"):
        if label in (node.get("text"), node.get("content-desc")):
            return node
    raise AssertionError("화면 항목 없음: " + label)


def tap(tree, label):
    node = find(tree, label)
    assert node.get("enabled") == "true", "비활성 항목: " + label
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    time.sleep(0.3)


def is_selected(tree, label):
    """Compose selectable은 선택 상태를 라벨 노드의 클릭 가능한 부모에 checked로 싣는다."""
    node = find(tree, label)
    parents = {child: parent for parent in tree.iter("node") for child in parent}
    while node is not None and node.get("clickable") != "true":
        node = parents.get(node)
    assert node is not None, "클릭 가능한 항목 없음: " + label
    return "true" in (node.get("checked"), node.get("selected"))


def has_text_starting(tree, prefix):
    return any((node.get("text") or "").startswith(prefix) for node in tree.iter("node"))


def launch(activity, *extras):
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/." + activity, *extras)


launch("MainActivity")
home = screen("home")
for label in ["AI 챗봇 (Compose)", "AI 챗봇 (View)", "SSE 실시간 렌더링 (Compose)", "블록 편집 (Compose)",
              "코드 블록 확장 (Mermaid · Prism)", "샘플 쇼케이스 (Compose · View)"]:
    find(home, label)
tap(home, "AI 챗봇 (Compose)")
chat = screen("chat-compose")
find(chat, "원의 넓이 공식이 뭐야?")
tap(chat, "렌더 옵션")
options = screen("chat-options")
tap(options, "케이스 라벨 표시")
adb("shell", "input", "keyevent", "4")
chat = screen("chat-labels-hidden")
assert not any(n.get("text") == "인라인 수식 · baseline" for n in chat.iter("node"))
tap(chat, "재생")
time.sleep(14)
chat = screen("chat-replay-complete")
assert any("오차함수로 쓰면" in n.get("text", "") for n in chat.iter("node")), "긴 채팅 답변의 하단 미표시"
tap(chat, "뒤로")
find(screen("home-return"), "RichMarkdown Demo")

launch("ViewChatActivity")
chat = screen("chat-view")
find(chat, "원의 넓이 공식이 뭐야?")
find(chat, "뒤로 가기")
tap(chat, "재생")
# 같은 좌표로 바로 다시 재생하여 취소된 작업의 finally가 새 작업을 덮지 않는지 확인한다.
tap(chat, "재생")
time.sleep(14)
chat = screen("chat-view-replay-complete")
assert any("오차함수로 쓰면" in n.get("text", "") for n in chat.iter("node")), "View 재시작 후 하단 미표시"

launch("MainActivity")
tap(screen("home-code"), "코드 블록 확장 (Mermaid · Prism)")
code = screen("code-compose")
find(code, "검색 파이프라인")
# Compose Mermaid 블록 헤더: 복사·코드·미리 보기 버튼, 기본은 미리 보기(다이어그램).
for label in ["코드 복사", "코드", "미리 보기"]:
    find(code, label)
assert is_selected(code, "미리 보기") and not is_selected(code, "코드"), "다이어그램 블록의 기본 모드가 미리 보기가 아님"
assert not has_text_starting(code, "flowchart TD"), "미리 보기 모드에 Mermaid 원문 표시"
tap(code, "코드")
code = screen("code-compose-source")
assert is_selected(code, "코드") and not is_selected(code, "미리 보기"), "코드 버튼 선택 표시 없음"
assert has_text_starting(code, "flowchart TD"), "코드 모드에서 Mermaid 원문 미표시"
tap(code, "미리 보기")
code = screen("code-compose-preview")
assert not has_text_starting(code, "flowchart TD"), "미리 보기로 돌아온 뒤 Mermaid 원문 표시"
tap(code, "View")
code = screen("code-view")
find(code, "검색 파이프라인")
tap(code, "렌더 옵션")
options = screen("code-options")
for label in ["신택스 하이라이팅 (Prism)", "Mermaid 다이어그램", "다크 모드"]:
    find(options, label)
tap(options, "다크 모드")
adb("shell", "input", "keyevent", "4")
find(screen("code-dark"), "검색 파이프라인")

# 받는 중(열린 Mermaid 펜스 + 스트리밍 tail)은 두 렌더러 모두 다이어그램·컨트롤 없이 원문을 그린다.
launch("ShowcaseActivity", "--es", "section", "code", "--ez", "receiving", "true")
time.sleep(1)
receiving = screen("code-receiving-compose")
find(receiving, "코드 블록 확장 · 받는 중")
assert has_text_starting(receiving, "flowchart TD"), "Compose 받는 중 블록의 원문 미표시"
assert not any(n.get("content-desc") == "미리 보기" for n in receiving.iter("node")), "받는 중 블록에 다이어그램 컨트롤 표시"
tap(receiving, "View")
time.sleep(1)
assert has_text_starting(screen("code-receiving-view"), "flowchart TD"), "View 받는 중 블록의 원문 미표시"

launch("SseStreamingActivity")
sse = screen("sse-idle")
find(sse, "시작을 누르면 SSE 프레임이 도착하는 대로 렌더링합니다.")
for rate in ["5Hz", "20Hz", "60Hz"]:
    find(sse, rate)
tap(sse, "5Hz")
sse = screen("sse-slow")
tap(sse, "시작")
sse = screen("sse-running")
find(sse, "중지")
# Compose merges button enabled state into the clickable ancestor.
rate_nodes = [node for node in sse.iter("node")
              if any(child.get("text") in ["5Hz", "20Hz", "60Hz"] for child in node)]
assert len(rate_nodes) == 3, "속도 선택 버튼을 찾지 못함"
assert all(node.get("enabled") == "false" for node in rate_nodes), "스트리밍 중 속도 변경 가능"

jump_label = "답변 하단으로 이동"
for _ in range(15):
    sse = screen("sse-following")
    if has_text_starting(sse, "Kotlin으로는 이렇게 계산합니다."):
        break
else:
    raise AssertionError("스트리밍 중 새로 렌더링된 본문이 보이지 않음")
assert not any(n.get("content-desc") == jump_label for n in sse.iter("node")), "자동 추적 중 하단 버튼 표시"

def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))

def scroll_to_earlier_answer(tree):
    scrollables = (bounds(n) for n in tree.iter("node") if n.get("scrollable") == "true")
    x1, y1, x2, y2 = max(scrollables, key=lambda rect: rect[3] - rect[1])
    x = str((x1 + x2) // 2)
    adb("shell", "input", "swipe", x, str(y1 + (y2 - y1) // 4), x, str(y1 + (y2 - y1) * 3 // 4), "350")

for _ in range(3):
    scroll_to_earlier_answer(sse)
    sse = screen("sse-reading")
    if has_text_starting(sse, "정규분포의 넓이"):
        break
find(sse, jump_label)
heading = "정규분포의 넓이"
reading_position = bounds(find(sse, heading))
counter = next(n.get("text") for n in sse.iter("node") if re.match(r"\d+ 청크", n.get("text", "")))
sse = screen("sse-reading-with-new-chunks")
new_counter = next(n.get("text") for n in sse.iter("node") if re.match(r"\d+ 청크", n.get("text", "")))
assert new_counter != counter, "수동 스크롤 후 새 조각 미수신"
assert bounds(find(sse, heading)) == reading_position, "새 조각 수신 후 사용자의 스크롤 위치가 바뀜"
find(sse, "중지")
tap(sse, "중지")
sse = screen("sse-stopped")
tap(sse, jump_label)
sse = screen("sse-jumped-to-bottom")
assert not any(n.get("content-desc") == jump_label for n in sse.iter("node")), "하단 도착 후 이동 버튼이 남음"
tap(sse, "60Hz")
sse = screen("sse-fast")
tap(sse, "시작")
time.sleep(8)
sse = screen("sse-complete")
find(sse, "완료 ([DONE])")
find(sse, "시작")
assert any("오차함수로 쓰면" in n.get("text", "") for n in sse.iter("node")), "최종 답변 미표시"

launch("BlockEditorActivity")
editor = screen("block-editor")
document = next(n for n in editor.iter("node") if n.get("class") == "android.widget.EditText")
assert document.get("text", "").startswith("회의 노트"), "블록 편집기 미표시"
for label in ["블록 추가", "블록 종류 바꾸기, 현재 블록: 제목 1", "굵게", "기울임", "취소선", "인라인 코드", "키보드 닫기"]:
    find(editor, label)
# 제목 줄 끝에 caret을 두고 영문을 입력한 뒤 그 단어를 선택해 도구 모음의 굵게를 적용한다.
density = int(re.search(rb"(\d+)", adb("shell", "wm", "density")).group(1)) / 160
_, y1, x2, _ = map(int, re.findall(r"\d+", document.get("bounds")))
adb("shell", "input", "tap", str(x2 - int(30 * density)), str(y1 + int(32 * density)))
time.sleep(1)
adb("shell", "input", "text", "%sPhase3")
adb("shell", "input", "keycombination", "KEYCODE_SHIFT_LEFT", "KEYCODE_CTRL_LEFT", "KEYCODE_DPAD_LEFT")
time.sleep(0.5)
editor = screen("block-editor-typed")
assert any(n.get("text", "").startswith("회의 노트 Phase3") for n in editor.iter("node")), "입력한 글자 미반영"
tap(editor, "굵게")
tap(screen("block-editor-bold"), "렌더 옵션")
tap(screen("block-editor-options"), "Markdown 보기")
adb("shell", "input", "keyevent", "4")
editor = screen("block-editor-markdown")
assert any(n.get("text", "").startswith("# 회의 노트 **Phase3**") for n in editor.iter("node")), "굵게가 내보낸 Markdown에 없음"
tap(editor, "키보드 닫기")
print(json.dumps({"result": "passed", "checks": ["home", "chat-order", "chat-replay-bottom", "labels", "back",
    "native-chat-restart", "code-renderers", "diagram-controls", "dark", "receiving-code-block", "sse-speed-stop-restart-complete",
    "sse-follow-pause-jump", "block-editor-type-bold-export"],
    "evidence": str(OUTPUT)}, ensure_ascii=False))
