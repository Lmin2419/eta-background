"""Pure validators for optional fixed local ALPHA/BETA conversation UI checks."""
import json, re, sys
BUNDLE = "com.example.harmonyagent"

def original_completed(rounds, smoke, final_pid):
    lines = rounds.splitlines()
    if lines.count("installations=1") != 1 or [
        x for x in lines if x.startswith("completed_chat_restart_rounds=")
    ] != [f"completed_chat_restart_rounds={i}" for i in range(4)]:
        raise ValueError("original three rounds absent")
    if lines.count("fixture_exact_model_and_badge_same_window=true") != 4:
        raise ValueError("original model gates absent")
    if smoke.splitlines().count("APP_CHAT_RESTART_SMOKE_OK installations=1 chat_restart_rounds=3") != 1:
        raise ValueError("original smoke not successful")
    previous = None
    for i in range(1, 4):
        a = [re.fullmatch(fr"round={i} reply_visible=true pid_before=([1-9][0-9]*)", x) for x in lines]
        b = [re.fullmatch(fr"round={i} persisted_question_reply_visible=true pid_after=([1-9][0-9]*)", x) for x in lines]
        a, b = [int(x[1]) for x in a if x], [int(x[1]) for x in b if x]
        if len(a) != 1 or len(b) != 1 or a[0] == b[0] or (previous is not None and a[0] != previous):
            raise ValueError("original process evidence incomplete")
        previous = b[0]
    if previous != final_pid:
        raise ValueError("not the original live process")
    return "original_three_rounds_verified"

def checked_window(report, kind="read"):
    matches = report["matches"]
    if not isinstance(matches, list) or len(matches) != 1 or not isinstance(matches[0], dict):
        raise ValueError("exactly one matched element required")
    node = matches[0]
    win = node.get("windowId")
    if node.get("window") != BUNDLE or type(win) is not int or win < 0 or node.get("hidden") or node.get("covered"):
        raise ValueError("not a visible verified own-app element")
    if kind != "read" and node.get("disabled"):
        raise ValueError("disabled element")
    if kind == "row":
        if not isinstance(node.get("id"), str) or not node["id"].startswith("eta-conversation-row-") or node.get("longClickable") is not True:
            raise ValueError("not the intended long-clickable conversation row")
    elif kind not in ("read", "action"):
        raise ValueError("unknown verification mode")
    return win

def exact_absent(report):
    if report["matches"] != []:
        raise ValueError("selector not strictly absent")
    return "absent"

def main(args):
    mode, *rest = args
    if mode == "original":
        rounds, smoke, pid = rest
        with open(rounds, encoding="utf-8") as r, open(smoke, encoding="utf-8") as s:
            print(original_completed(r.read(), s.read(), int(pid)))
        return
    path, = rest
    with open(path, encoding="utf-8") as f:
        report = json.load(f)
    print(exact_absent(report) if mode == "absent" else checked_window(report, mode))

if __name__ == "__main__":
    main(sys.argv[1:])
