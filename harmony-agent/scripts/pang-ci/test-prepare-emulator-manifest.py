"""Pure synthetic manifest mapping tests; no real SDK or app build."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("stage", Path(__file__).with_name("prepare-emulator-manifest.py"))
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

class ManifestTests(unittest.TestCase):
    def test_only_device_types_change(self):
        original = {"module":{"deviceTypes":["phone","tablet"],"abilities":[{"name":"Synthetic"}],
                    "requestPermissions":[{"name":"ohos.permission.INTERNET"}]},
                    "other":{"synthetic":True}}
        expected = {"module":{"deviceTypes":["default"],"abilities":[{"name":"Synthetic"}],
                    "requestPermissions":[{"name":"ohos.permission.INTERNET"}]},
                    "other":{"synthetic":True}}
        self.assertEqual(m.emulator_manifest(original), expected)
        self.assertEqual(original["module"]["deviceTypes"], ["phone","tablet"])

    def test_refuses_unknown_base(self):
        for types in ([],["default"],["phone"],["phone","tablet","car"]):
            with self.subTest(types=types), self.assertRaises(ValueError):
                m.emulator_manifest({"module":{"deviceTypes":types}})

if __name__ == "__main__":
    unittest.main()
