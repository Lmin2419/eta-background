import unittest
from overlay_timing import parse

class TimingTest(unittest.TestCase):
    def test_late_layout_does_not_relabel_failed_assertion(self):
        text = """INSTRUMENTATION_STATUS: overlayControl39=commandMs=80 upEventMs=10 upDispatchMs=12 changedDrawMs=22
INSTRUMENTATION_STATUS: overlayTiming39=commandMs=80 upEventMs=11 upDispatchMs=14 firstShrinkMs=620 firstDrawMs=25 firstDrawAfterUpMs=25 settled500=false taps=1
INSTRUMENTATION_RESULT: failure=IllegalStateException
"""
        result = parse(text)
        self.assertFalse(result["result_ok"])
        self.assertFalse(result["overlay"]["settled500"])
        self.assertEqual(result["overlay"]["dispatchToLayoutShrinkMs"], 606)
        self.assertEqual(result["control"]["dispatchToChangedDrawMs"], 10)

    def test_missing_is_not_zero(self):
        text = """INSTRUMENTATION_STATUS: overlayTiming39=commandMs=40 upEventMs=-1 upDispatchMs=-1 firstShrinkMs=70 firstDrawMs=-1 firstDrawAfterUpMs=-1 settled500=false taps=0
INSTRUMENTATION_RESULT: failure=IllegalStateException
"""
        result = parse(text)
        self.assertIsNone(result["control"])
        self.assertIsNone(result["overlay"]["dispatchToDrawCallbackMs"])
        self.assertIsNone(result["overlay"]["dispatchToLayoutShrinkMs"])
        self.assertFalse(result["result_ok"])

if __name__ == "__main__":
    unittest.main()
