import { EtaHaptics } from './EtaHaptics';
// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/AppearanceSettingsRepository.kt,
// ui/app/StartupSplash.kt @ 3b1794d. Harmony platform port; Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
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
  constructor(context:common.UIAbilityContext,changed:()=>void){this.context=context;this.repository=new AppearanceSettingsRepository(new PreferenceAppearanceStorage(context),this,changed);}
  async prepare(stage:window.WindowStage):Promise<void>{this.stage=stage;await this.repository.load();}
  async keepScreenOn(enabled:boolean):Promise<void>{
    const stage=this.stage;
    if(!stage)throw Error('missing-window');
    const main=await stage.getMainWindow();
    if(this.stage!==stage)throw Error('window-changed');
    await main.setWindowKeepScreenOn(enabled);
  }
  async afterContent():Promise<void>{this.contentReady=true;await this.apply(this.repository.snapshot());}
  async apply(settings:AppearanceSettings):Promise<void>{
    EtaHaptics.enabled=settings.hapticsEnabled!==false;
    const mode=settings.themeMode==='light'?ConfigurationConstant.ColorMode.COLOR_MODE_LIGHT:settings.themeMode==='dark'?ConfigurationConstant.ColorMode.COLOR_MODE_DARK:ConfigurationConstant.ColorMode.COLOR_MODE_NOT_SET;
    try{
      this.context.getApplicationContext().setColorMode(mode);
      if(this.stage&&this.contentReady){
        this.stage.setCustomDensity(display.getDefaultDisplaySync().densityPixels*settings.interfaceScale,true);
      }
    }catch(error){
      // Reject the whole update so the repository can reapply its snapshot.
      throw error as Error;
    }
    await this.refreshSystemBars(settings);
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
