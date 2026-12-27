import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from monkey_diagnostics import summarize


class MonkeyDiagnosticsTest(unittest.TestCase):
    def test_failure_keeps_code_location_but_no_message_or_arguments(self):
        lines = [
            "// CRASH: io.github.mangi.etax:worker (pid 12)",
            "// Short Msg: java.lang.IllegalArgumentException: example details",
            "// Long Msg: document-name",
            "// at io.github.mangi.eta.Example.run(Example.kt:2) arguments",
            "E AndroidRuntime: at io.github.mangi.eta.Example.run(Example.kt:2)",
            "E AndroidRuntime: Caused by: android.view.WindowManager$BadTokenException: token",
            "E AndroidRuntime: at com.eta.shadow.Example.run(Example.kt:3)",
            "** Monkey aborted due to error.",
        ]
        self.assertEqual(list(summarize(lines, "io.github.mangi.etax")), [
            "kind=crash process=app", "cause=java.lang.IllegalArgumentException",
            "at io.github.mangi.eta.Example.run(Example.kt:2)",
            "cause=android.view.WindowManager$BadTokenException",
            "at com.eta.shadow.Example.run(Example.kt:3)", "kind=abort",
        ])

    def test_anr_does_not_expose_other_process_names_or_reasons(self):
        self.assertEqual(list(summarize([
            "ANR in io.github.mangi.etax.test (other)",
            "// NOT RESPONDING: io.github.mangi.etax (pid 333)",
            "Reason: input dispatching timed out in app-name",
        ], "io.github.mangi.etax")), ["kind=anr process=other", "kind=anr process=app"])
