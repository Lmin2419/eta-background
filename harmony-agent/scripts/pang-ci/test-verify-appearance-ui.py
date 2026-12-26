"""Synthetic in-memory/PIL cases only: do not operate an emulator."""
import copy, importlib.util, tempfile, unittest
from pathlib import Path
from PIL import Image
spec=importlib.util.spec_from_file_location("v",Path(__file__).with_name("verify-appearance-ui.py"))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)
PID,START,WIN=4020,104340,7
LOG="Wrote synthetic.jpeg (360x682 from a 360x682 crop at 0,38: window 7 (com.example.harmonyagent))."

def node(selector,text="",b=Ellipsis,**change):
    ident=v.SELECTORS[selector][0]
    n={"id":ident,"window":v.BUNDLE,"windowId":WIN,"type":"Text","text":text,
       "b":[.1,.2,.9,.4] if b is Ellipsis else b}
    n.update(change)
    return {"display":{"width":360,"height":720},"selector":selector,"matches":[n]}

def reports(stage):
    theme,scale=v.FRAME_STATES[stage]
    factor=.9 if stage=="system90" else 1
    return [
        node(v.WITNESS,f"PANG FIXTURE PID {PID} START {START}",[.1,.91,.9,.94]),
        node(v.THEME_CONTROL,"",[.08,.16,.92,.16+.09*factor],type="Row"),
        node(v.THEME_VALUE,theme,[.68,.18,.87,.205]),
        node(v.SCALE_CONTROL,"",[.08,.48,.92,.62],type="Row"),
        node(v.SCALE_VALUE,scale,[.75,.52,.86,.52+.03*factor]),
    ]

class AppearanceTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.path=Path(self.tmp.name)
    def tearDown(self):
        self.tmp.cleanup()
    def make_frame(self,stage,shade=None,before=None,after=None,log=LOG,size=(360,682)):
        if shade is None: shade=35 if stage=="dark100" else 235
        img=self.path/(stage+".jpeg")
        Image.new("L",size,shade).convert("RGB").save(img)
        return v.frame(before or reports(stage),after or reports(stage),stage,PID,START,WIN,log,img)

    def test_strict_own_witness_and_target(self):
        self.assertEqual(v.witness(reports("light100")[0],PID,START,WIN)[:3],(WIN,PID,START))
        self.assertEqual(v.own_node(node(v.THEME_CONTROL),v.THEME_CONTROL,window=WIN,action=True)[1],WIN)
        for bad in ({"window":"synthetic-other"},{"covered":True},{"hidden":True},{"windowId":8},{"id":"foreign"},{"b":None},{"b":[0,0,0,1]},{"b":[False,0,1,1]},{"disabled":True}):
            with self.subTest(bad=bad),self.assertRaises(ValueError):
                v.own_node(node(v.THEME_CONTROL,**bad),v.THEME_CONTROL,window=WIN,action=True)

    def test_no_wrong_selector_or_ambiguous(self):
        good=node(v.THEME_CONTROL);good["matches"]*=2
        with self.assertRaises(ValueError): v.own_node(good,v.THEME_CONTROL)
        with self.assertRaises(ValueError): v.own_node(node(v.THEME_CONTROL),"id=arbitrary")
        bad=node(v.THEME_CONTROL);bad["selector"]="id=foreign"
        with self.assertRaises(ValueError): v.own_node(bad,v.THEME_CONTROL)

    def test_marker_pid_start_strict(self):
        for text in ("PANG FIXTURE PID 4021 START 104340","PANG FIXTURE PID 4020 START 104341",
                     "PANG FIXTURE PID 4020 START 104340 extra","PANG FIXTURE PID 4020 START 0"):
            with self.subTest(text=text),self.assertRaises(ValueError):
                v.witness(node(v.WITNESS,text),PID,START,WIN)

    def test_exact_window_crop_receipt(self):
        self.assertEqual(v.crop_metadata(LOG,WIN,(360,720),(360,682)),(0,38,360,682))
        for bad in (LOG.replace("window 7","window 8"),LOG.replace("com.example.harmonyagent","synthetic-other"),
                    LOG.replace("360x682 from","320x600 from"),LOG.replace("0,38","1,38"),"no crop",LOG+"\n"+LOG):
            with self.subTest(bad=bad),self.assertRaises(ValueError): v.crop_metadata(bad,WIN,(360,720),(360,682))

    def test_frame_requires_actual_state_marker_and_geometry(self):
        result=self.make_frame("light100")
        self.assertEqual(result["theme_row_median_luma"],235)
        self.assertEqual(result["witness_before"],result["witness_after"])
        bad=reports("light100");bad[2]["matches"][0]["text"]="Dark"
        with self.assertRaises(ValueError): self.make_frame("light100",after=bad)
        bad=reports("light100");bad[1]["matches"][0]["b"][3]=.3
        with self.assertRaises(ValueError): self.make_frame("light100",after=bad)
        bad=reports("light100");bad[0]["matches"][0]["text"]="PANG FIXTURE PID 4021 START 104340"
        with self.assertRaises(ValueError): self.make_frame("light100",after=bad)
        with self.assertRaises(ValueError): self.make_frame("light100",size=(320,600))

    def test_pixel_and_geometry_positive_sequence(self):
        frames=[self.make_frame(stage) for stage in v.FRAME_STATES]
        result=v.compare(frames)
        self.assertTrue(result["same_own_process_all_frames"])
        self.assertTrue(result["light_dark_actual_pixels"])
        self.assertTrue(result["scale_shrink_restore_actual_geometry"])

    def test_unchanged_pixels_or_geometry_never_pass(self):
        frames=[self.make_frame(stage) for stage in v.FRAME_STATES]
        bad=copy.deepcopy(frames);bad[1]["theme_row_median_luma"]=235
        with self.assertRaises(ValueError): v.compare(bad)
        bad=copy.deepcopy(frames);bad[3]["theme_row_height_px"]=bad[2]["theme_row_height_px"]
        with self.assertRaises(ValueError): v.compare(bad)
        bad=copy.deepcopy(frames);bad[4]["scale_value_height_px"]=bad[3]["scale_value_height_px"]
        with self.assertRaises(ValueError): v.compare(bad)
        bad=copy.deepcopy(frames);bad[-1]["witness_after"]["start"]+=1
        with self.assertRaises(ValueError): v.compare(bad)

if __name__=="__main__":
    unittest.main()
