"""Pure validators for optional fixed local ALPHA/BETA conversation UI checks."""
import json, re, sys
BUNDLE = "com.example.harmonyagent"
# Only the fixed synthetic labels are valid A2 row targets. The caller sends
# the expected selector and the pinned CLI must echo that exact selector.
ROW_SELECTORS = {f"id^=eta-conversation-row-,desc={title},longClickable=true": title
                 for title in ("PANG-Q1","PANG-ALPHA","PANG-BETA")}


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

def checked_window(report, kind="read", expected_selector=None):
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
        expected_title = ROW_SELECTORS.get(expected_selector)
        if (expected_title is None or report.get("selector") != expected_selector
            or node.get("type") != "Row" or node.get("desc") != expected_title
            or not isinstance(node.get("id"), str) or not node["id"].startswith("eta-conversation-row-")
            or node.get("longClick") is not True):
            raise ValueError("not the intended exact accessible long-clickable conversation row")
    elif kind not in ("read", "action"):
        raise ValueError("unknown verification mode")
    return win

def exact_absent(report):
    if report["matches"] != []:
        raise ValueError("selector not strictly absent")
    return "absent"

def diagnostic(report, kind, expected_selector=None):
    # Fixed-selector counts and booleans only; no node text, id, raw content,
    # foreign identity, window value, or fault message.
    matches = report.get("matches") if isinstance(report, dict) else None
    if not isinstance(matches, list) or not all(isinstance(node, dict) for node in matches):
        return {"report_valid":False}
    own = [node for node in matches if node.get("window") == BUNDLE]
    visible = [node for node in own if type(node.get("windowId")) is int and node["windowId"] >= 0
               and not node.get("hidden") and not node.get("covered")]
    enabled = [node for node in visible if not node.get("disabled")]
    # Pinned @oniroproject/core 0.21.0 LayoutNode serializes longClick. The
    # selector DSL "longClickable" is only an attribute alias, not a JSON field.
    has_prefix = [node for node in enabled if isinstance(node.get("id"), str)
                  and node["id"].startswith("eta-conversation-row-")]
    long_click = [node for node in enabled if node.get("longClick") is True]
    row = [node for node in has_prefix if node.get("longClick") is True]
    expected_title = ROW_SELECTORS.get(expected_selector)
    exact_desc = [node for node in enabled if expected_title is not None and node.get("desc") == expected_title]
    exact_row_type = [node for node in enabled if node.get("type") == "Row"]
    exact_row = [node for node in row if node.get("type") == "Row" and expected_title is not None
                 and node.get("desc") == expected_title]
    # Only known fixed component type names can be recorded; other values are
    # aggregated, so no raw app labels, ids or foreign data are disclosed.
    known_types = ("Row","Column","Text","List","ListItem","Button","Search","TextInput","MenuItem")
    node_types = {kind:sum(node.get("type") == kind for node in own) for kind in known_types}
    node_types = {kind:count for kind,count in node_types.items() if count}
    node_types["other_or_missing"] = len(own)-sum(node_types.values())
    try:
        exact_absent(report) if kind == "absent" else checked_window(report, kind, expected_selector)
        gate = True
    except (ValueError, TypeError, KeyError):
        gate = False
    return {"report_valid":True,"match_count":len(matches),"own_count":len(own),
            "visible_own_count":len(visible),"enabled_own_count":len(enabled),
            "own_window_count":len({node["windowId"] for node in visible}),
            "id_prefix_exact_count":len(has_prefix),"long_clickable_exact_count":len(long_click),
            "long_row_own_count":len(row),"row_type_exact_count":len(exact_row_type),
            "desc_exact_count":len(exact_desc),"exact_title_row_count":len(exact_row),
            "own_node_type_counts":node_types,"gate":gate}

def main(args):
    mode, *rest = args
    if mode == "original":
        rounds, smoke, pid = rest
        with open(rounds, encoding="utf-8") as r, open(smoke, encoding="utf-8") as s:
            print(original_completed(r.read(), s.read(), int(pid)))
        return
    if mode == "diagnostic":
        kind, path, expected_selector = rest
        with open(path, encoding="utf-8") as f:
            report = json.load(f)
        print(json.dumps(diagnostic(report, kind, expected_selector), separators=(",", ":")))
        return
    path, expected_selector = rest
    with open(path, encoding="utf-8") as f:
        report = json.load(f)
    print(exact_absent(report) if mode == "absent" else checked_window(report, mode, expected_selector))

if __name__ == "__main__":
    main(sys.argv[1:])
