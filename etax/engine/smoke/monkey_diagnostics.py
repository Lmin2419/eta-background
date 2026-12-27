"""Keep only failure types and source locations from a disposable Monkey run."""
import re
import sys


FAILURE = re.compile(r"(CRASH:|ANR in|NOT RESPONDING:)\s+([\w.:-]+)")
CAUSE = re.compile(r"(?:Short Msg:|Caused by:)\s+((?:[\w$]+\.)*[\w$]+(?:Exception|Error))\b")
FRAME = re.compile(r"\bat (?:io\.github\.mangi\.eta|com\.eta\.shadow)\.[\w.$]+\([\w.]+:\d+\)")


def summarize(lines, package):
    seen = set()
    for line in lines:
        hit = FAILURE.search(line)
        if hit:
            kind = "crash" if hit[1] == "CRASH:" else "anr"
            target = "app" if hit[2].partition(":")[0] == package else "other"
            item = f"kind={kind} process={target}"
        elif "Monkey aborted" in line:
            item = "kind=abort"
        elif hit := CAUSE.search(line):
            item = "cause=" + hit[1]
        elif hit := FRAME.search(line):
            item = hit[0]
        else:
            continue
        if item not in seen:
            yield item
            seen.add(item)
            if len(seen) == 24:
                return


if __name__ == "__main__":
    for record in summarize(sys.stdin, sys.argv[1]):
        print(record)
