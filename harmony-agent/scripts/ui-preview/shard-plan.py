"""Deterministic five-way own-app preview planning/aggregation. No UI actions.

Every root tests/ui/*.json scene and explicitly registered own-line preview is assigned exactly once. Only fixed same-run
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
LEGACY_SCENE_COUNT = 43  # 25 号换成了真的试一试（approved_new_root）
LEGACY_SOURCE_SHA="926a07c48f4f6147489b3be64026ef10576a42b9"
SCOPE_CATALOG=json.loads(Path(__file__).with_name("legacy-scene-scope.json").read_text(encoding="utf-8"))
SAFE_FILE = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]*\.json\Z")
SAFE_NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]*\Z")

LEGACY_PAGES = ("pages/FoundationPreview", "pages/PangLocalRolePreview", "pages/PangLocalMemoryPreview")
# Only explicitly reviewed own-app preview wrappers; no production or device route.
LINE_PAGES = {
    "base": (),
    "shell": ("pages/PangLaunchHomePreview", "pages/PangQueuePreview", "pages/PangQueueDraftPreview", "pages/PangLanguagePreferencePreview", "pages/PangAdaptiveWorkspacePreview","pages/PangSettingsGallery49","pages/PangHomeGallery49","pages/PangSidebarPreview49","pages/PangSearchGallery49","pages/PangSafeModePreview49"),
    "chat": ("pages/PangNetworkPreview49","pages/PangConversationGallery49", "pages/PangContextRingPreview", "pages/PangThinkingPreview", "pages/PangCodeViewportPreview", "pages/PangPartialResponsePreview", "pages/PangMarkdownLinkPreview", "pages/PangMathOperatorPreview", "pages/PangCompactionSettingsInAppPreview", "pages/PangChatRecoveryPreview", "pages/PangSelectionCopyPreview", "pages/PangSelectionFailurePreview", "pages/PangSecureProfilePreview"),
    "model": ("pages/PangModelGallery49", "pages/PangModelPickerProductPreview", "pages/PangModelPickerPreview", "pages/PangModelProviderPreview", "pages/PangModelPresetPreview", "pages/PangUsageCommonPreview", "pages/PangUsagePreview", "pages/PangModelCatalogPreview", "pages/PangModelContextPreview"),
    "data": ("pages/PangSelectedCsvArtifactPreview", "pages/PangLocalLibraryPreview", "pages/PangUsageGallery49", "pages/PangArtifactGallery49"),
    "media": ("pages/PangSelectedPngPreview", "pages/PangSpeechRecoveryPreview", "pages/PangBoundSpeechPreview", "pages/PangGeneratedPreview"),
    "tasks": ("pages/PangPersonalRemindersPreview","pages/PangStartupNoticePreview","pages/PangScheduleReadRecoveryPreview"),
    "tools": ("pages/PangMcpSavedPreview","pages/PangSkillsGallery49","pages/PangToolsRecoveryPreview","pages/PangToolsReferencePreview"),
    "desktop": ("pages/PangDesktopLinkSettingsReferencePreview","pages/PangDesktopWorkspaceAdjustedPreview","pages/PangDesktopWorkspacePreview","pages/PangDesktopReadRecoveryPreview","pages/PangDesktopUnconfiguredReferencePreview", "pages/PangDesktopGroupedReferencePreview", "pages/PangDesktopLinkedPreview", "pages/PangDesktopSchedulesReferencePreview", "pages/PangDesktopToolsReferencePreview"),
    "library": ("pages/PangProjectHubPreview", "pages/PangMemoryOriginalLayoutPreview", "pages/PangCharacterOriginalLayoutPreview", "pages/PangCharacterGridPreview", "pages/PangMemorySeededLifecyclePreview", "pages/PangProjectHubArchivePreview", "pages/PangMemoryInAppPreview"),
}

def scope_for_ref(ref):
    prefix="refs/heads/harmony/pang-41-"
    if not isinstance(ref,str) or not ref.startswith("refs/"):
        raise ValueError("invalid workflow ref")
    if not ref.startswith(prefix): return "all"
    line=ref[len(prefix):]
    if line not in LINE_PAGES: raise ValueError("unknown Plan 41 line ref")
    return "all" if line=="base" else line

def fixed_root_catalog():
    catalog=SCOPE_CATALOG
    if catalog.get("source_sha")!=LEGACY_SOURCE_SHA: raise ValueError("legacy reference SHA differs")
    old=catalog.get("legacy");new=catalog.get("approved_new_root")
    if not isinstance(old,dict) or len(old)!=LEGACY_SCENE_COUNT or not isinstance(new,dict) or set(old)&set(new):
        raise ValueError("legacy scene catalog incomplete or ambiguous")
    for name,entry in list(old.items())+list(new.items()):
        if not SAFE_FILE.fullmatch(name) or not isinstance(entry,dict): raise ValueError("invalid fixed root scene identity")
        expected={"name","lines","original_sha256","accepted_sha256"} if name in old else ({"name","lines","accepted_sha256"} if "accepted_sha256" in entry else {"name","lines"})
        if set(entry)!=expected or not isinstance(entry["name"],str) or not SAFE_NAME.fullmatch(entry["name"]): raise ValueError("invalid fixed root scene entry")
        lines=entry["lines"]
        if not isinstance(lines,list) or not lines or any(not isinstance(line,str) or line not in LINE_PAGES for line in lines) or len(set(lines))!=len(lines):
            raise ValueError("unknown or missing scene responsibility")
        if any(not isinstance(entry[k],str) or not re.fullmatch(r"[0-9a-f]{64}",entry[k]) for k in ("original_sha256","accepted_sha256") if k in entry):
            raise ValueError("invalid legacy scene hash")
    return old,new

def registered_line_scenes(project):
    root=Path(project)/"tests/pang"
    if not root.exists(): return []
    if root.is_symlink() or not root.is_dir(): raise ValueError("unsafe line root")
    result=[]
    for line in sorted(root.iterdir(),key=lambda p:p.name):
        if not line.is_dir() or line.is_symlink(): raise ValueError("unsafe line entry")
        manifest=line/"preview-manifest.json"
        found=set(line.rglob("*.json"))-{manifest}
        if not found and not manifest.exists(): continue
        if line.name not in LINE_PAGES: raise ValueError("unregistered preview line")
        entries=read_json(manifest)
        if not isinstance(entries,list): raise ValueError("invalid line preview manifest")
        paths=set()
        for item in entries:
            if not isinstance(item,dict) or set(item)!={"file","page"}: raise ValueError("invalid line preview entry")
            file,page=item["file"],item["page"]
            if not isinstance(file,str) or not SAFE_FILE.fullmatch(file) or file==manifest.name: raise ValueError("unsafe line preview filename")
            if page not in LINE_PAGES[line.name]+LEGACY_PAGES: raise ValueError("unapproved own preview page")
            path=line/file
            if path in paths or path not in found or path.is_symlink() or not path.is_file(): raise ValueError("duplicate or missing line preview scene")
            paths.add(path)
            if read_json(path).get("page")!=page: raise ValueError("preview page differs from manifest")
            result.append(path)
        if paths!=found: raise ValueError("unlisted line preview scene")
    return result

def approved_preview_pages(project):
    project=Path(project)
    paths=registered_line_scenes(project)
    declared={read_json(p)["page"] for p in paths}
    extra=declared-set(LEGACY_PAGES)
    if extra:
        production=read_json(project/"entry/src/main/resources/base/profile/main_pages.json")["src"]
        for page in extra:
            wrapper=project/"entry/src/main/ets"/(page+".ets")
            if page in production or wrapper.is_symlink() or not wrapper.is_file(): raise ValueError("preview-only wrapper absent or exposed in production")
    return list(LEGACY_PAGES)+sorted(extra)

def scenarios(project):
    project=Path(project)
    root=project/"tests/ui"
    root_files=sorted(root.glob("*.json"),key=lambda p:p.name)
    old,new=fixed_root_catalog()
    root_names={p.name for p in root_files}
    if not set(old)<=root_names or root_names-set(old)-set(new):
        raise ValueError("missing legacy or unregistered root preview scene")
    files=root_files+registered_line_scenes(project)
    approved=set(approved_preview_pages(project))
    if len(files)<SHARDS:
        raise ValueError("not enough scenes to populate every shard")
    out=[];names=set()
    for p in files:
        if not SAFE_FILE.fullmatch(p.name) or p.is_symlink() or not p.is_file():
            raise ValueError("unsafe preview scene path")
        data=p.read_bytes();doc=json.loads(data)
        name=doc.get("name") if isinstance(doc,dict) else None
        page=doc.get("page") if isinstance(doc,dict) else None
        if page not in approved: raise ValueError("unapproved preview scene page")
        if not isinstance(name,str) or not SAFE_NAME.fullmatch(name) or name in ("summary.md","shard-summary.json","shard-plan.json","build.txt") or name in names:
            raise ValueError("missing, unsafe or duplicate preview scene name")
        names.add(name)
        sha=hashlib.sha256(data).hexdigest()
        if p.parent==root:
            entry=old.get(p.name) or new[p.name]
            if name!=entry["name"] or ("accepted_sha256" in entry and sha!=entry["accepted_sha256"]):
                raise ValueError("root scene identity or reviewed hash differs")
            lines=entry["lines"]
        else:
            lines=[p.relative_to(project).parts[2]]
        out.append({"path":p.relative_to(project).as_posix(),"name":name,"page":page,"sha256":sha,"lines":lines})
    # The runner uses -attempt1 to archive a previewer-native crash.
    if any(name+"-attempt1" in names for name in names):
        raise ValueError("scene name collides with preserved native retry directory")
    return out

def selected_scenes(project,scope):
    if scope!="all" and (scope not in LINE_PAGES or scope=="base"): raise ValueError("unknown preview scope")
    all_scenes=scenarios(project)
    selected=all_scenes if scope=="all" else [scene for scene in all_scenes if scope in scene["lines"]]
    if not selected: raise ValueError("empty line would incorrectly run full suite")
    return selected

def shard_count(scope,total):
    # Root/base preserve five independent runners; short child lines avoid four wasted SDK runners.
    return SHARDS if scope=="all" else min(SHARDS,max(1,(total+4)//5))

def manifests(project,sha,run,attempt,scope="all"):
    if not re.fullmatch(r"[0-9a-f]{40}",sha) or not re.fullmatch(r"[1-9][0-9]*",run) or not re.fullmatch(r"[1-9][0-9]*",attempt):
        raise ValueError("invalid workflow commit/run/attempt")
    all_scenes=selected_scenes(project,scope)
    count=shard_count(scope,len(all_scenes))
    plans=[]
    for shard in range(1,count+1):
        subset=all_scenes[shard-1::count]
        if not subset:
            raise ValueError("empty shard would incorrectly run full suite")
        plans.append({"schema":"pang-ui-shard-v2","source_sha":sha,"run_id":run,"attempt":attempt,"scope":scope,
                      "shard":shard,"shards":count,"total":len(all_scenes),"scenes":subset})
    if sorted(s["path"] for p in plans for s in p["scenes"])!=sorted(s["path"] for s in all_scenes):
        raise ValueError("unexpected shard partition")
    return plans

def plan(project,sha,run,attempt,shard,manifest,files,scope="all"):
    plans=manifests(project,sha,run,attempt,scope)
    if type(shard)is not int or not 1<=shard<=len(plans):
        raise ValueError("unknown shard")
    selected=plans[shard-1]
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

def aggregate(project,sha,run,attempt,received,report,matrix_result,scope="all"):
    plans=manifests(project,sha,run,attempt,scope)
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
    expected=selected_scenes(project,scope)
    if len(all_rows)!=len(expected):
        diagnostics.append("Unexpected expected-scene coverage")
    if matrix_result!="success":
        diagnostics.append(f"Matrix did not succeed ({matrix_result if matrix_result in ('failure','cancelled','skipped') else 'unknown'})")
    lines=["# UI preview test report","",f"Source SHA: {sha}","",f"Run {run}, attempt {attempt}; scope {scope}; {pass_count}/{len(expected)} passed across {len(plans)} independent shards.","",
           "| Scenario | Result |","| --- | --- |"]
    for s in expected:
        lines.append(f"| {s['name']} | {all_rows.get(s['name'],'**FAIL** no evidence')} |")
    if diagnostics:
        lines+=["","## Verification issues"]+[f"- {item}" for item in diagnostics]
    (report/"summary.md").write_text("\n".join(lines)+"\n",encoding="utf-8")
    summary={"source_sha":sha,"run_id":run,"attempt":attempt,"scope":scope,"shards":len(plans),"total":len(expected),
             "pass":pass_count,"fail_or_unverified":len(expected)-pass_count,
             "matrix_success":matrix_result=="success",
             "verified_shard_union":actual_dirs==expected_dirs and len(valid_manifests)==len(plans) and
                 sorted(seen_paths)==sorted(s["path"] for s in expected),
             "actual_scene_results":actual_results}
    (report/"shard-summary.json").write_text(json.dumps(summary,indent=2)+"\n",encoding="utf-8")
    return pass_count==len(expected) and not diagnostics

def main():
    p=argparse.ArgumentParser()
    sub=p.add_subparsers(dest="op",required=True)
    pages=sub.add_parser("pages");pages.add_argument("--project",required=True);pages.add_argument("--files",required=True);pages.add_argument("--ref",required=True)
    matrix=sub.add_parser("matrix");matrix.add_argument("--project",required=True);matrix.add_argument("--ref",required=True)
    for mode in ("plan","aggregate"):
        a=sub.add_parser(mode)
        for arg in ("project","sha","run","attempt","ref"):
            a.add_argument("--"+arg,required=True)
        if mode=="plan":
            a.add_argument("--shard",type=int,required=True);a.add_argument("--manifest",required=True);a.add_argument("--files",required=True)
        else:
            a.add_argument("--received",required=True);a.add_argument("--report",required=True)
            a.add_argument("--matrix-result",required=True)
    a=p.parse_args()
    scope=scope_for_ref(a.ref)
    if a.op=="matrix":
        total=len(selected_scenes(a.project,scope));count=shard_count(scope,total)
        if count>total: raise ValueError("empty shard matrix")
        print(json.dumps({"include":[{"shard":i,"total":count} for i in range(1,count+1)]},separators=(",",":")))
    elif a.op=="pages":
        selected={s["page"] for s in selected_scenes(a.project,scope)}
        pages=[p for p in approved_preview_pages(a.project) if p in LEGACY_PAGES or p in selected]
        Path(a.files).write_bytes(b"".join(p.encode()+b"\0" for p in pages))
    elif a.op=="plan":
        result=plan(a.project,a.sha,a.run,a.attempt,a.shard,a.manifest,a.files,scope)
        print(f"Preview scope {scope}; shard {a.shard}/{result['shards']}: {len(result['scenes'])}/{result['total']} scenes")
    else:
        sys.exit(0 if aggregate(a.project,a.sha,a.run,a.attempt,a.received,a.report,a.matrix_result,scope) else 1)

if __name__=="__main__":
    main()
