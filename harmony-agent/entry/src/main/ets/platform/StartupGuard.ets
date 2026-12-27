// Harmony adapter for agent/runtime/StartupGuard.kt @ bc97071.
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { LocalDiagnosticExitRuntime } from '../core/diagnostic/localReport';
import { nextStartup, safeStartup, stableAfterMs, StartupMark } from '../core/pang/shell/startupGuard';

export class StartupGuard {
  static blocked:boolean=false;
  static crashes:number=0;
  private static timer:number=-1;
  private static store:preferences.Preferences|undefined;
  private static write(mark:StartupMark):void{
    const store=StartupGuard.store;
    if(!store)return;
    store.putSync('pending',mark.pending);
    store.putSync('early',mark.early);
    store.flushSync();
  }
  static begin(context:common.UIAbilityContext):void{
    StartupGuard.end();
    StartupGuard.blocked=false;
    try{
      const store=preferences.getPreferencesSync(context,{name:'pang_startup_guard'});
      StartupGuard.store=store;
      const mark=nextStartup({early:Number(store.getSync('early',0)),pending:store.getSync('pending',false)===true},LocalDiagnosticExitRuntime.read());
      StartupGuard.crashes=mark.early;
      StartupGuard.blocked=safeStartup(mark);
      StartupGuard.write(mark);
      if(!StartupGuard.blocked)StartupGuard.resume();
    }catch(_){console.warn('Startup guard storage unavailable');}
  }
  static resume():void{
    StartupGuard.blocked=false;
    StartupGuard.end();
    StartupGuard.timer=setTimeout(()=>{
      try{StartupGuard.write({pending:false,early:0});}catch(_){console.warn('Could not clear startup marker');}
    },stableAfterMs);
  }
  static end():void{clearTimeout(StartupGuard.timer);StartupGuard.timer=-1;}
}
