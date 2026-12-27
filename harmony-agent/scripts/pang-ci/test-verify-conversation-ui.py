"""Pure synthetic parser verification; no app, device or input access."""
import importlib.util
from pathlib import Path
import unittest
spec = importlib.util.spec_from_file_location("v", Path(__file__).with_name("verify-conversation-ui.py"))
v = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v)

Q1 = "id^=eta-conversation-row-,desc=PANG-Q1,longClickable=true"

class ConversationUiTests(unittest.TestCase):
    def good(self, **change):
        node = {"window":v.BUNDLE,"windowId":7,"id":"eta-conversation-row-virtual","longClick":True,"type":"Row","desc":"PANG-Q1"}
        node.update(change)
        return {"matches":[node],"selector":Q1}

    def test_unique_exact_owned_element(self):
        self.assertEqual(v.checked_window(self.good(), "row", Q1), 7)
        self.assertEqual(v.checked_window(self.good(), "action"), 7)

    def test_reject_other_hidden_covered_disabled(self):
        for change in ({"window":"synthetic-other"},{"windowId":None},{"hidden":True},{"covered":True},{"disabled":True}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                v.checked_window(self.good(**change), "row", Q1)

    def test_reject_ambiguous_missing_and_nonrow(self):
        for report in ({"matches":[]},{"matches":self.good()["matches"]*2},self.good(id="eta-composer"),self.good(longClick=False)):
            with self.subTest(report=report), self.assertRaises(ValueError):
                v.checked_window(report, "row", Q1)

    def test_absent_never_treats_foreign_or_hidden_as_absent(self):
        self.assertEqual(v.exact_absent({"matches":[]}),"absent")
        for report in ({"matches":None},self.good(window="synthetic-other"),self.good(hidden=True)):
            with self.subTest(report=report), self.assertRaises(ValueError):
                v.exact_absent(report)

    def test_diagnostic_counts_without_disclosing_content(self):
        report = {"matches":[self.good(text="private synthetic text")["matches"][0],
                             self.good(window="synthetic-other",id="foreign")["matches"][0]],"selector":Q1}
        result=v.diagnostic(report,"row",Q1)
        self.assertEqual(result,{"report_valid":True,"match_count":2,"own_count":1,"visible_own_count":1,
                                 "enabled_own_count":1,"own_window_count":1,"id_prefix_exact_count":1,
                                 "long_clickable_exact_count":1,"long_row_own_count":1,"row_type_exact_count":1,
                                 "desc_exact_count":1,"exact_title_row_count":1,
                                 "own_node_type_counts":{"Row":1,"other_or_missing":0},"gate":False})
        self.assertNotIn("private",str(result))
        self.assertEqual(v.diagnostic({"matches":None},"row",Q1),{"report_valid":False})
        self.assertTrue(v.diagnostic({"matches":[]},"absent")["gate"])
        self.assertFalse(v.diagnostic(self.good(hidden=True),"row",Q1)["gate"])
        self.assertTrue(v.diagnostic(self.good(),"row",Q1)["gate"])

    def test_pinned_long_click_strict_bool_and_id_separated(self):
        for invalid in ("true", 1, False, None):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                v.checked_window(self.good(longClick=invalid), "row", Q1)
        missing = self.good()
        missing["matches"][0].pop("longClick")
        with self.assertRaises(ValueError):
            v.checked_window(missing,"row",Q1)
        missing["matches"][0]["longClickable"]=True
        with self.assertRaises(ValueError):
            v.checked_window(missing,"row",Q1)
        alias_only=v.diagnostic(missing,"row",Q1)
        self.assertEqual(alias_only["id_prefix_exact_count"],1)
        self.assertEqual(alias_only["long_clickable_exact_count"],0)
        self.assertFalse(alias_only["gate"])
        wrong_id=v.diagnostic(self.good(id="other",type="Row"),"row",Q1)
        self.assertEqual(wrong_id["id_prefix_exact_count"],0)
        self.assertEqual(wrong_id["long_clickable_exact_count"],1)
        self.assertEqual(wrong_id["own_node_type_counts"],{"Row":1,"other_or_missing":0})
        self.assertFalse(wrong_id["gate"])
        other=v.diagnostic(self.good(type="private synthetic type"),"row",Q1)
        self.assertNotIn("private",str(other))
        self.assertEqual(v.checked_window(self.good(longClick=True),"row",Q1),7)

    def test_same_node_title_row_type_and_selector_required(self):
        for change in ({"desc":"PANG-BETA"},{"desc":"PANG-Q1 Running"},{"desc":None},
                       {"type":"List"},{"type":None},{"window":"foreign"}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                v.checked_window(self.good(**change),"row",Q1)
        for key in ("desc","type","id"):
            missing=self.good();missing["matches"][0].pop(key)
            with self.subTest(key=key), self.assertRaises(ValueError):
                v.checked_window(missing,"row",Q1)
        wrong_selector=self.good();wrong_selector["selector"]="id^=eta-conversation-row-,desc=PANG-BETA,longClickable=true"
        with self.assertRaises(ValueError):
            v.checked_window(wrong_selector,"row",Q1)
        with self.assertRaises(ValueError):
            v.checked_window(self.good(),"row")
        with self.assertRaises(ValueError):
            v.checked_window(self.good(),"row","arbitrary")
        self.assertTrue(v.diagnostic(self.good(),"row",Q1)["gate"])
        status=v.diagnostic(self.good(desc="PANG-Q1 Running"),"row",Q1)
        self.assertEqual(status["desc_exact_count"],0)
        self.assertFalse(status["gate"])
        self.assertNotIn("Running",str(status))

    def test_original_rounds_required(self):
        rounds=["installations=1","completed_chat_restart_rounds=0","fixture_exact_model_and_badge_same_window=true"]
        for i in range(1,4):
            rounds += [f"round={i} reply_visible=true pid_before={i}", "fixture_exact_model_and_badge_same_window=true",
                       f"round={i} persisted_question_reply_visible=true pid_after={i+1}",f"completed_chat_restart_rounds={i}"]
        r,s="\n".join(rounds),"APP_CHAT_RESTART_SMOKE_OK installations=1 chat_restart_rounds=3"
        self.assertEqual(v.original_completed(r,s,4),"original_three_rounds_verified")
        for bad_r,bad_s,bad_pid in ((r.replace("completed_chat_restart_rounds=2",""),s,4),
                                     (r.replace("pid_after=2","pid_after=1"),s,4),
                                     (r,"",4),(r,s,5)):
            with self.subTest(bad_pid=bad_pid), self.assertRaises(ValueError):
                v.original_completed(bad_r,bad_s,bad_pid)

if __name__ == "__main__":
    unittest.main()
