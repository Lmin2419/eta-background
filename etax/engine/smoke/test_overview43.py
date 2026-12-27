"""The Android 17 control must identify the entire synthetic card."""
import io
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from run import COLORS, Smoke


class CompactOverviewTest(unittest.TestCase):
    def frame(self, missing=None):
        image = Image.new("RGB", (720, 1280), (135, 135, 140))
        image.paste(COLORS["typed"], (370, 142, 612, 357))
        image.paste((253, 253, 253), (382, 154, 538, 190))
        image.paste((32, 32, 32), (370, 357, 612, 572))
        for i in range(10):
            if i != missing:
                x = 378 + 45 * (i % 5)
                y = 536 + 14 * (i // 5)
                image.paste((40 + i * 18, 69, 127), (x, y, x + 45, y + 14))
        stream = io.BytesIO()
        image.save(stream, format="PNG")
        return stream.getvalue()

    def test_requires_correct_swatch_and_every_button(self):
        payload = self.frame()
        self.assertEqual((491, 286), Smoke.compact_control_card(payload, "typed"))
        self.assertIsNone(Smoke.compact_control_card(payload, "initial"))
        for index in range(10):
            self.assertIsNone(Smoke.compact_control_card(self.frame(index), "typed"))

    def test_cannot_replace_original_recents_verdict(self):
        fixture = object.__new__(Smoke)
        payload = self.frame()
        xml = '<hierarchy><node package="com.android.launcher3" text="Eta Smoke"/></hierarchy>'
        with patch.object(fixture, "shell", side_effect=["dumped", xml] * 2), \
                patch.object(fixture, "main_frame", return_value=payload), patch.object(fixture, "record"):
            self.assertIsNone(fixture.overview_card("typed"))
            self.assertEqual((491, 286), fixture.overview_card("typed", "control-overview", require_swatch=True))
