// Harmony adapter for agent/runtime/StartupGuard.kt @ bc97071.
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { LocalDiagnosticExitRuntime } from '../core/diagnostic/localReport';
import { nextStartup, safeStartup, stableAfterMs, StartupMark } from '../core/pang/shell/startupGuard';

export class StartupGuard {
  static blocked:boolean=false;
  static plainLaunch:boolean=false;
  static crashes:number=0;
  private static timer:number=-1;
  private static generation:number=0;
  private static store:preferences.Preferences|undefined;
  private static write(mark:StartupMark):void{
    const store=StartupGuard.store;
    if(!store)return;
    try{
      store.putSync('pending',mark.pending);
      store.putSync('early',mark.early);
      store.flushSync();
    }catch(_){
      // A transient failed write must not prevent clearing a pending
      // marker once this start has demonstrably been stable.
      console.warn(mark.pending?'Could not mark startup':'Could not clear startup marker');
    }
  }
  static begin(context:common.UIAbilityContext):void{
    StartupGuard.end();
    StartupGuard.blocked=false;
    StartupGuard.store=undefined;
    StartupGuard.crashes=0;
    try{
      const store=preferences.getPreferencesSync(context,{name:'pang_startup_guard'});
      const mark=nextStartup({early:Number(store.getSync('early',0)),pending:store.getSync('pending',false)===true},LocalDiagnosticExitRuntime.read());
      StartupGuard.store=store;
      StartupGuard.crashes=mark.early;
      StartupGuard.blocked=safeStartup(mark);
      StartupGuard.write(mark);
      if(!StartupGuard.blocked)StartupGuard.resume();
    }catch(_){console.warn('Startup guard storage unavailable');}
  }
  private static pendingWindow:(()=>Promise<void>)|undefined;
  private static resuming:boolean=false;
  static deferWindow(prepare:()=>Promise<void>):void{
    if(StartupGuard.blocked)StartupGuard.pendingWindow=prepare;
  }
  static async continueStartup():Promise<boolean>{
    const prepare=StartupGuard.pendingWindow,token=StartupGuard.generation;
    if(!StartupGuard.blocked||!prepare||StartupGuard.resuming)return false;
    StartupGuard.resuming=true;
    try{
      await prepare();
      if(token!==StartupGuard.generation||prepare!==StartupGuard.pendingWindow)return false;
      StartupGuard.resume();
      return true;
    }finally{
      if(token===StartupGuard.generation)StartupGuard.resuming=false;
    }
  }
  static resume():void{
    StartupGuard.blocked=false;
    StartupGuard.end();
    const token=StartupGuard.generation;
    StartupGuard.timer=setTimeout(()=>{
      if(token!==StartupGuard.generation||StartupGuard.blocked)return;
      StartupGuard.timer=-1;
      StartupGuard.write({pending:false,early:0});
    },stableAfterMs);
  }
  static end():void{
    StartupGuard.generation++;
    StartupGuard.pendingWindow=undefined;
    StartupGuard.resuming=false;
    if(StartupGuard.timer!==-1)clearTimeout(StartupGuard.timer);
    StartupGuard.timer=-1;
  }
}
