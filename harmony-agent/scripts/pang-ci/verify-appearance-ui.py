"""Pure fixed PANG appearance acceptance guards; no device/network access.

Input is authorized exact own-app selector JSON from pinned CLI and an already
verified own-app window crop. Output never serializes raw nodes or log text.
"""
import importlib.util
import json
import math
from pathlib import Path
import re
import statistics
import sys
from PIL import Image

BUNDLE = "com.example.harmonyagent"
REF = "refs/heads/harmony/pang-native-appearance-acceptance"
IDS = {
    "eta-fixture-process-witness", "eta-history-open", "eta-settings-open",
    "eta-appearance-open", "pang-appearance-theme", "pang-appearance-theme-light",
    "pang-appearance-theme-dark", "pang-appearance-theme-system",
    "pang-appearance-theme-value", "pang-interface-scale-open",
    "pang-interface-scale-input", "pang-interface-scale-confirm",
    "pang-interface-scale-value",
}
SELECTORS = {f"id={x}": (x, None) for x in IDS}
SELECTORS.update({
    "id=pang-interface-scale-input,text=90": ("pang-interface-scale-input", "90"),
    "id=pang-interface-scale-input,text=100": ("pang-interface-scale-input", "100"),
    "id=pang-appearance-theme-value,text=Light": ("pang-appearance-theme-value", "Light"),
    "id=pang-appearance-theme-value,text=Dark": ("pang-appearance-theme-value", "Dark"),
    "id=pang-appearance-theme-value,text=Follow system": ("pang-appearance-theme-value", "Follow system"),
    "id=pang-interface-scale-value,text=100%": ("pang-interface-scale-value", "100%"),
    "id=pang-interface-scale-value,text=90%": ("pang-interface-scale-value", "90%"),
})
WITNESS = "id=eta-fixture-process-witness"
THEME_CONTROL = "id=pang-appearance-theme"
THEME_VALUE = "id=pang-appearance-theme-value"
SCALE_CONTROL = "id=pang-interface-scale-open"
SCALE_VALUE = "id=pang-interface-scale-value"
FRAME_SELECTORS = (WITNESS, THEME_CONTROL, THEME_VALUE, SCALE_CONTROL, SCALE_VALUE)
FRAME_STATES = {
    "light100": ("Light", "100%"),
    "dark100": ("Dark", "100%"),
    "system100": ("Follow system", "100%"),
    "system90": ("Follow system", "90%"),
    "restored100": ("Follow system", "100%"),
}
MARKER = re.compile(r"PANG FIXTURE PID ([1-9][0-9]*) START ([1-9][0-9]*)\Z")
CROP = re.compile(r"Wrote [^\r\n]+ \(([1-9][0-9]*)x([1-9][0-9]*) from a ([1-9][0-9]*)x([1-9][0-9]*) crop at ([0-9]+),([0-9]+): window ([0-9]+) \(com\.example\.harmonyagent\)\)\.$")

def load(path):
    with open(path, encoding="utf-8") as stream:
        return json.load(stream)

def own_node(report, selector, *, window=None, action=False):
    if selector not in SELECTORS or not isinstance(report, dict) or report.get("selector") != selector:
        raise ValueError("not the exact fixed selector")
    display=report.get("display")
    if not isinstance(display,dict) or type(display.get("width")) is not int or type(display.get("height")) is not int:
        raise ValueError("display geometry missing")
    size=(display["width"],display["height"])
    if size != (360,720):
        raise ValueError("unexpected disposable guest display dimensions")
    matches=report.get("matches")
    if not isinstance(matches,list) or len(matches)!=1 or not isinstance(matches[0],dict):
        raise ValueError("unique own element required")
    node=matches[0]
    wid=node.get("windowId")
    expected_id, expected_text=SELECTORS[selector]
    if (node.get("window")!=BUNDLE or type(wid) is not int or wid<0
        or window is not None and wid!=window or node.get("hidden") or node.get("covered")
        or node.get("id")!=expected_id or (expected_text is not None and node.get("text")!=expected_text)):
        raise ValueError("exact visible own element required")
    if action and node.get("disabled"):
        raise ValueError("disabled own element")
    b=node.get("b")
    if (not isinstance(b,list) or len(b)!=4 or
        any(type(x) not in (int,float) or not math.isfinite(x) or not 0<=x<=1 for x in b)
        or b[0]>=b[2] or b[1]>=b[3]):
        raise ValueError("valid normalized bounds required")
    return node,wid,size,tuple(b)

