import { EtaHaptics } from './EtaHaptics';
// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/AppearanceSettingsRepository.kt,
// ui/app/StartupSplash.kt @ 3b1794d. Harmony platform port; Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { compactDensity49 } from '../core/pang/shell/compactWindow49';
import { commitAppearance } from '../core/eta/appearanceCommit';
import { common, ConfigurationConstant } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { window, display } from '@kit.ArkUI';
import { AppearanceSettingsRepository, AppearanceSettings, AppearanceStorage, AppearancePlatform } from '../core/eta/appearanceSettings';
class PreferenceAppearanceStorage implements AppearanceStorage {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private failure(reason:Error):Error{
    try{return new Error(this.context.resourceManager.getStringSync($r('app.string.settings_write_failed').id));}
    catch(_){return reason;}
  }
  private store():Promise<preferences.Preferences>{
    try{return preferences.getPreferences(this.context,{name:'eta_appearance'});}
    catch(error){return Promise.reject(error as Error);}
  }
  private async current(prefs:preferences.Preferences):Promise<string>{
    try{
      const value=await prefs.get('appearance','');
      return typeof value==='string'?value:'';
    }catch(error){throw error as Error;}
  }
  async read():Promise<string>{return this.current(await this.store());}
  async write(value:string):Promise<void>{
    try{
      const prefs=await this.store();
      const old=await this.current(prefs);
      await commitAppearance(old,value,
        async(next:string)=>{try{await prefs.put('appearance',next);}catch(error){throw error as Error;}},
        async()=>{try{await prefs.flush();}catch(error){throw error as Error;}},
        ()=>{console.warn('Could not restore the appearance record');});
    }catch(reason){
      throw this.failure(reason as Error);
    }
  }
}
export class EtaAppearance implements AppearancePlatform {
  readonly repository:AppearanceSettingsRepository;
  private context:common.UIAbilityContext;
  private stage:window.WindowStage|undefined=undefined;
  private contentReady:boolean=false;
  async keepScreenOn(enabled:boolean):Promise<void>{
    const stage=this.stage;
    if(!stage)throw Error('missing-window');
    const main=await stage.getMainWindow();
    if(this.stage!==stage)throw Error('window-changed');
    await main.setWindowKeepScreenOn(enabled);
  }
  private main?:window.Window;
  private lastDensity:number=0;
  private interfaceScale:number=1;
  private onFailure:(step:string)=>void;
  constructor(context:common.UIAbilityContext,changed:()=>void,report:(step:string)=>void=()=>{}){
    this.context=context;this.onFailure=report;
    this.repository=new AppearanceSettingsRepository(new PreferenceAppearanceStorage(context),this,changed);
  }
  private resized?: (size:window.Size)=>void;
  private displayDensity(main:window.Window):number{
    const displayId=main.getWindowProperties().displayId;
    if(displayId!==undefined){
      try{
        const density=display.getDisplayByIdSync(displayId).densityPixels;
        if(Number.isFinite(density)&&density>0)return density;
      }catch(_){ /* A folding display can disappear between the two calls. */ }
      this.onFailure('appearance.display');
    }
    return display.getDefaultDisplaySync().densityPixels;
  }
  private updateDensity(size:window.Size,initial?:window.Window):void{
    const stage=this.stage,main=initial||this.main;
    if(!stage||!main||(!initial&&!this.contentReady))return;
    if(!Number.isFinite(size.width)||size.width<=0)return;
    const platform=this.displayDensity(main);
    const baseline=platform*this.interfaceScale;
    const density=compactDensity49(baseline,size.width);
    if(density!==this.lastDensity){
      const previous=this.lastDensity;
      this.lastDensity=density;
      try{stage.setCustomDensity(density,true);}
      catch(e){
        this.lastDensity=previous;
        AppStorage.setOrCreate('pangWindowUnitRatio51',platform/(previous||platform));
        if(!initial)throw e as Error;
        this.onFailure('appearance.initialDensity');
        if(Number.isFinite(size.height)&&size.height>0)AppStorage.setOrCreate('pangWindowHeight49',size.height/(previous||platform));
        return;
      }
    }
    // Display density can change on unfold even if the layout density is unchanged.
    AppStorage.setOrCreate('pangWindowUnitRatio51',platform/density);
    if(Number.isFinite(size.height)&&size.height>0)AppStorage.setOrCreate('pangWindowHeight49',size.height/density);
  }
  detach():void{
    this.contentReady=false;
    try{if(this.resized)this.main?.off('windowSizeChange',this.resized);}
    catch(_){this.onFailure('appearance.offResize');}
    this.stage=undefined;this.main=undefined;this.resized=undefined;this.lastDensity=0;
  }
  async prepare(stage:window.WindowStage):Promise<void>{
    this.detach();this.stage=stage;await this.repository.load();
    // Match Android's first measure. A window can have zero bounds until
    // loadContent, so check it again after mounting without reapplying a scale.
    if(this.stage!==stage)return;
    try{
      const main=await stage.getMainWindow();
      if(this.stage!==stage)return;
      this.interfaceScale=this.repository.snapshot().interfaceScale;
      const rect=main.getWindowProperties().windowRect;
      this.updateDensity({width:rect.width,height:rect.height},main);
    }catch(_){if(this.stage===stage)this.onFailure('appearance.initialDensity');}
  }
  async afterContent():Promise<void>{
    const stage=this.stage;
    if(!stage)return;
    let main:window.Window;
    try{
      main=await stage.getMainWindow();
      if(!main)throw Error('Window is not ready');
    }catch(_){
      if(this.stage===stage){
        this.contentReady=true;
        this.onFailure('appearance.mainWindow');
      }
      return;
    }
    if(stage!==this.stage)return;
    if(this.main!==main){
      this.main=main;
      this.resized=(size:window.Size):void=>{
        if(this.stage!==stage||this.main!==main)return;
        try{this.updateDensity(size);}
        catch(_){this.onFailure('appearance.resize');}
      };
      try{main.on('windowSizeChange',this.resized);}
      catch(_){this.onFailure('appearance.onResize');}
    }
    this.contentReady=true;
    await this.applyWindow(this.repository.snapshot(),true);
  }
  async apply(settings:AppearanceSettings):Promise<void>{
    await this.applyWindow(settings,false);
  }
  private async applyWindow(settings:AppearanceSettings,initial:boolean):Promise<void>{
    EtaHaptics.enabled=settings.hapticsEnabled!==false;
    const mode=settings.themeMode==='light'?ConfigurationConstant.ColorMode.COLOR_MODE_LIGHT:settings.themeMode==='dark'?ConfigurationConstant.ColorMode.COLOR_MODE_DARK:ConfigurationConstant.ColorMode.COLOR_MODE_NOT_SET;
    try{
      this.context.getApplicationContext().setColorMode(mode);
      this.interfaceScale=settings.interfaceScale;
      if(this.main&&this.contentReady){
        const rect=this.main.getWindowProperties().windowRect;
        this.updateDensity({width:rect.width,height:rect.height},initial?this.main:undefined);
      }
    }catch(error){
      // Reject the whole update so the repository can reapply its snapshot.
      throw error as Error;
    }
    await this.refreshSystemBars(settings);
  }
  async configurationChanged():Promise<void>{
    if(this.contentReady&&!this.main&&this.stage){
      await this.afterContent();
      return;
    }
    if(this.main&&this.contentReady){
      try{
        const rect=this.main.getWindowProperties().windowRect;
        this.updateDensity({width:rect.width,height:rect.height});
      }catch(_){this.onFailure('appearance.configuration');}
    }
    await this.refreshSystemBars();
  }
  async refreshSystemBars(settings:AppearanceSettings=this.repository.snapshot()):Promise<void>{
    const dark=settings.themeMode==='dark'||settings.themeMode==='system'&&this.context.config.colorMode===ConfigurationConstant.ColorMode.COLOR_MODE_DARK;
    const stage=this.stage;
    if(!stage){AppStorage.setOrCreate('darkTheme',dark);return;}
    try{
      const main=await stage.getMainWindow();
      if(this.stage!==stage)return;
      await main.setWindowLayoutFullScreen(false);
      if(this.stage!==stage)return;
      const resources=this.context.resourceManager;
      const surface='#'+(resources.getColorSync($r('app.color.miuix_background').id)>>>0).toString(16).padStart(8,'0');
      const foreground='#'+(resources.getColorSync($r('app.color.miuix_on_background').id)>>>0).toString(16).padStart(8,'0');
      main.setWindowBackgroundColor(surface);
      // 系统栏透明，露出各页自己的底色，和安卓一样没有接缝。
      await main.setWindowSystemBarProperties({statusBarColor:'#00000000',navigationBarColor:'#00000000',statusBarContentColor:foreground,navigationBarContentColor:foreground});
      if(this.stage===stage)AppStorage.setOrCreate('darkTheme',dark);
    }catch(error){
      if(this.stage===stage)throw error as Error;
    }
  }
}
