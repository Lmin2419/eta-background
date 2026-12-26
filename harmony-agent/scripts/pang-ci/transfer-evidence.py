"""Pure bounded aggregation of already-observed one-file experimental receipts.

No SDK, filesystem, network, clock, task creation or evidence capture. Synthetic tests
do not constitute observations. Integrator must supply real observations with provenance;
this module does not authenticate a source or prove the app stayed running.
"""
import re

MAX_BYTES = 64 * 1024 * 1024
MAX_MS = 30 * 60 * 1000
MAX_RECORDS = 2048
STATES = {
    "initialized", "waiting", "running", "retrying", "paused", "stopped",
    "completed", "failed", "removed",
}
# Fixed categories only. Unknown API reason, including arbitrary prose, stays unknown.
REASONS = {
    "network-not-match", "app-background", "user-inactivated", "queue-full",
    "disconnected", "timeout", "protocol", "file-io", "other",
}

def integer(value, upper):
    return type(value) is int and 0 <= value <= upper

def aggregate(expected_bytes, expected_hash, observations):
    if (not integer(expected_bytes, MAX_BYTES) or expected_bytes == 0 or
        not isinstance(expected_hash, str) or not re.fullmatch(r"[0-9a-f]{64}", expected_hash) or
        not isinstance(observations, list) or len(observations) > MAX_RECORDS):
        raise ValueError("invalid evidence envelope")
    last_clock = None
    last_progress_clock = None
    max_callback_gap = None
    actual_callbacks = 0
    byte_regressions = 0
    invalid_records = 0
    actual_bytes = None
    known_total = None
    before = None
    after = None
    final_state = None
    final_reason = None
    final_tries = None
    final_query_complete = False
    terminal_clock = None
    file_verified = None
    file_clock = None
    for item in observations:
        if not isinstance(item, dict):
            invalid_records += 1
            continue
        timestamp = item.get("elapsedMs")
        if not integer(timestamp, MAX_MS) or (last_clock is not None and timestamp < last_clock):
            invalid_records += 1
            continue
        last_clock = timestamp
        source = item.get("source")
        if source in ("os-progress", "os-query"):
            processed, size = item.get("processed"), item.get("total")
            state = item.get("state")
            if (type(item.get("index")) is not int or item["index"] != 0 or
                not integer(processed, expected_bytes) or
                type(size) is not int or size not in (-1, expected_bytes) or
                not isinstance(state, str) or state not in STATES):
                invalid_records += 1
                continue
            point = item.get("point") if source == "os-query" else None
            if source == "os-query" and not (
                point == "terminal" or
                (point == "before" and before is None and after is None) or
                (point == "after" and before is not None and after is None)
            ):
                invalid_records += 1
                continue
            # A subsequent contradictory progress event invalidates a prior terminal claim.
            if terminal_clock is not None and source == "os-progress" and (
                state != "completed" or processed != expected_bytes or size != expected_bytes
            ):
                final_query_complete = False
            if actual_bytes is not None and processed < actual_bytes:
                byte_regressions += 1
            actual_bytes = processed
            known_total = None if size == -1 else size
            if source == "os-progress":
                actual_callbacks += 1
                if last_progress_clock is not None:
                    gap = timestamp - last_progress_clock
                    max_callback_gap = gap if max_callback_gap is None else max(max_callback_gap, gap)
                last_progress_clock = timestamp
            else:
                if point == "before":
                    before = (timestamp, processed)
                elif point == "after":
                    after = (timestamp, processed)
                final_state = state
                reason = item.get("reason")
                final_reason = reason if isinstance(reason, str) and reason in REASONS else None
                tries = item.get("tries")
                final_tries = tries if integer(tries, MAX_RECORDS) else None
                final_query_complete = point == "terminal" and state == "completed" and processed == expected_bytes and size == expected_bytes
                terminal_clock = timestamp if final_query_complete else None
        elif source == "own-file-verified":
            count, digest = item.get("bytes"), item.get("sha256")
            if not integer(count, MAX_BYTES) or not isinstance(digest, str) or not re.fullmatch(r"[0-9a-f]{64}", digest):
                invalid_records += 1
                continue
            file_verified = count == expected_bytes and digest == expected_hash
            file_clock = timestamp
        else:
            # A timer, lifecycle marker, estimate or sender's write count is not receiver evidence.
            invalid_records += 1
    delta = None
    if before is not None and after is not None and after[1] >= before[1]:
        delta = after[1] - before[1]
    return {
        "schema": "pang-transfer-evidence-aggregation-v1",
        "provenance": "caller-supplied-observations-not-authenticated",
        "expected_bytes": expected_bytes,
        "reported_processed_bytes": actual_bytes,
        "reported_known_total_bytes": known_total,
        "actual_progress_callback_count": actual_callbacks,
        "max_observed_progress_callback_gap_ms": max_callback_gap,
        "query_before_after_delta_bytes": delta,
        "reported_terminal_or_last_query_state": final_state,
        "reported_last_query_reason": final_reason,
        "reported_last_query_tries": final_tries,
        "own_file_matches_fixed_manifest": file_verified,
        "query_and_file_agree_on_completion": bool(final_query_complete and file_verified is True
            and terminal_clock is not None and file_clock is not None and file_clock >= terminal_clock
            and invalid_records == 0),
        "invalid_records": invalid_records,
        "processed_byte_regressions": byte_regressions,
        "continuous_background_transfer": "unknown",
        "longest_network_receive_gap_ms": None,
        "lockscreen_transfer": "unknown",
    }
