#!/usr/bin/env python3
"""侦察脚本：找字、点字、收帧。只对一次性模拟器里的 PokerTH 本地局。"""
import io, re, subprocess, sys, time
from PIL import Image, ImageOps
import pytesseract
pkg, out = sys.argv[1:3]
T0 = time.time()
log = open(out + "/log.txt", "w")
def say(*a):
    line = f"{time.time()-T0:7.1f} " + " ".join(map(str, a)); print(line, flush=True); print(line, file=log, flush=True)
def adb(*a, t=60): return subprocess.run(["adb", *a], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=t).stdout
def sh(c): return adb("shell", c).decode(errors="replace").replace("\r", "")
n = 0
def shot(tag=None):
    global n
    im = Image.open(io.BytesIO(subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=subprocess.PIPE, timeout=60).stdout)).convert("RGB")
    if tag: n += 1; im.save(f"{out}/{n:03d}-{tag}.png")
    return im
def words(im):
    found = []
    for img in (im.convert("L"), ImageOps.invert(im.convert("L"))):
        d = pytesseract.image_to_data(img, config="--psm 11", output_type=pytesseract.Output.DICT)
        for i, w in enumerate(d["text"]):
            if w.strip() and float(d["conf"][i]) > 40: found.append((w, d["left"][i], d["top"][i], d["width"][i], d["height"][i]))
    return found
def tap(x, y): sh(f"input tap {x} {y}")
def tap_word(pattern, tag, tries=4):
    for _ in range(tries):
        im = shot(tag); ws = words(im); say(tag, [w[0] for w in ws][:40])
        hit = [w for w in ws if re.fullmatch(pattern, w[0], re.I)]
        if hit:
            w = hit[-1]; tap(w[1] + w[3] // 2, w[2] + w[4] // 2); say("tap", w); time.sleep(2); return True
        time.sleep(2)
    say("missing", pattern); return False
def launch():
    sh(f"monkey -p {pkg} -c android.intent.category.LAUNCHER 1"); time.sleep(14)
launch(); im = shot("first"); say([w[0] for w in words(im)])
if not sh(f"pidof {pkg}").strip():
    say("game is not running")
    for line in sh("logcat -d -v brief").splitlines():
        if re.search(r"(DEBUG  |AndroidRuntime|/Qt|/default|ndk_translation|PokerTH|pokerth)", line): say(line[:300])
    raise SystemExit(1)
sh(f"am force-stop {pkg}")
path = sh(f"find /data/data/{pkg}/ /data/local/tmp/play -name config.xml 2>/dev/null").split()
say("config", path)
if path:
    raw = adb("exec-out", "cat", path[0]).decode(errors="replace")
    for k, v in dict(GameSpeed=11, ShowFlipCardsAnimation=0, ShowFadeOutCardsAnimation=0, PlaySoundEffects=0, NumberOfPlayers=6).items():
        raw, c = re.subn(rf'(<{k} [^>]*value=")[^"]*', rf'\g<1>{v}', raw); say("set", k, c)
    open(out + "/config.xml", "w").write(raw)
    adb("push", out + "/config.xml", "/data/local/tmp/c.xml"); sh(f"cat /data/local/tmp/c.xml > {path[0]}")
launch()
tap_word("Local", "start")
tap_word("Start", "local")
time.sleep(3)
end = time.time() + float(sys.argv[3] if len(sys.argv) > 3 else 200)
last = None; k = 0
while time.time() < end:
    im = shot(); small = im.resize((54, 120)).tobytes()
    if small != last: k += 1; im.save(f"{out}/t{k:03d}.png"); last = small
    ws = words(im.crop((0, im.height * 3 // 4, im.width, im.height)))
    hit = [w for w in ws if re.match(r"(Next|Check|Call)", w[0])]
    if k < 12 or k % 10 == 0: say(k, [w[0] for w in ws])
    if hit: w = hit[-1]; tap(w[1] + w[3] // 2, im.height * 3 // 4 + w[2] + w[4] // 2)
say("frames", k)
