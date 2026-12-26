"""Synthetic local plans/results only; previewer, network and devices are never started."""
import importlib.util
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
spec=importlib.util.spec_from_file_location("v",Path(__file__).with_name("shard-plan.py"))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)
SHA="a"*40
RUN="123"
ATTEMPT="1"

class ShardTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.root=Path(self.temp.name)
        self.project=self.root/"project"
        self.scenes=self.project/"tests/ui";self.scenes.mkdir(parents=True)
        self.saved_catalog,self.saved_count=v.SCOPE_CATALOG,v.LEGACY_SCENE_COUNT
        old={}
        for i in range(13):
            p=self.scenes/f"scene-{i:02}.json";p.write_text(json.dumps({"name":f"scene-{i:02}","page":"pages/FoundationPreview"}))
            sha=hashlib.sha256(p.read_bytes()).hexdigest()
            old[p.name]={"name":f"scene-{i:02}","original_sha256":sha,"accepted_sha256":sha,"lines":["shell"] if i<6 else ["chat"]}
        v.LEGACY_SCENE_COUNT=13;v.SCOPE_CATALOG={"source_sha":v.LEGACY_SOURCE_SHA,"legacy":old,"approved_new_root":{}}
        self.received=self.root/"received";self.received.mkdir()
    def tearDown(self):
        v.SCOPE_CATALOG,v.LEGACY_SCENE_COUNT=self.saved_catalog,self.saved_count
        self.temp.cleanup()
    def plans(self,scope="all"):
        return v.manifests(self.project,SHA,RUN,ATTEMPT,scope)
    def artifacts(self,fail=None,scope="all"):
        for p in self.plans(scope):
            d=self.received/f"ui-report-shard-{ATTEMPT}-{p['shard']}";d.mkdir()
            (d/"shard-plan.json").write_text(json.dumps(p))
            summary=[]
            for s in p["scenes"]:
                n=s["name"];r=d/n;r.mkdir();ok=n!=fail
                (r/"result.json").write_text(json.dumps({"scenario":n,"ok":ok,"steps":[]}))
                (r/"actual.jpg").write_bytes(b"synthetic evidence")
                summary.append(f"| {n} | {'pass' if ok else '**FAIL** strict synthetic assertion'} |")
            (d/"summary.md").write_text("\n".join(summary))
    def test_five_exact_nonempty_disjoint(self):
        plans=self.plans()
        self.assertEqual([len(p["scenes"]) for p in plans],[3,3,3,2,2])
        self.assertEqual(len({s["path"] for p in plans for s in p["scenes"]}),13)
        self.assertEqual(plans,self.plans())
        v.plan(self.project,SHA,RUN,ATTEMPT,5,self.root/"p.json",self.root/"files.bin")
        self.assertEqual(len((self.root/"files.bin").read_bytes().split(b"\0"))-1,2)
    def test_empty_or_duplicate_rejected(self):
        (self.scenes/"dup.json").write_text('{"name":"scene-00"}')
        with self.assertRaises(ValueError): self.plans()
        for p in self.scenes.glob("*.json"): p.unlink()
        (self.scenes/"only.json").write_text('{"name":"only"}')
        with self.assertRaises(ValueError): self.plans()
    def test_explicit_line_preview_and_missing_manifest_fail(self):
        line=self.project/"tests/pang/desktop";line.mkdir(parents=True)
        page="pages/PangDesktopGroupedReferencePreview"
        (line/"grouped.json").write_text(json.dumps({"name":"desktop-grouped","page":page}))
        with self.assertRaises(ValueError): self.plans()
        (line/"preview-manifest.json").write_text(json.dumps([{"file":"grouped.json","page":page}]))
        with self.assertRaises(ValueError): self.plans()
        wrapper=self.project/"entry/src/main/ets"/(page+".ets");wrapper.parent.mkdir(parents=True);wrapper.touch()
        profile=self.project/"entry/src/main/resources/base/profile/main_pages.json";profile.parent.mkdir(parents=True);profile.write_text('{"src":["pages/Index"]}')
        self.assertEqual(sum(len(p["scenes"]) for p in self.plans()),14)
        self.assertIn(page,v.approved_preview_pages(self.project))
        profile.write_text(json.dumps({"src":[page]}))
        with self.assertRaises(ValueError): self.plans()
    def test_line_manifest_rejects_mismatch_and_unknown_page(self):
        line=self.project/"tests/pang/library";line.mkdir(parents=True)
        (line/"project.json").write_text(json.dumps({"name":"project","page":"pages/FoundationPreview"}))
        m=line/"preview-manifest.json"
        for page in ("pages/Index","pages/PangProjectHubPreview"):
            m.write_text(json.dumps([{"file":"project.json","page":page}]))
            with self.assertRaises(ValueError): self.plans()
        m.write_text(json.dumps([{"file":"project.json","page":"pages/FoundationPreview"}]))
        self.assertEqual(sum(len(p["scenes"]) for p in self.plans()),14)
        (line/"extra.json").write_text('{}')
        with self.assertRaises(ValueError): self.plans()
    def test_exact_child_scope_and_bounded_matrix(self):
        self.assertEqual(v.scope_for_ref("refs/heads/harmony/pang"),"all")
        self.assertEqual(v.scope_for_ref("refs/heads/harmony/pang-41-base"),"all")
        self.assertEqual(v.scope_for_ref("refs/heads/harmony/pang-41-shell"),"shell")
        with self.assertRaises(ValueError):v.scope_for_ref("refs/heads/harmony/pang-41-shell-extra")
        with self.assertRaises(ValueError):self.plans("tools")
        plans=self.plans("shell");self.assertEqual([len(p["scenes"]) for p in plans],[3,3]);self.assertTrue(all(p["scope"]=="shell" and p["shards"]==2 for p in plans))
        self.assertEqual({s["name"] for p in plans for s in p["scenes"]},{f"scene-{i:02}" for i in range(6)})
        other={s["name"] for p in self.plans("chat") for s in p["scenes"]};self.assertEqual(len(other),7)
        self.artifacts(scope="shell");out=self.root/"report"
        self.assertTrue(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"success","shell"))
        result=json.loads((out/"shard-summary.json").read_text());self.assertEqual((result["scope"],result["shards"],result["total"],result["pass"],result["verified_shard_union"]),("shell",2,6,6,True))
    def test_wrong_scope_receipt_cannot_pass(self):
        self.artifacts(scope="shell");out=self.root/"report"
        self.assertFalse(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"success","chat"))
        self.assertFalse(json.loads((out/"shard-summary.json").read_text())["verified_shard_union"])
    def test_legacy_hash_and_unknown_root_fail_closed(self):
        p=self.scenes/"scene-00.json";p.write_text(p.read_text()+" ")
        with self.assertRaises(ValueError):self.plans("shell")
        p.write_text(p.read_text().rstrip());extra=self.scenes/"new-root.json";extra.write_text(json.dumps({"name":"new-root","page":"pages/FoundationPreview"}))
        with self.assertRaises(ValueError):self.plans()
        v.SCOPE_CATALOG["approved_new_root"][extra.name]={"name":"new-root","lines":["chat"]}
        self.assertEqual(sum(len(p["scenes"]) for p in self.plans("chat")),8)
        self.assertEqual(sum(len(p["scenes"]) for p in self.plans()),14)
        v.SCOPE_CATALOG["approved_new_root"][extra.name]["accepted_sha256"]=hashlib.sha256(extra.read_bytes()).hexdigest()
        self.assertEqual(sum(len(p["scenes"]) for p in self.plans("chat")),8)
        extra.write_text(extra.read_text()+" ")
        with self.assertRaises(ValueError): self.plans("chat")
    def test_complete_actual_pass(self):
        self.artifacts();out=self.root/"report"
        self.assertTrue(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"success"))
        s=json.loads((out/"shard-summary.json").read_text())
        self.assertEqual((s["total"],s["pass"],s["actual_scene_results"],s["verified_shard_union"]),(13,13,13,True))
    def test_failure_keeps_exact_union_and_evidence(self):
        self.artifacts("scene-02");out=self.root/"report"
        self.assertFalse(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"failure"))
        s=json.loads((out/"shard-summary.json").read_text())
        self.assertEqual((s["pass"],s["actual_scene_results"],s["verified_shard_union"]),(12,13,True))
        self.assertIn("strict synthetic assertion",(out/"summary.md").read_text())
        self.assertTrue((out/"scene-02"/"actual.jpg").is_file())
    def test_missing_shard_or_wrong_sha_not_pass(self):
        self.artifacts()
        bad=self.received/"ui-report-shard-1-2"/"shard-plan.json"
        data=json.loads(bad.read_text());data["source_sha"]="b"*40;bad.write_text(json.dumps(data))
        out=self.root/"report"
        self.assertFalse(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"success"))
        self.assertFalse(json.loads((out/"shard-summary.json").read_text())["verified_shard_union"])
    def test_actual_result_missing_or_wrong_state_not_pass(self):
        self.artifacts()
        result=self.received/"ui-report-shard-1-1"/"scene-00"/"result.json"
        result.write_text('{"scenario":"scene-00","ok":false}')
        out=self.root/"report"
        self.assertFalse(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"success"))
        self.assertEqual(json.loads((out/"shard-summary.json").read_text())["pass"],12)
    def test_matrix_failure_cannot_be_overwritten(self):
        self.artifacts();out=self.root/"report"
        self.assertFalse(v.aggregate(self.project,SHA,RUN,ATTEMPT,self.received,out,"failure"))
        s=json.loads((out/"shard-summary.json").read_text())
        self.assertEqual(s["pass"],13);self.assertFalse(s["matrix_success"])

if __name__=="__main__":
    unittest.main()
