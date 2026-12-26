#!/usr/bin/env python3
"""Read-only, bounded SDK declaration inventory. Never imports a native API or runs a guest.

The existing fetch-sdk.sh verifies/install SDK first. This script only corroborates that
fixed receipt and the installed metadata; it does not reverify the deleted archive.
Outputs fixed keys and relative source names, never file content or absolute paths.
"""
import json
import os
import re
import stat
from pathlib import Path

ARCHIVE_SHA = "130a438cbcddd46a2a5b09ee9925339cddf4cca99223329b860f96a5c72f338f"
VERSION = "26.0.0.38"
BASE = "sdk/linux/26.0.0/ets"
PIN_RECEIPT = "report/sdk-verified.txt"
META = BASE + "/oh-uni-package.json"
DEFAULT = BASE + "/api/device-define/default.json"
DECLARATION = BASE + "/api/@ohos.request.d.ts"
CAPABILITY = "SystemCapability.Request.FileTransferAgent"
MAX_BYTES = 2 * 1024 * 1024
DECLARATION_KEYS = (
    "agent_namespace", "download_action", "background_mode", "state_enum",
    "bounded_config", "timeout_config", "progress_fields", "task_info_fields",
    "task_lifecycle", "progress_callback", "create_promise", "show_promise", "remove_promise",
)

def read_fixed(root: Path, relative: str, limit: int) -> str | None:
    """Only exact regular SDK files under root; no glob, traversal, symlinks or devices."""
    try:
        path = root
        for part in Path(relative).parts:
            path = path / part
            info = path.lstat()
            if stat.S_ISLNK(info.st_mode):
                return None
        if not stat.S_ISREG(info.st_mode) or info.st_size > limit:
            return None
        with path.open("rb") as handle:
            raw = handle.read(limit + 1)
        if len(raw) > limit:
            return None
        return raw.decode("utf-8")
    except (OSError, UnicodeError):
        return None

def json_object(value: str | None) -> dict | None:
    if value is None:
        return None
    try:
        obj = json.loads(value)
        return obj if isinstance(obj, dict) else None
    except (ValueError, RecursionError):
        return None

def strip_comments(source: str) -> str:
    # Preserve quoted strings (notably event names), ignore comments including fake signatures.
    pattern = re.compile(r"""("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)|/\*.*?\*/|//[^\n]*""", re.S)
    return pattern.sub(lambda match: match.group(1) if match.group(1) else " ", source)

def block(source: str, keyword: str, name: str) -> str | None:
    found = list(re.finditer(r"\b" + keyword + r"\s+" + re.escape(name) + r"\s*\{", source))
    if len(found) != 1:
        return None
    start = found[0].end()
    # Braces in string literals aren't declaration boundaries.
    tokens = re.finditer(r"""("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)|[{}]""", source[start:])
    depth = 1
    for token in tokens:
        if token.group(1):
            continue
        depth += 1 if token.group(0) == "{" else -1
        if depth == 0:
            return source[start:start + token.start()]
    return None

def has(source: str | None, *patterns: str) -> bool | None:
    if source is None:
        return None
    return all(re.search(pattern, source) is not None for pattern in patterns)

