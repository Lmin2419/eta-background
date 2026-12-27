import unittest
from operations42 import swipe_evidence


class SwipeEvidence(unittest.TestCase):
    def test_only_a_complete_gesture_in_this_task_counts(self):
        good = "task=17 down=1 move=12 up=1 cancel=0"
        self.assertEqual("swipe down=1 move=12 up=1 cancel=0", swipe_evidence(good, 17))
        for bad in [good.replace("17", "117"), good.replace("12", "0"), good.replace("up=1", "up=0"),
                    good.replace("cancel=0", "cancel=1"), good + "\n" + good.replace("down=1", "down=2")]:
            with self.assertRaisesRegex(RuntimeError, "bad swipe stream"):
                swipe_evidence(bad, 17)
