"""Synthetic, pure parser tests. No emulator, input or device access."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("verify", Path(__file__).with_name("verify-own-smoke.py"))
v = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v)

class SmokeTests(unittest.TestCase):
    def node(self, **changes):
        return dict(window=v.BUNDLE, windowId=7, **changes)

    def test_visible_owned_selector(self):
        self.assertEqual(v.own_window({"matches":[self.node()]}, True), 7)

    def test_reject_other_and_covered_disabled(self):
        for node in ({"window":"synthetic.other","windowId":7},
                     self.node(covered=True),self.node(hidden=True),self.node(disabled=True)):
            with self.subTest(node=node), self.assertRaises(ValueError):
                v.own_window({"matches":[node]}, True)

    def test_reject_ambiguous_and_missing_window(self):
        with self.assertRaises(ValueError):
            v.own_window({"matches":[self.node(),self.node()]}, True)
        with self.assertRaises(ValueError):
            v.own_window({"matches":[{"window":v.BUNDLE}]}, False)

    def test_fixture_diagnostic_counts_without_disclosing_nodes(self):
        report={"matches":[self.node(text="PANG SYNTHETIC FIXTURE"),
                           self.node(hidden=True,text="private synthetic content"),
                           {"window":"synthetic.other","windowId":4,"text":"private synthetic text"}]}
        result=v.fixture_diagnostic(report)
        self.assertEqual(result,'{"match_count":3,"own_count":2,"visible_own_count":1,"visible_own_window_count":1,"read_gate":true}')
        self.assertNotIn("private",result)
        self.assertIn('"read_gate":false',v.fixture_diagnostic({"matches":[self.node(covered=True)]}))
        with self.assertRaises(ValueError):
            v.fixture_diagnostic({"matches":{}})

    def test_launch_diagnostic_only_booleans(self):
        report={"bundle":v.BUNDLE, "smoke":{"passed":False,"alive":True,"blankScreen":True,"pid":42,
                                           "raw":"private synthetic error"}}
        result=v.launch_diagnostic(report)
        self.assertEqual(result,'{"bundle_exact":true,"smoke_passed":false,"alive":true,"nonblank":false,"pid_valid":true}')
        self.assertNotIn("private",result)

    def test_launch_requires_live_nonblank_process(self):
        report={"bundle":v.BUNDLE,"smoke":{"passed":True,"alive":True,"blankScreen":False,"pid":42}}
        self.assertEqual(v.launch_pid(report),42)
        for field,value in (("alive",False),("blankScreen",None),("pid",0)):
            with self.subTest(field=field), self.assertRaises(ValueError):
                v.launch_pid(dict(report,smoke=dict(report["smoke"],**{field:value})))

    def test_signature_requires_own_normal_public_signer(self):
        report={"status":"valid","signatureValid":True,"signer":"openharmony-dev","hapBundleName":v.BUNDLE,
                "hapCompileSdkType":"OpenHarmony","profile":{"issuer":"pki_internal","bundleName":v.BUNDLE,"apl":"normal"}}
        self.assertIn("normal",v.signature_valid(report))
        for field,value in (("status","invalid"),("signer","other"),("hapBundleName","synthetic.other")):
            with self.subTest(field=field), self.assertRaises(ValueError):
                v.signature_valid(dict(report,**{field:value}))
        with self.assertRaises(ValueError):
            v.signature_valid(dict(report,profile=dict(report["profile"],apl="system_basic")))

if __name__=="__main__":
    unittest.main()
