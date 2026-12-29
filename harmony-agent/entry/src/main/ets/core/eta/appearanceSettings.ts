// Ported from app/src/main/kotlin/io/github/mangi/eta/data/model/AppearanceSettings.kt,
// data/repository/AppearanceSettingsRepository.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { decodeBar,encodeBar } from '../pang/shell/hubBar';
import { ACCENTS, GLOWS, PRESETS, INITIAL_ACCENT } from './appearanceColors';
export type AppearanceThemeMode='system'|'light'|'dark';
export type AppearanceTopBarBlurStyle='gaussian'|'progressive';
export interface AppearanceSettings {
  barSlots?:string;
  runtimeGlowShape?:'edge'|'top_bar';desktopGlowEnabled?:boolean;desktopGlowShape?:'edge'|'top_bar';
  customAccentArgb?:number;glowPalette?:string;themePreset?:string;
  themeMode:AppearanceThemeMode;monetEnabled:boolean;paletteStyle:string;accentColor:string;pureBlackEnabled:boolean;
  renderDiagnosticsEnabled?:boolean;blurEnabled:boolean;runtimeGlowEnabled:boolean;taskCompletionAlertsEnabled:boolean;topBarBlurStyle:AppearanceTopBarBlurStyle;
  swipeDismissEnabled:boolean;predictiveBackEnabled:boolean;interfaceScale:number;showTurnStats:boolean;foldFinishedProcess?:boolean;completionReviewEnabled:boolean;hapticsEnabled?:boolean;
}
export function normalizeInterfaceScale(value:number):number{return Number.isFinite(value)?Math.min(1.1,Math.max(.8,value)):1;}
export function defaultAppearance():AppearanceSettings{return {themeMode:'system',monetEnabled:false,paletteStyle:'tonal_spot',customAccentArgb:INITIAL_ACCENT,glowPalette:'follow',themePreset:'classic',accentColor:'system',pureBlackEnabled:false,renderDiagnosticsEnabled:false,foldFinishedProcess:true,blurEnabled:true,runtimeGlowEnabled:true,taskCompletionAlertsEnabled:true,topBarBlurStyle:'gaussian',swipeDismissEnabled:true,predictiveBackEnabled:true,interfaceScale:1,showTurnStats:true,completionReviewEnabled:true,hapticsEnabled:true};}
export function normalizeAppearance(value:Partial<AppearanceSettings>):AppearanceSettings{
  const next={...defaultAppearance(),...value};next.themeMode=['system','light','dark'].includes(next.themeMode)?next.themeMode:'system';
  if(next.barSlots!==undefined)next.barSlots=encodeBar(decodeBar(next.barSlots));
  next.topBarBlurStyle=next.topBarBlurStyle==='progressive'?'progressive':'gaussian';next.interfaceScale=normalizeInterfaceScale(next.interfaceScale);
  if (typeof next.monetEnabled!=='boolean') next.monetEnabled=false;
  if (!ACCENTS.includes(next.accentColor)&&next.accentColor!=='custom') next.accentColor='system';
  if (next.accentColor!=='system') next.monetEnabled=false;
  if (!GLOWS.includes(next.glowPalette||'')) next.glowPalette='follow';
  if (!PRESETS.includes(next.themePreset||'')) next.themePreset='classic';
  const argb=next.customAccentArgb;
  if (argb===undefined||!Number.isInteger(argb)||argb<0xff000000||argb>0xffffffff) next.customAccentArgb=INITIAL_ACCENT;
  next.renderDiagnosticsEnabled=next.renderDiagnosticsEnabled===true;
  if(typeof next.blurEnabled!=='boolean')next.blurEnabled=true;
  if(typeof next.swipeDismissEnabled!=='boolean')next.swipeDismissEnabled=true;
  if(typeof next.runtimeGlowEnabled!=='boolean')next.runtimeGlowEnabled=true;
  if(next.runtimeGlowShape!==undefined&&next.runtimeGlowShape!=='top_bar')next.runtimeGlowShape='edge';
  if(next.desktopGlowShape!==undefined&&next.desktopGlowShape!=='edge'&&next.desktopGlowShape!=='top_bar')delete next.desktopGlowShape;
  if(next.desktopGlowEnabled!==undefined&&typeof next.desktopGlowEnabled!=='boolean')delete next.desktopGlowEnabled;
  if(typeof next.hapticsEnabled!=='boolean')next.hapticsEnabled=true;
  if(typeof next.taskCompletionAlertsEnabled!=='boolean')next.taskCompletionAlertsEnabled=true;
  if(typeof next.completionReviewEnabled!=='boolean')next.completionReviewEnabled=true;
  if(typeof next.showTurnStats!=='boolean')next.showTurnStats=true;
  if(typeof next.foldFinishedProcess!=='boolean')next.foldFinishedProcess=true;
  return next;
}
export interface AppearanceStorage {read():Promise<string>;write(value:string):Promise<void>;}
export interface AppearancePlatform {apply(settings:AppearanceSettings):Promise<void>;}
/** Serializes platform apply + durable preferences. Failed writes restore the previous applied state. */
export class AppearanceSettingsRepository {
  private value=defaultAppearance();private tail:Promise<void>=Promise.resolve();private loading:Promise<void>|undefined;
  constructor(private storage:AppearanceStorage,private platform:AppearancePlatform,private changed:()=>void=()=>{},private recovered:()=>void=()=>{}){}
  snapshot():AppearanceSettings{return {...this.value};}
  load():Promise<void>{
    if(!this.loading)this.loading=(async()=>{
      const raw=await this.storage.read();let parsed:Partial<AppearanceSettings>={};
      try{const candidate:unknown=raw?JSON.parse(raw):{};
        if(!candidate||typeof candidate!=='object'||Array.isArray(candidate))throw Error('Invalid appearance');
        parsed=candidate as Partial<AppearanceSettings>;
      }catch(_){this.recovered();}
      // 先记住读到的设置，再应用。开机时窗口可能还没准备好，应用失败不能把用户存过的设置换成默认值。
      const value=normalizeAppearance(parsed);this.value=value;
      try{await this.platform.apply(value);}finally{this.changed();}
    })().catch(error=>{this.loading=undefined;throw error;});
    return this.loading;
  }
  update(patch:Partial<AppearanceSettings>):Promise<void>{const run=this.tail.then(async()=>{await this.load();const old=this.value,next=normalizeAppearance({...old,...patch});
    try{await this.platform.apply(next);await this.storage.write(JSON.stringify(next));}catch(error){try{await this.platform.apply(old);}catch(_){}throw error;}
    this.value=next;this.changed();});this.tail=run.catch(()=>{});return run;
  }
}
