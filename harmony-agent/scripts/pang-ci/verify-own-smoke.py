"""Validate only fixed, app-owned synthetic emulator smoke observations."""
import json
import sys

BUNDLE = "com.example.harmonyagent"

def own_window(report, action):
    matches = [
        node for node in report["matches"]
        if node.get("window") == BUNDLE
        and type(node.get("windowId")) is int and node["windowId"] >= 0
        and not node.get("hidden") and not node.get("covered")
    ]
    if action:
        matches = [node for node in matches if not node.get("disabled")]
        if len(matches) != 1:
            raise ValueError("ambiguous/missing enabled app-owned element")
    if not matches or len({node["windowId"] for node in matches}) != 1:
        raise ValueError("visible exact app-owned element not in a single window")
    return matches[0]["windowId"]

def fixture_diagnostic(report):
    # Count only fixed-selector results; never serialize raw node text, app names,
    # screenshots, raw CLI errors or anything outside the exact own bundle.
    nodes = report["matches"]
    if not isinstance(nodes, list) or not all(isinstance(n, dict) for n in nodes):
        raise ValueError("malformed selector response")
    owned = [n for n in nodes if n.get("window") == BUNDLE]
    visible = [n for n in owned if type(n.get("windowId")) is int
               and n["windowId"] >= 0 and not n.get("hidden") and not n.get("covered")]
    try:
        own_window(report, False)
        gate = True
    except ValueError:
        gate = False
    return json.dumps({"match_count":len(nodes), "own_count":len(owned),
                       "visible_own_count":len(visible),
                       "visible_own_window_count":len({n["windowId"] for n in visible}),
                       "read_gate":gate}, separators=(",",":"))

def launch_diagnostic(report):
    smoke = report.get("smoke")
    if not isinstance(smoke, dict):
        smoke = {}
    return json.dumps({"bundle_exact": report.get("bundle") == BUNDLE,
                       "smoke_passed": smoke.get("passed") is True,
                       "alive": smoke.get("alive") is True,
                       "nonblank": smoke.get("blankScreen") is False,
                       "pid_valid": type(smoke.get("pid")) is int and smoke["pid"] > 0},
                      separators=(",", ":"))

def launch_pid(report):
    smoke = report["smoke"]
    if report["bundle"] != BUNDLE or smoke["passed"] is not True or (
        smoke["alive"] is not True or smoke["blankScreen"] is not False
    ) or type(smoke["pid"]) is not int or smoke["pid"] <= 0:
        raise ValueError("no verified live, nonblank own-app process")
    return smoke["pid"]

def signature_valid(report):
    profile = report["profile"]
    if (report["status"] != "valid" or report["signatureValid"] is not True
        or report["signer"] != "openharmony-dev" or report["hapBundleName"] != BUNDLE
        or profile["issuer"] != "pki_internal" or profile["bundleName"] != BUNDLE
        or profile["apl"] != "normal"
        or report.get("hapCompileSdkType") not in (None, "OpenHarmony")):
        raise ValueError("own-app normal public OpenHarmony signature not verified")
    return "Verified exact own bundle with valid normal OpenHarmony development signature."

def main():
    action, path = sys.argv[1:]
    with open(path) as f:
        report = json.load(f)
    if action == "window-action":
        print(own_window(report, True))
    elif action == "window-read":
        print(own_window(report, False))
    elif action == "fixture-diagnostic":
        print(fixture_diagnostic(report))
    elif action == "launch-diagnostic":
        print(launch_diagnostic(report))
    elif action == "launch":
        print(launch_pid(report))
    elif action == "signature":
        print(signature_valid(report))
    else:
        raise ValueError("unknown validation mode")

if __name__ == "__main__":
    main()
