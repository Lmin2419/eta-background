"""Synthetic pixels and element trees only. No claim about real native frames."""
from copy import deepcopy
import importlib.util
from pathlib import Path
import unittest
from PIL import Image, ImageDraw
spec=importlib.util.spec_from_file_location('v',Path(__file__).with_name('verify-appearance-evidence.py'))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)

def candidate():
    records=[];images=[]
    for stage,theme,scale,row_h,label_h,level in zip(v.STAGES,['Light','Dark','Follow system','Follow system','Follow system'],['100%','100%','100%','90%','100%'],[60,60,60,54,60],[20,20,20,18,20],[240,28,240,240,240]):
        image=Image.new('RGB',(360,720),(level,level,level));ImageDraw.Draw(image).rectangle((50,110,70,130),fill=(255-level,)*3)
        ImageDraw.Draw(image).rectangle((50,250,90,270),fill=(255-level,)*3)
        nodes={}
        for id,text,rect in zip(v.IDS,['',theme,scale],[[20,90,320,row_h],[230,100,80,label_h],[270,250,60,label_h]]):
            nodes[id]={'matches':[{'id':id,'window':v.BUNDLE,'windowId':7,'rect':rect,'text':text}]}
        records.append({'stage':stage,'source':'native-own-window','bundle':v.BUNDLE,'windowId':7,'pid':11,'elements':nodes});images.append(image)
    return records,images

class Evidence(unittest.TestCase):
    def test_synthetic_positive(self):
        records,images=candidate();r=v.compare(records,images)
        self.assertEqual(r['stages_checked'],5);self.assertEqual(r['scale_row_ratio'],.9);self.assertEqual(r['scale_label_ratio'],.9)
    def test_reject_owner_id_ambiguous_missing_geometry_and_preview_source(self):
        records,images=candidate()
        mutations=[{'window':'other.synthetic'},{'id':'unrelated'},{'hidden':True},{'covered':True},{'windowId':8},{'rect':[0,0,400,60]}]
        for m in mutations:
            bad=deepcopy(records);bad[0]['elements'][v.IDS[0]]['matches'][0].update(m)
            with self.assertRaises(ValueError):v.compare(bad,images)
        bad=deepcopy(records);bad[0]['elements'][v.IDS[0]]['matches']*=2
        with self.assertRaises(ValueError):v.compare(bad,images)
        bad=deepcopy(records);bad[0]['source']='preview'
        with self.assertRaises(ValueError):v.compare(bad,images)
    def test_reject_same_theme_blank_frame_or_label_only_scale(self):
        records,images=candidate();same=list(images);same[1]=images[0]
        with self.assertRaises(ValueError):v.compare(records,same)
        blank=list(images);blank[1]=Image.new('RGB',(360,720),'black')
        with self.assertRaises(ValueError):v.compare(records,blank)
        bad=deepcopy(records)
        bad[3]['elements'][v.IDS[0]]['matches'][0]['rect'][3]=60
        bad[3]['elements'][v.IDS[2]]['matches'][0]['rect'][3]=20
        with self.assertRaises(ValueError):v.compare(bad,images)
    def test_reject_wrong_labels_process_and_unrestored_size(self):
        records,images=candidate();bad=deepcopy(records);bad[2]['elements'][v.IDS[1]]['matches'][0]['text']='Dark'
        with self.assertRaises(ValueError):v.compare(bad,images)
        bad=deepcopy(records);bad[3]['pid']=12
        with self.assertRaises(ValueError):v.compare(bad,images)
        bad=deepcopy(records);bad[4]['elements'][v.IDS[0]]['matches'][0]['rect'][3]=54
        with self.assertRaises(ValueError):v.compare(bad,images)
if __name__=='__main__':unittest.main()
