"""Mutate only an isolated git archive, never the working tree. No builds are published."""
from dataclasses import dataclass
from pathlib import Path
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
SOURCE = "app/src/main/kotlin/io/github/mangi/eta"


@dataclass(frozen=True)
class Mutation:
    file: str
    original: str
    changed: str
    tests: str


CASES = (
    Mutation("agent/subagent/SubagentActivitySnapshot.kt",
             "Character.isHighSurrogate(this[maxChars - 1])", "false", "CommercialBoundaryTest"),
    Mutation("agent/imagegen/GeneratedImageStore.kt",
             "if (sniffed != null) return sniffed", "if (sniffed != null) return mimeType", "CommercialBoundaryTest"),
    Mutation("agent/phone/PhoneOperation.kt", "if (value !in min..max)",
             "if (value !in min..max + 1)", "CommercialBoundaryTest"),
    Mutation("ui/screens/terminal/TerminalAutoFollow.kt", "!enabled || !layout.viewportMeasured",
             "!enabled", "CommercialBoundaryTest"),
    Mutation("ui/screens/characters/CharacterReaderDialog.kt", "offset - 1 else offset",
             "offset else offset", "CommercialBoundaryTest"),
    Mutation("agent/safety/ActionTimeline.kt", ".take(limit).toList()", ".take(0).toList()", "ActionTimelineTest"),
    Mutation("agent/scheduler/ScheduledTaskChains.kt", "after.size > ScheduledTask.MAX_CHAIN_STEPS",
             "after.size >= ScheduledTask.MAX_CHAIN_STEPS", "ScheduledTaskEventsAndChainsTest"),
    Mutation("agent/operate/ScreenPicture.kt", "if (points >= POINTS) changed++",
             "if (points < POINTS) changed++", "ScreenPictureTest"),
    Mutation("data/repository/EtaBackupValidation.kt", "if (row.revisionsJson.isNotBlank()) revisionConversationIds += row.id",
             "", "EtaBackup*Test"),
)


def apply_case(source, case):
    if source.count(case.original) != 1:
        raise ValueError("Mutation site changed: " + case.file)
    return source.replace(case.original, case.changed, 1)


def detected(suites, cases):
    if len(cases) != 1:
        return False
    case = cases[0]
    for suite in suites:
        for test in suite.iter("testcase"):
            if not test.get("classname", "").split(".")[-1].startswith(case.tests.split("*")[0]):
                continue
            for failure in test.findall("failure"):
                kind = failure.get("type", "").split(".")[-1]
                if kind in ("AssertionError", "ComparisonFailure"):
                    return True
                # Dropping a referenced revision rejects an otherwise valid round-trip.
                if (case.file.endswith("/EtaBackupValidation.kt") and
                        test.get("name") == "roleplayBackupRestoresCardsPersonaAvatarMemoryAndLargeSessionMetadata" and
                        kind == "EtaBackupException" and "EtaBackupValidation.kt:" in (failure.text or "")):
                    return True
    return False


def check(tree, cases, log):
    results = tree / "app/build/test-results/testDebugUnitTest"
    if results.exists():
        shutil.rmtree(results)
    command = ["bash", "gradlew", "--no-configuration-cache", "--max-workers=2", ":app:testDebugUnitTest"]
    for tests in sorted({case.tests for case in cases}):
        command.extend(["--tests", "*" + tests])
    with log.open("w") as stream:
        proc = subprocess.run(command, cwd=tree, stdout=stream, stderr=subprocess.STDOUT)
    suites = [ET.parse(xml).getroot() for xml in results.glob("TEST-*.xml")]
    if not suites or not sum(int(s.get("tests")) - int(s.get("skipped")) for s in suites):
        return "no result"
    if any(int(s.get("errors")) for s in suites):
        return "infrastructure error"
    failures = [f for suite in suites for f in suite.iter("failure")]
    if proc.returncode and failures:
        if detected(suites, cases):
            return "detected"
        return "inspect exception"
    return "inconclusive" if proc.returncode or failures else "passed"


def main():
    out = ROOT / "build/mutation-results"
    out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="eta-mutation-") as tmp:
        tree = Path(tmp)
        with subprocess.Popen(["git", "archive", "HEAD"], cwd=ROOT, stdout=subprocess.PIPE) as archive:
            subprocess.run(["tar", "xf", "-"], cwd=tree, stdin=archive.stdout, check=True)
        if archive.returncode:
            raise RuntimeError("Could not materialize the selected revision")
        subprocess.run(["bash", "etax/embed_engine.sh"], cwd=tree, check=True)
        if check(tree, CASES, out / "baseline.log") != "passed":
            raise RuntimeError("Baseline not green")
        rows = ["|位置|结果|", "|---|---|"]
        for case in CASES:
            path = tree / SOURCE / case.file
            original = path.read_text()
            try:
                path.write_text(apply_case(original, case))
                result = check(tree, [case], out / (path.stem + ".log"))
                rows.append(f"|{case.file}|{'survived' if result == 'passed' else result}|")
                (out / "report.md").write_text("\n".join(rows) + "\n")
            finally:
                path.write_text(original)
        print("\n".join(rows))
        return int(any(not row.endswith("|detected|") for row in rows[2:]))


if __name__ == "__main__":
    raise SystemExit(main())
