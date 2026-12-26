#!/usr/bin/env python3
"""Flatten-and-merge an upstream Eta commit onto our tree.

上游的目录分得更细，这里换算成我们的再做三方合并。上游克隆放在仓库外面，只读。
--check 只报告每个文件和上游改动前差几行；<commit> 也可以写成 <旧>..<新>。

usage: upmerge.py <repo> <worktree> <commit> [--check] [--paths-only]

base   = transform(upstream <commit>^ file)
theirs = transform(upstream <commit> file)
ours   = worktree file at mapped path
Result written in place via `git merge-file` (conflict markers on conflict).
"""
import os, re, subprocess, sys, tempfile

repo, wt, commit = sys.argv[1], sys.argv[2], sys.argv[3]
check = "--check" in sys.argv
if ".." in commit:
    BASE, commit = commit.split("..", 1)
else:
    BASE = commit + "^"
ONLY = None
EXCL = []
for a in sys.argv[4:]:
    if a.startswith("--only="):
        ONLY = a[7:].split(",")
    if a.startswith("--exclude="):
        EXCL = a[10:].split(",")
ROOT = "io/github/mangi/eta/"
PKG = "io.github.mangi.eta."

PATH_RULES = [
    (r"agent/model/provider/(openai|anthropic|gemini)/", "agent/model/"),
    (r"agent/model/provider/", "agent/model/"),
    (r"agent/model/(catalog|format)/", "agent/model/"),
    (r"agent/tool/chat/", "agent/tool/"),
    (r"agent/voice/asr/", "agent/voice/"),
    (r"agent/runtime/(ipc|archive)/", "agent/runtime/"),
    (r"data/repository/(backup|catalog)/", "data/repository/"),
    (r"ui/screens/providers/", "ui/pages/providers/"),
    (r"ui/state/", "ui/app/"),
    (r"ui/components/chat/", "ui/components/"),
    (r"agent/terminal/files/", "agent/terminal/"),
    (r"agent/tool/device/", "agent/tool/"),
    (r"agent/tool/personal/", "agent/tool/"),
    (r"agent/voice/(audio|tts)/", "agent/voice/"),
    (r"ui/screens/voice/", "ui/voice/"),
    (r"ui/components/pane/", "ui/components/"),
    (r"agent/terminal/linux/", "agent/terminal/"),
    (r"agent/overlay/ui/", "agent/overlay/"),
    (r"ui/components/browser/", "ui/screens/browser/"),
]
PKG_RULES = [
    (r"agent\.model\.provider\.(openai|anthropic|gemini)\b", "agent.model"),
    (r"agent\.model\.provider\b", "agent.model"),
    (r"agent\.model\.(catalog|format)\b", "agent.model"),
    (r"agent\.tool\.chat\b", "agent.tool"),
    (r"agent\.voice\.asr\b", "agent.voice"),
    (r"agent\.runtime\.(ipc|archive)\b", "agent.runtime"),
    (r"data\.repository\.(backup|catalog)\b", "data.repository"),
    (r"ui\.screens\.providers\b", "ui.pages.providers"),
    (r"ui\.state\b", "ui.app"),
    (r"ui\.components\.chat\b", "ui.components"),
    (r"agent\.terminal\.files\b", "agent.terminal"),
    (r"agent\.tool\.device\b", "agent.tool"),
    (r"agent\.tool\.personal\b", "agent.tool"),
    (r"agent\.voice\.(audio|tts)\b", "agent.voice"),
    (r"ui\.screens\.voice\b", "ui.voice"),
    (r"ui\.components\.pane\b", "ui.components"),
    (r"agent\.terminal\.linux\b", "agent.terminal"),
    (r"agent\.overlay\.ui\b", "agent.overlay"),
    (r"ui\.components\.browser\b", "ui.screens.browser"),
]


def map_path(p):
    for a, b in PATH_RULES:
        p = re.sub(a, b, p)
    return p


def map_pkg(s):
    for a, b in PKG_RULES:
        s = re.sub(r"(?<=" + re.escape(PKG) + r")" + a, b, s)
    return s


def transform(text):
    if text is None:
        return None
    text = map_pkg(text)
    m = re.search(r"^package\s+([\w.]+)", text, re.M)
    pkg = m.group(1) if m else ""
    out, seen = [], set()
    for line in text.split("\n"):
        im = re.match(r"^import\s+([\w.]+)(\s+as\s+\w+)?\s*$", line)
        if im:
            name = im.group(1)
            if not im.group(2) and name.rsplit(".", 1)[0] == pkg:
                continue
            if line in seen:
                continue
            seen.add(line)
        out.append(line)
    return "\n".join(out)


def git(*args, cwd=repo, ok_fail=False):
    r = subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True)
    if r.returncode and not ok_fail:
        raise SystemExit(r.stderr)
    return r


def show(rev, path):
    r = git("show", f"{rev}:{path}", ok_fail=True)
    return r.stdout if r.returncode == 0 else None


changes = git("diff", "--name-status", "-M50%", BASE, commit).stdout.splitlines()
items = {}  # ourpath -> [basepath, theirpath]
for line in changes:
    parts = line.split("\t")
    st = parts[0]
    if st.startswith("R"):
        old, new = parts[1], parts[2]
    elif st == "A":
        old, new = None, parts[1]
    elif st == "D":
        old, new = parts[1], None
    else:
        old = new = parts[1]
    for p in (old, new):
        if p:
            key = map_path(p)
            ent = items.setdefault(key, [None, None])
    if ONLY and not any(x in (new or old) for x in ONLY):
        items.pop(map_path(new or old), None)
        continue
    if any(x in (new or old) for x in EXCL):
        items.pop(map_path(new or old), None)
        continue
    if old:
        items[map_path(old)][0] = old
    if new:
        items[map_path(new)][1] = new

for ours_rel, (oldp, newp) in sorted(items.items()):
    base = transform(show(BASE, oldp)) if oldp else None
    theirs = transform(show(commit, newp)) if newp else None
    path = os.path.join(wt, ours_rel)
    ours = open(path).read() if os.path.exists(path) else None
    if check:
        if base is not None and ours is not None:
            with tempfile.NamedTemporaryFile("w", delete=False) as fb:
                fb.write(base)
            r = subprocess.run(["diff", fb.name, path], capture_output=True, text=True)
            n = sum(1 for l in r.stdout.splitlines() if l[:1] in "<>")
            print(f"{n:5d}  {ours_rel}")
        else:
            print(f"  base={'y' if base is not None else 'n'} ours={'y' if ours is not None else 'n'} theirs={'y' if theirs is not None else 'n'}  {ours_rel}")
        continue
    if theirs is None:
        if ours is None:
            print(f"GONE      {ours_rel}")
        elif ours == base:
            os.remove(path)
            print(f"DELETED   {ours_rel}")
        else:
            print(f"DEL-DIRTY {ours_rel}  (upstream deleted; ours differs, kept)")
        continue
    if ours is None:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        open(path, "w").write(theirs)
        print(f"{'ADDED' if base is None else 'ADDED*'}     {ours_rel}")
        continue
    if base is None:
        base = ""
    with tempfile.TemporaryDirectory() as d:
        fb, ft = os.path.join(d, "base"), os.path.join(d, "theirs")
        open(fb, "w").write(base)
        open(ft, "w").write(theirs)
        r = subprocess.run(["git", "merge-file", "-L", "ours", "-L", "base", "-L", "upstream", path, fb, ft],
                           capture_output=True, text=True)
        print(f"{'CONFLICT ' + str(r.returncode) if r.returncode else 'MERGED   '} {ours_rel}")