def witness(report, expected_pid, expected_start=None, window=None):
    node,wid,size,_=own_node(report,WITNESS,window=window)
    if node.get("type")!="Text" or not isinstance(node.get("text"),str):
        raise ValueError("own process witness text unavailable")
    match=MARKER.fullmatch(node["text"])
    if not match or int(match[1])!=expected_pid or (expected_start is not None and int(match[2])!=expected_start):
        raise ValueError("own process witness changed")
    return wid,int(match[1]),int(match[2]),size

def crop_metadata(text, expected_window, display_size, image_size):
    rows=[CROP.search(line) for line in text.splitlines()]
    matches=[m for m in rows if m]
    if len(matches)!=1:
        raise ValueError("one exact official own-window crop receipt required")
    w,h,cw,ch,left,top,wid=map(int,matches[0].groups())
    # Official cropImage only scales down when maxDim is exceeded. The pinned
    # 360x720 disposable guest must be unscaled for direct pixel/geometry proof.
    if wid!=expected_window or (w,h)!=(cw,ch) or image_size!=(w,h) or left+cw>display_size[0] or top+ch>display_size[1]:
        raise ValueError("unscaled own crop geometry not proved")
    return left,top,cw,ch

def physical(b, display):
    w,h=display
    return tuple(x*(w if i%2==0 else h) for i,x in enumerate(b))

def inside_crop(b, display, crop):
    x1,y1,x2,y2=physical(b,display)
    l,t,w,h=crop
    # Reject out-of-window geometry (allow 1px CLI normalized rounding only).
    if x1<l-1 or y1<t-1 or x2>l+w+1 or y2>t+h+1:
        raise ValueError("control not wholly within own crop")
    return x1,y1,x2,y2

def crop_interior(b, display, crop):
    x1,y1,x2,y2=inside_crop(b,display,crop)
    l,t,w,h=crop
    bw,bh=x2-x1,y2-y1
    # Compare the interior of the actual stable theme row, avoiding its border.
    a=max(0,math.ceil(x1+bw*.2-l)); c=min(w,math.floor(x2-bw*.2-l))
    b1=max(0,math.ceil(y1+bh*.2-t)); d=min(h,math.floor(y2-bh*.2-t))
    if c-a<8 or d-b1<8:
        raise ValueError("real sample too small")
    return a,b1,c,d

def snapshot(reports,stage,pid,start,window):
    if stage not in FRAME_STATES or len(reports)!=len(FRAME_SELECTORS):
        raise ValueError("unsupported frame")
    expected_theme,expected_scale=FRAME_STATES[stage]
    witness(reports[0],pid,start,window)
    nodes=[own_node(report,selector,window=window) for report,selector in zip(reports,FRAME_SELECTORS)]
    if nodes[2][0].get("text")!=expected_theme or nodes[4][0].get("text")!=expected_scale:
        raise ValueError("actual visible appearance setting differs")
    return nodes

def frame(before,after,stage,pid,start,window,log,image):
    if stage not in FRAME_STATES:
        raise ValueError("unsupported frame")
    expected_theme,expected_scale=FRAME_STATES[stage]
    states=[snapshot(reports,stage,pid,start,window) for reports in (before,after)]
    if any(any(abs(a-b)>0.002 for a,b in zip(x[3],y[3])) for x,y in zip(*states)):
        raise ValueError("control geometry changed during capture")
    display=states[0][0][2]
    if any(n[2]!=display for nodes in states for n in nodes):
        raise ValueError("display geometry changed during capture")
    with Image.open(image) as shot:
        crop=crop_metadata(log,window,display,shot.size)
        for n in states[0]:
            inside_crop(n[3],display,crop)
        sample=crop_interior(states[0][1][3],display,crop)
        ink=statistics.median(shot.convert("L").crop(sample).getdata())
    def height(n):
        b=n[3];return round((b[3]-b[1])*display[1],3)
    return {"stage":stage,"pid":pid,"start":start,"window_id":window,
            "display":list(display),"crop":list(crop),"theme":expected_theme,"scale":expected_scale,
            "witness_before":{"pid":pid,"start":start},"witness_after":{"pid":pid,"start":start},
            "theme_row_height_px":height(states[0][1]),"scale_value_height_px":height(states[0][4]),
            "theme_row_median_luma":ink}