def declaration_checks(source: str | None) -> dict[str, bool | None]:
    result = dict.fromkeys(DECLARATION_KEYS)
    if source is None:
        return result
    clean = strip_comments(source)
    request = block(clean, "namespace", "request")
    agent = block(request, "namespace", "agent") if request is not None else None
    if agent is None:
        # Unrecognized declaration format, not evidence that the API is absent.
        return result
    result["agent_namespace"] = True
    enum = lambda name: block(agent, "enum", name)
    interface = lambda name: block(agent, "interface", name)
    result["download_action"] = has(enum("Action"), r"(?:^|,)\s*DOWNLOAD\s*(?:=\s*(?:0|0x0+))?\s*(?:,|$)")
    result["background_mode"] = has(enum("Mode"), r"(?:^|,)\s*BACKGROUND\s*(?:=\s*(?:0|0x0+))?\s*(?:,|$)")
    result["state_enum"] = has(enum("State"), *[r"\b" + key + r"\s*=" for key in
        ("WAITING", "RUNNING", "RETRYING", "PAUSED", "STOPPED", "COMPLETED", "FAILED", "REMOVED")])
    result["bounded_config"] = has(interface("Config"), *[r"\b" + key + r"\??\s*:" for key in
        ("action", "mode", "url", "saveas", "retry", "redirect", "precise", "gauge")], r"\btimeout\?\s*:\s*Timeout\b")
    result["timeout_config"] = has(interface("Timeout"), r"\bconnectionTimeout\?\s*:\s*(?:number|int)\b",
        r"\btotalTimeout\?\s*:\s*(?:number|int)\b")
    result["progress_fields"] = has(interface("Progress"), *[r"\b" + key + r"\s*:" for key in ("index", "processed", "sizes", "state")])
    result["task_info_fields"] = has(interface("TaskInfo"), *[r"\b" + key + r"\s*:" for key in
        ("tid", "progress", "reason", "faults", "tries", "ctime", "mtime")])
    result["task_lifecycle"] = has(interface("Task"), r"\btid\s*:", r"\bstart\s*\(\s*\)\s*:\s*Promise\s*<\s*void\s*>",
        r"\bstop\s*\(\s*\)\s*:\s*Promise\s*<\s*void\s*>")
    result["progress_callback"] = has(interface("Task"), r"\bon\s*\(\s*\w+\s*:\s*['\"]progress['\"]\s*,\s*\w+\s*:\s*\(\s*\w+\s*:\s*Progress\s*\)\s*=>\s*void")
    result["create_promise"] = has(agent, r"\bfunction\s+create\s*\(\s*\w+\s*:\s*BaseContext\s*,\s*\w+\s*:\s*Config\s*\)\s*:\s*Promise\s*<\s*Task\s*>")
    result["show_promise"] = has(agent, r"\bfunction\s+show\s*\(\s*\w+\s*:\s*string\s*\)\s*:\s*Promise\s*<\s*TaskInfo\s*>")
    result["remove_promise"] = has(agent, r"\bfunction\s+remove\s*\(\s*\w+\s*:\s*string\s*\)\s*:\s*Promise\s*<\s*void\s*>")
    return result

def audit(root: Path) -> dict:
    receipt = read_fixed(root, PIN_RECEIPT, 4096)
    pinned = None if receipt is None else (
        receipt.splitlines().count(f"archive_sha256={ARCHIVE_SHA} verified=true") == 1
        and receipt.splitlines().count(f"ets: API 26 platform 26.0.0 version {VERSION}") == 1
    )
    metadata = json_object(read_fixed(root, META, 16384))
    meta_matches = None if metadata is None else (
        str(metadata.get("apiVersion")) == "26" and metadata.get("version") == VERSION
        and metadata.get("platformVersion") == "26.0.0"
    )
    default_has_capability = None
    checks = declaration_checks(None)
    # Do not inspect arbitrary/unpinned content if provenance does not corroborate the existing receipt.
    if pinned is True and meta_matches is True:
        default = json_object(read_fixed(root, DEFAULT, 131072))
        caps = None if default is None else default.get("SysCaps")
        if isinstance(caps, list) and caps and all(isinstance(x, str) for x in caps):
            default_has_capability = CAPABILITY in caps
        checks = declaration_checks(read_fixed(root, DECLARATION, MAX_BYTES))
    return {
        "schema": "pang-sdk-transfer-capability-v1",
        "expected_sdk_version": VERSION,
        "expected_archive_sha256": ARCHIVE_SHA,
        "existing_verification_receipt_matches_pin": pinned,
        "sdk_metadata_matches_pin": meta_matches,
        "default_definition_path": DEFAULT,
        "default_file_transfer_agent": default_has_capability,
        "declaration_path": DECLARATION,
        "declaration_checks": checks,
        "guest_runtime_capability": "unknown",
        "own_download_source_available": "unknown",
        "network_or_transfer_run": False,
    }

if __name__ == "__main__":
    # Standard existing CI root; if unavailable return an explicit unknown receipt.
    raw = os.environ.get("PANG_CI_ROOT")
    result = audit(Path(raw).resolve()) if raw else audit(Path("/nonexistent-pang-ci-sdk"))
    print(json.dumps(result, sort_keys=True, ensure_ascii=False, indent=2))
