"""Deterministic five-way own-app preview planning/aggregation. No UI actions.

Every root tests/ui/*.json scene is assigned exactly once. Only fixed same-run
artifacts are accepted, with exact source SHA, attempt, scene identity and hash.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import sys

SHARDS = 5
SAFE_FILE = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]*\.json\Z")
SAFE_NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]*\Z")

def scenarios(project):
    root=Path(project)/"tests"/"ui"
    files=sorted(root.glob("*.json"),key=lambda p:p.name)
    if len(files)<SHARDS:
        raise ValueError("not enough scenes to populate every shard")
    out=[];names=set()
    for p in files:
        if not SAFE_FILE.fullmatch(p.name) or p.is_symlink() or not p.is_file():
            raise ValueError("unsafe preview scene path")
        data=p.read_bytes();doc=json.loads(data)
        name=doc.get("name") if isinstance(doc,dict) else None
        if not isinstance(name,str) or not SAFE_NAME.fullmatch(name) or name in ("summary.md","shard-summary.json","shard-plan.json","build.txt") or name in names:
            raise ValueError("missing, unsafe or duplicate preview scene name")
        names.add(name)
        out.append({"path":f"tests/ui/{p.name}","name":name,"sha256":hashlib.sha256(data).hexdigest()})
    # The runner uses -attempt1 to archive a previewer-native crash.
    if any(name+"-attempt1" in names for name in names):
        raise ValueError("scene name collides with preserved native retry directory")
    return out

def manifests(project,sha,run,attempt):
    if not re.fullmatch(r"[0-9a-f]{40}",sha) or not re.fullmatch(r"[1-9][0-9]*",run) or not re.fullmatch(r"[1-9][0-9]*",attempt):
        raise ValueError("invalid workflow commit/run/attempt")
    all_scenes=scenarios(project)
    plans=[]
    for shard in range(1,SHARDS+1):
        subset=all_scenes[shard-1::SHARDS]
        if not subset:
            raise ValueError("empty shard would incorrectly run full suite")
        plans.append({"schema":"pang-ui-shard-v1","source_sha":sha,"run_id":run,"attempt":attempt,
                      "shard":shard,"shards":SHARDS,"total":len(all_scenes),"scenes":subset})
    if sorted(s["path"] for p in plans for s in p["scenes"])!=sorted(s["path"] for s in all_scenes):
        raise ValueError("unexpected shard partition")
    return plans

def plan(project,sha,run,attempt,shard,manifest,files):
    if type(shard)is not int or not 1<=shard<=SHARDS:
        raise ValueError("unknown shard")
    selected=manifests(project,sha,run,attempt)[shard-1]
    Path(manifest).write_text(json.dumps(selected,indent=2)+"\n",encoding="utf-8")
    Path(files).write_bytes(b"".join(s["path"].encode()+b"\0" for s in selected["scenes"]))
    return selected

def read_json(p):
    if p.is_symlink() or not p.is_file():
        raise ValueError("missing or unsafe JSON")
    return json.loads(p.read_text(encoding="utf-8"))

def copy_regular(src,dst):
    # Same-run untrusted artifact data is never executed. Reject links and copy
    # only files belonging to known scene or retry directories.
    if src.is_symlink():
        raise ValueError("artifact symlink")
    if src.is_dir():
        dst.mkdir(parents=True,exist_ok=False)
        for child in src.iterdir():
            copy_regular(child,dst/child.name)
    elif src.is_file():
        dst.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(src,dst)
    else:
        raise ValueError("unsupported artifact member")

def row_for(summary,name):
    prefix=f"| {name} | "
    rows=[line for line in summary.splitlines() if line.startswith(prefix) and line.endswith(" |")]
    if len(rows)!=1:
        raise ValueError("missing or duplicate scene summary")
    result=rows[0][len(prefix):-2]
    if not (result.startswith("pass") or result.startswith("**FAIL**")):
        raise ValueError("unrecognized scene summary")
    return result.replace("|","/")[:360]

def aggregate(project,sha,run,attempt,received,report,matrix_result):
    plans=manifests(project,sha,run,attempt)
    received=Path(received);report=Path(report)
    if report.exists():
        raise ValueError("report output must be new")
    report.mkdir(parents=True)
    all_rows={}
    diagnostics=[]
    pass_count=0
    actual_results=0
    valid_manifests=set()
    seen_paths=[]
    expected_dirs={f"ui-report-shard-{attempt}-{p['shard']}" for p in plans}
    actual_dirs={p.name for p in received.iterdir()} if received.is_dir() else set()
    if actual_dirs-expected_dirs:
        diagnostics.append("Unexpected shard artifact directory")
    for p in plans:
        source=received/f"ui-report-shard-{attempt}-{p['shard']}"
        try:
            if source.is_symlink() or read_json(source/"shard-plan.json")!=p:
                raise ValueError("exact shard manifest mismatch")
            shard_meta=report/"_shards"/str(p["shard"])
            shard_meta.mkdir(parents=True)
            for filename in ("shard-plan.json","summary.md","build.txt"):
                f=source/filename
                if f.exists():
                    copy_regular(f,shard_meta/filename)
            if (source/"summary.md").is_symlink():
                raise ValueError("unsafe summary")
            summary=(source/"summary.md").read_text(encoding="utf-8")
            allowed={"shard-plan.json","summary.md","build.txt"}
            allowed.update(s["name"] for s in p["scenes"])
            allowed.update(s["name"]+"-attempt1" for s in p["scenes"])
            if {x.name for x in source.iterdir()}-allowed:
                raise ValueError("unexpected artifact member")
            valid_manifests.add(p["shard"])
            seen_paths.extend(s["path"] for s in p["scenes"])
        except (OSError,ValueError,TypeError):
            diagnostics.append(f"Shard {p['shard']} missing or invalid evidence")
            for s in p["scenes"]:
                all_rows[s["name"]]="**FAIL** missing or invalid shard evidence"
            continue
        for s in p["scenes"]:
            name=s["name"]
            try:
                for directory in (name+"-attempt1",name):
                    d=source/directory
                    if d.exists() or d.is_symlink():
                        copy_regular(d,report/directory)
                detail=row_for(summary,name)
                result=read_json(source/name/"result.json")
                if not isinstance(result,dict) or result.get("scenario")!=name or type(result.get("ok")) is not bool:
                    raise ValueError("invalid result identity or state")
                if result["ok"]!=(detail.startswith("pass")):
                    raise ValueError("result and summary disagree")
                actual_results+=1
                if result["ok"]: pass_count+=1
                all_rows[name]=detail
            except (OSError,ValueError,TypeError):
                all_rows[name]="**FAIL** missing or invalid actual scene result"
    expected=scenarios(project)
    if len(all_rows)!=len(expected):
        diagnostics.append("Unexpected expected-scene coverage")
    if matrix_result!="success":
        diagnostics.append(f"Matrix did not succeed ({matrix_result if matrix_result in ('failure','cancelled','skipped') else 'unknown'})")
    lines=["# UI preview test report","",f"Source SHA: {sha}","",f"Run {run}, attempt {attempt}; {pass_count}/{len(expected)} passed across {SHARDS} independent shards.","",
           "| Scenario | Result |","| --- | --- |"]
    for s in expected:
        lines.append(f"| {s['name']} | {all_rows.get(s['name'],'**FAIL** no evidence')} |")
    if diagnostics:
        lines+=["","## Verification issues"]+[f"- {item}" for item in diagnostics]
    (report/"summary.md").write_text("\n".join(lines)+"\n",encoding="utf-8")
    summary={"source_sha":sha,"run_id":run,"attempt":attempt,"total":len(expected),
             "pass":pass_count,"fail_or_unverified":len(expected)-pass_count,
             "matrix_success":matrix_result=="success",
             "verified_shard_union":actual_dirs==expected_dirs and len(valid_manifests)==SHARDS and
                 sorted(seen_paths)==sorted(s["path"] for s in expected),
             "actual_scene_results":actual_results}
    (report/"shard-summary.json").write_text(json.dumps(summary,indent=2)+"\n",encoding="utf-8")
    return pass_count==len(expected) and not diagnostics

def main():
    p=argparse.ArgumentParser()
    sub=p.add_subparsers(dest="op",required=True)
    for mode in ("plan","aggregate"):
        a=sub.add_parser(mode)
        for arg in ("project","sha","run","attempt"):
            a.add_argument("--"+arg,required=True)
        if mode=="plan":
            a.add_argument("--shard",type=int,required=True);a.add_argument("--manifest",required=True);a.add_argument("--files",required=True)
        else:
            a.add_argument("--received",required=True);a.add_argument("--report",required=True)
            a.add_argument("--matrix-result",required=True)
    a=p.parse_args()
    if a.op=="plan":
        result=plan(a.project,a.sha,a.run,a.attempt,a.shard,a.manifest,a.files)
        print(f"Preview shard {a.shard}/{SHARDS}: {len(result['scenes'])}/{result['total']} scenes")
    else:
        sys.exit(0 if aggregate(a.project,a.sha,a.run,a.attempt,a.received,a.report,a.matrix_result) else 1)

if __name__=="__main__":
    main()