def compare(frames):
    if [x.get("stage") for x in frames]!=list(FRAME_STATES):
        raise ValueError("five ordered actual frames required")
    first=frames[0]
    for x in frames:
        if (x.get("pid"),x.get("start"),x.get("window_id"),x.get("display"))!=(first.get("pid"),first.get("start"),first.get("window_id"),first.get("display")):
            raise ValueError("process/window changed between frames")
        if (x.get("theme"),x.get("scale"))!=FRAME_STATES[x["stage"]]:
            raise ValueError("state frame mismatch")
        if x.get("witness_before")!={"pid":first["pid"],"start":first["start"]} or x.get("witness_after")!={"pid":first["pid"],"start":first["start"]}:
            raise ValueError("before/after process witness missing")
    light,dark,normal,small,restored=frames
    if not (light["theme_row_median_luma"]>=160 and dark["theme_row_median_luma"]<=100
            and light["theme_row_median_luma"]-dark["theme_row_median_luma"]>=80):
        raise ValueError("actual light/dark pixel contrast not proved")
    ratios={}
    for metric in ("theme_row_height_px","scale_value_height_px"):
        a,b,c=(normal[metric],small[metric],restored[metric])
        if not (all(type(v) in (int,float) and math.isfinite(v) and v>0 for v in (a,b,c))
                and .8<=b/a<=.98 and a-b>=1 and abs(c-a)<=2):
            raise ValueError("actual scale shrink and restoration geometry not proved")
        ratios[metric]={"normal":a,"small":b,"restored":c}
    return {"light_dark_actual_pixels":True,"scale_shrink_restore_actual_geometry":True,
            "same_own_process_all_frames":True,"system_setting_restored_in_app":True,"heights_px":ratios}

def main(args):
    op,*rest=args
    if op=="original":
        rounds,smoke,pid=rest
        spec=importlib.util.spec_from_file_location("conversation",Path(__file__).with_name("verify-conversation-ui.py"))
        v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)
        print(v.original_completed(Path(rounds).read_text(),Path(smoke).read_text(),int(pid)))
    elif op=="witness":
        path,pid,*expected=rest
        start,window=(map(int,expected) if expected else (None,None))
        w,p,s,_=witness(load(path),int(pid),start,window)
        print(w,p,s)
    elif op=="target":
        path,selector,window,mode=rest
        if mode not in ("action","read","input"): raise ValueError("unknown target mode")
        node,*_=own_node(load(path),selector,window=int(window),action=mode!="read")
        if mode=="input" and node.get("type")!="TextInput":
            raise ValueError("exact input is not an actual TextInput")
        print("verified_own_element")
    elif op=="snapshot":
        stage,pid,start,window,*paths=rest
        snapshot([load(p) for p in paths],stage,int(pid),int(start),int(window))
        print("verified_own_frame_precondition")
    elif op=="frame":
        stage,pid,start,window,log,image,*paths=rest
        if len(paths)!=10: raise ValueError("fixed before/after inputs required")
        print(json.dumps(frame([load(p) for p in paths[:5]],[load(p) for p in paths[5:]],
                               stage,int(pid),int(start),int(window),Path(log).read_text(),image),
                         separators=(",",":"),sort_keys=True))
    elif op=="compare":
        print(json.dumps(compare([load(p) for p in rest]),separators=(",",":"),sort_keys=True))
    else:
        raise ValueError("unknown operation")

if __name__=="__main__":
    main(sys.argv[1:])
