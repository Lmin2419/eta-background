// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { ScreenQuestionPreferences, ShotStorage49, shotPreferences } from '../core/pang/shell/screenQuestion49';

// A single value keeps the switch, hint and ignore count on the same revision.
// Opening again for each operation allows recovery after a denied first read.
export class ScreenQuestionSettings implements ShotStorage49 {
  private static pending:Promise<void>=Promise.resolve();
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  // All windows and replacement owners read the same ArkData process cache.
  // A reopened page must wait for both flush and any rollback of the old page.
  private enqueue<T>(operation:()=>Promise<T>):Promise<T>{
    const result=ScreenQuestionSettings.pending.then(operation);
    ScreenQuestionSettings.pending=result.then(()=>{},()=>{});
    return result;
  }
  private open():Promise<preferences.Preferences>{
    return preferences.getPreferences(this.context,{name:'screen_question'});
  }
  read():Promise<ScreenQuestionPreferences>{return this.enqueue(()=>this.load());}
  save(next:ScreenQuestionPreferences):Promise<void>{return this.enqueue(()=>this.write(next));}
  // The user can reach settings while the initial read is still in flight.
  // Reserve this write immediately, preserving the last durable hint state.
  configure(on:boolean):Promise<ScreenQuestionPreferences>{
    return this.enqueue(async():Promise<ScreenQuestionPreferences>=>{
      const restored=await this.load();
      const next=shotPreferences(on,0,restored.hinted);
      await this.write(next);
      return next;
    });
  }
  private async load():Promise<ScreenQuestionPreferences>{
    const prefs=await this.open();
    const raw=await prefs.get('state.v1','');
    if(raw==='')return shotPreferences(await prefs.get('enabled',true)===true,
      Number(await prefs.get('ignored',0)),await prefs.get('hint',false)===true);
    if(typeof raw!=='string')throw Error('invalid capture preference');
    const value=JSON.parse(raw) as ScreenQuestionPreferences;
    if(!value||typeof value.enabled!=='boolean'||typeof value.hinted!=='boolean'||
      !Number.isInteger(value.ignored)||value.ignored<0)throw Error('invalid capture preference');
    return shotPreferences(value.enabled,value.ignored,value.hinted);
  }
  private async write(next:ScreenQuestionPreferences):Promise<void>{
    const prefs=await this.open();
    const previous=await prefs.get('state.v1','');
    try{
      await prefs.put('state.v1',JSON.stringify(next));
      await prefs.flush();
    }catch(_){
      // put changes the in-process cache even when the later flush fails.
      try{await prefs.put('state.v1',previous);}
      catch(_){await preferences.removePreferencesFromCache(this.context,{name:'screen_question'});}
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
