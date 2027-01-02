// Ported from agent/runtime/StartupTrace.kt and LocalCrashLog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { unseenCrashTime } from '../core/diagnostic/runtimeHealth';
import { common, bundleManager } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { hiAppEvent } from '@kit.PerformanceAnalysisKit';
import { systemDateTime } from '@kit.BasicServicesKit';
import { FrameCallback, UIContext } from '@kit.ArkUI';
import { LocalDiagnosticExitRuntime } from '../core/diagnostic/localReport';
import { HealthKind, HealthHistory, Incident, RuntimeHistory, StartMarks, startupTiming, exitKind } from '../core/diagnostic/runtimeHealth';

function tick():number{
  try{
    const now=systemDateTime.getUptime(systemDateTime.TimeType.ACTIVE);
    return Number.isSafeInteger(now)&&now>0?now:0;
  }
  catch(_){return 0;}
}
interface HealthEvent {
  time?:number;
  crash_type?:string;
  kill_reason?:string;
}
class Painted extends FrameCallback {
  private shown:()=>void;
  constructor(shown:()=>void){super();this.shown=shown;}
  onFrame(_nano:number):void{this.shown();}
}
export class RuntimeHealth {
  static current:RuntimeHistory|undefined;
  private static launchHistory:RuntimeHistory|undefined;
  private static first:boolean=true;
  private static listening:boolean=false;
  private static marks:StartMarks|undefined;
  private static previousStart:number=0;
  private static previousCode:number=0;
  private static store:preferences.Preferences|undefined;
  private static report(stage:string):void{console.warn('Local health: '+stage);}
  private static open(context:common.UIAbilityContext):void{
    const storage=preferences.getPreferencesSync(context,{name:'pang_health49'});
    RuntimeHealth.store=storage;
    RuntimeHealth.current=new RuntimeHistory({
      read:()=>String(storage.getSync('history','')),
      write:(next:string)=>{
        const prior=storage.getSync('history','');
        try{storage.putSync('history',next);storage.flushSync();}
        catch(e){storage.putSync('history',prior);throw e as Error;}
      }
    });
    RuntimeHealth.launchHistory=RuntimeHealth.current;
  }
  // Window interactions, launch timings and OS events share a serial
  // read-modify-flush queue. Only early crash detection and acknowledgment
  // need a durable synchronous decision before the next lifecycle action.
  private static writes:Promise<void>=Promise.resolve();
  static pending():Promise<void>{return RuntimeHealth.writes;}
  private static change(context:common.UIAbilityContext|undefined,update:(history:RuntimeHistory)=>void):Promise<void>{
    const result=RuntimeHealth.writes.then(async()=>{
      const active=RuntimeHealth.current;
      if(active&&active!==RuntimeHealth.launchHistory){update(active);return;}
      const storage=RuntimeHealth.store??(context?await preferences.getPreferences(context,{name:'pang_health49'}):undefined);
      if(!storage)throw Error('health preferences unavailable');
      const prior=String(await storage.get('history',''));
      let next=prior;
      update(new RuntimeHistory({read:():string=>prior,write:(value:string)=>{next=value;}}));
      if(next===prior)return;
      try{
        await storage.put('history',next);
        await storage.flush();
      }catch(e){
        await storage.put('history',prior);
        throw e as Error;
      }
    });
    RuntimeHealth.writes=result.catch(()=>{});
    return result;
  }
  static async snapshot(context:common.UIAbilityContext):Promise<HealthHistory>{
    let data:HealthHistory|undefined=undefined;
    await RuntimeHealth.change(context,history=>{data=history.read();});
    if(!data)throw Error('health history unavailable');
    return data;
  }
  static clear(context:common.UIAbilityContext,time:number):Promise<void>{
    return RuntimeHealth.change(context,history=>{history.clear(time);});
  }
  private static history(context:common.UIAbilityContext):RuntimeHistory{
    if(!RuntimeHealth.current)RuntimeHealth.open(context);
    return RuntimeHealth.current!;
  }
  static claimStartupCrash():boolean{
    try{
      const store=RuntimeHealth.store;
      if(!store||!RuntimeHealth.current)return false;
      const seen=Number(store.getSync('seenCrash',0));
      const latest=unseenCrashTime(RuntimeHealth.current.read().incidents,seen,Date.now());
      if(!latest)return false;
      try{
        store.putSync('seenCrash',latest);
        store.flushSync();
      }catch(e){
        // Preferences updates its in-memory value before the disk flush.
        store.putSync('seenCrash',seen);
        throw e as Error;
      }
      return true;
    }catch(_){RuntimeHealth.report('crash notice unavailable');return false;}
  }
  static begin(context:common.UIAbilityContext,launch:number):void{
    try{
      const now=tick();
      const first=RuntimeHealth.first;
      RuntimeHealth.first=false;
      RuntimeHealth.marks={process:launch>0&&launch<=now?launch:0,initialized:now,window:0,frame:0,
        first:first,time:0,steps:[]};
      const history=RuntimeHealth.history(context);
      if(first){
        const store=RuntimeHealth.store!;
        RuntimeHealth.previousStart=Number(store.getSync('started',0));
        RuntimeHealth.previousCode=Number(store.getSync('version',0));
        let version=0;
        try{
          const code=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).versionCode;
          if(Number.isSafeInteger(code)&&code>0)version=code;
        }catch(_){RuntimeHealth.report('version unavailable');}
        // Missing process uptime means launch was not measured. The system
        // boot time would predate earlier runs and misattribute their events.
        const since=RuntimeHealth.marks.process>0?now-RuntimeHealth.marks.process:0;
        store.putSync('started',Date.now()-since);
        store.putSync('version',version);
        store.flushSync();
        const kind=exitKind(LocalDiagnosticExitRuntime.read());
        if(kind)history.addIncident({kind:kind,time:Date.now(),observed:true});
      }
      RuntimeHealth.step('prefs',now);
      RuntimeHealth.watch();
    }catch(_){RuntimeHealth.report('startup history unavailable');}
  }
  private static watch():void{
    if(RuntimeHealth.listening)return;
    const watcher:hiAppEvent.Watcher={
      name:'pangHealth',
      appEventFilters:[{domain:hiAppEvent.domain.OS,
        names:[hiAppEvent.event.APP_CRASH,hiAppEvent.event.APP_FREEZE,hiAppEvent.event.APP_KILLED]}],
      onReceive:(_domain:string,groups:hiAppEvent.AppEventGroup[])=>{
        if(!Array.isArray(groups))return;
        for(const group of groups){
          if(!group||!Array.isArray(group.appEventInfos))continue;
          for(const info of group.appEventInfos){
            if(!info||!info.params)continue;
            try{RuntimeHealth.record(info);}catch(_){RuntimeHealth.report('event storage failed');}
          }
        }
      }
    };
    hiAppEvent.addWatcher(watcher);
    RuntimeHealth.listening=true;
  }
  private static record(info:hiAppEvent.AppEventInfo):void{
    const flags=info.params as HealthEvent;
    const at=flags.time;
    if(typeof at!=='number'||!Number.isSafeInteger(at)||at<=0||at>Date.now())return;
    let kind:HealthKind;
    if(info.name===hiAppEvent.event.APP_FREEZE)kind='anr';
    else if(info.name===hiAppEvent.event.APP_CRASH){
      if(flags.crash_type==='CPP_CRASH')kind='native';
      else if(flags.crash_type==='JS_ERROR')kind='js';
      else return;
    }else if(info.name===hiAppEvent.event.APP_KILLED&&
      (flags.kill_reason==='LOW_MEMORY'||flags.kill_reason==='MEMORY_PRESSURE'))kind='low_memory';
    else return;
    const row:Incident={kind:kind,time:at};
    if(RuntimeHealth.previousStart>0&&at>=RuntimeHealth.previousStart&&
      at<Number(RuntimeHealth.store?.getSync('started',0))&&RuntimeHealth.previousCode>0){
      row.code=RuntimeHealth.previousCode;
      row.uptimeMs=at-RuntimeHealth.previousStart;
    }
    void RuntimeHealth.change(undefined,history=>{history.addIncident(row);})
      .catch(()=>{RuntimeHealth.report('incident storage failed');});
  }
  static initialized():void{
    const m=RuntimeHealth.marks;
    if(m)m.initialized=tick();
  }
  static windowStarted():void{
    const m=RuntimeHealth.marks;
    if(m)m.window=tick();
  }
  static time():number{return tick();}
  static step(name:string,since:number):void{
    const m=RuntimeHealth.marks;
    if(m&&since>0)m.steps.push({step:name,elapsed:tick()-since});
  }
  static firstFrame(ui:UIContext):void{
    const m=RuntimeHealth.marks;
    if(!m||!m.window)return;
    try{
      ui.postFrameCallback(new Painted(()=>{
        if(RuntimeHealth.marks!==m)return;
        RuntimeHealth.marks=undefined;
        m.frame=tick();m.time=Date.now();
        try{
          const row=startupTiming(m);
          if(row)void RuntimeHealth.change(undefined,history=>{history.addStartup(row);})
            .catch(()=>{RuntimeHealth.report('timing storage failed');});
        }catch(_){RuntimeHealth.report('invalid frame timing');}
      }));
    }catch(_){RuntimeHealth.report('frame callback unavailable');}
  }
}
