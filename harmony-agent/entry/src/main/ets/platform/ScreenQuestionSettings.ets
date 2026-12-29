// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { ScreenQuestionPreferences, shotPreferences } from '../core/pang/shell/screenQuestion49';

// A single value keeps the switch, hint and ignore count on the same revision.
// Opening again for each operation allows recovery after a denied first read.
export class ScreenQuestionSettings {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private open():preferences.Preferences{
    return preferences.getPreferencesSync(this.context,{name:'screen_question'});
  }
  read():ScreenQuestionPreferences{
    const prefs=this.open();
    const raw=prefs.getSync('state.v1','');
    if(raw==='')return shotPreferences(prefs.getSync('enabled',true)===true,
      Number(prefs.getSync('ignored',0)),prefs.getSync('hint',false)===true);
    if(typeof raw!=='string')throw Error('invalid capture preference');
    const value=JSON.parse(raw) as ScreenQuestionPreferences;
    if(!value||typeof value.enabled!=='boolean'||typeof value.hinted!=='boolean'||
      !Number.isInteger(value.ignored)||value.ignored<0)throw Error('invalid capture preference');
    return shotPreferences(value.enabled,value.ignored,value.hinted);
  }
  save(next:ScreenQuestionPreferences):void{
    const prefs=this.open();
    const previous=prefs.getSync('state.v1','');
    try{
      prefs.putSync('state.v1',JSON.stringify(next));
      prefs.flushSync();
    }catch(_){
      // putSync also changes the process cache. Undo that change before re-entry.
      prefs.putSync('state.v1',previous);
      throw Error('capture preference not saved');
    }
  }
}

export async function pickQuestionImage():Promise<string>{
  const options=new photoAccessHelper.PhotoSelectOptions();
  options.MIMEType=photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
  options.maxSelectNumber=1;
  const result=await new photoAccessHelper.PhotoViewPicker().select(options);
  if(result.photoUris.length===0)return '';
  if(result.photoUris.length!==1||!result.photoUris[0]?.trim())throw Error('invalid image selection');
  return result.photoUris[0];
}
