// Positive allow-list projection. No diagnostic log, transport, file, clipboard,
// device metadata or free-form error input is accepted by this formatter.
export type DiagnosticReportLanguage = 'zh-Hans' | 'zh-Hant' | 'en';
export type LocalExitCategory = 'unknown' | 'normal' | 'nativeCrash' | 'jsError' | 'notResponding' | 'resourceControl' | 'upgrade' | 'userRequest' | 'signal';

/** Official AbilityConstant.LastExitReason enum from the current UIAbility's
 * onCreate. Keep only a closed category for this process; no detail message,
 * history, identifier, storage, user payload or diagnostic log. NORMAL is the
 * system's classification, not proof of an intentional user close. */
export function classifyOwnAppExit(reason: number | undefined): LocalExitCategory {
  switch (reason) {
    case 1: case 5: return 'notResponding';
    case 2: return 'normal';
    case 3: return 'nativeCrash';
    case 4: return 'jsError';
    case 6: case 7: return 'resourceControl';
    case 8: return 'upgrade';
    case 9: return 'userRequest';
    case 10: return 'signal';
    default: return 'unknown';
  }
}
export class LocalDiagnosticExitRuntime {
  private static category: LocalExitCategory | undefined;
  static capture(reason: number | undefined): void {
    LocalDiagnosticExitRuntime.category = classifyOwnAppExit(reason);
  }
  static read(): LocalExitCategory | undefined {
    return LocalDiagnosticExitRuntime.category;
  }
}

export interface LocalDiagnosticReport {
  readonly versionAvailable: boolean;
  readonly report: string;
}
export interface LocalDiagnosticVersion { version:string|null; code:number|null }
export type DiagnosticVersionDeadline=(expire:()=>void)=>()=>void;
export const LOCAL_DIAGNOSTIC_VERSION_TIMEOUT_MS=5000;
const defaultVersionDeadline:DiagnosticVersionDeadline=(expire)=>{
  const timer=setTimeout(expire,LOCAL_DIAGNOSTIC_VERSION_TIMEOUT_MS);
  return ()=>clearTimeout(timer);
};
/** Only the existing self-bundle metadata lookup is bounded. A late result
 * cannot replace the honest unavailable report or leak an error detail. */
export function readLocalDiagnosticVersion(read:()=>Promise<LocalDiagnosticVersion>,
  deadline:DiagnosticVersionDeadline=defaultVersionDeadline):Promise<LocalDiagnosticVersion|null>{
  return new Promise(resolve=>{
    let completed=false,cancel:()=>void=()=>{};
    const finish=(value:LocalDiagnosticVersion|null):void=>{
      if(completed)return;
      completed=true;cancel();resolve(value);
    };
    cancel=deadline(()=>finish(null));
    if(completed){cancel();return;}
    Promise.resolve().then(read).then(value=>finish(value),()=>finish(null));
  });
}
interface Labels {
  title: string; version: string; code: string; ready: string; busy: string;
  lastExit: string; exitScope: string; exits: Record<LocalExitCategory, string>;
  yes: string; no: string; unknown: string; safeMode: string; safeOn: string; safeOff: string; scope: string;
}
const LABELS: Record<DiagnosticReportLanguage,Labels> = {
  'zh-Hans':{
    title:'PANG 本机诊断报告',version:'应用版本',code:'版本编号',ready:'本应用已初始化',busy:'本应用操作进行中',
    yes:'是',no:'否',unknown:'未取得',safeMode:'连续崩溃安全模式：',safeOn:'已进入',safeOff:'未进入',
    scope:'仅包含本应用版本和本次界面状态；未检测设备、网络、权限或历史记录。',
    lastExit:'系统报告的本应用上次退出类别',
    exitScope:'仅包含本应用版本、本次界面状态和系统提供的单次退出类别；未读取日志、设备、网络、权限或历史记录。',
    exits:{unknown:'未取得',normal:'归类为正常退出',nativeCrash:'原生崩溃',jsError:'JS 异常',notResponding:'应用无响应',
      resourceControl:'资源管控',upgrade:'应用更新',userRequest:'多任务中心退出请求',signal:'系统终止信号'}
  },
  'zh-Hant':{
    title:'PANG 本機診斷報告',version:'應用版本',code:'版本編號',ready:'本應用已初始化',busy:'本應用操作進行中',
    yes:'是',no:'否',unknown:'未取得',safeMode:'連續崩潰安全模式：',safeOn:'已進入',safeOff:'未進入',
    scope:'僅包含本應用版本及本次介面狀態；未檢測裝置、網路、權限或歷史記錄。',
    lastExit:'系統回報的本應用上次退出類別',
    exitScope:'僅包含本應用版本、本次介面狀態及系統提供的單次退出類別；未讀取日誌、裝置、網路、權限或歷史記錄。',
    exits:{unknown:'未取得',normal:'歸類為正常退出',nativeCrash:'原生崩潰',jsError:'JS 異常',notResponding:'應用無回應',
      resourceControl:'資源管控',upgrade:'應用更新',userRequest:'多工中心退出請求',signal:'系統終止訊號'}
  },
  'en':{
    title:'PANG local diagnostics report',version:'App version',code:'Version code',ready:'App initialized',busy:'App operation in progress',
    yes:'Yes',no:'No',unknown:'Unavailable',safeMode:'Repeated-crash safe mode: ',safeOn:'Active',safeOff:'Inactive',
    scope:'Only this app version and the current UI state are included. No device, network, permission or history check was run.',
    lastExit:'System-reported last exit category for this app',
    exitScope:'Includes only this app version, current UI state and the single system-reported exit category. No logs, device, network, permissions or history were read.',
    exits:{unknown:'Unavailable',normal:'Classified as normal exit',nativeCrash:'Native crash',jsError:'JS error',notResponding:'App not responding',
      resourceControl:'Resource control',upgrade:'App update',userRequest:'Multitasking center exit request',signal:'System termination signal'}
  }
};
function reportLanguage(value:string):DiagnosticReportLanguage {
  return value==='zh-Hant'?'zh-Hant':value==='en'?'en':'zh-Hans';
}
export function localDiagnosticReport(versionName:string|null,versionCode:number|null,ready:boolean,busy:boolean,locale:string,exit?:LocalExitCategory,safeMode:boolean=false):LocalDiagnosticReport {
  const l=LABELS[reportLanguage(locale)];
  // Version names are numeric segments only; reject arbitrary strings rather
  // than trying to redact possible addresses, identifiers or credentials.
  const versionValid=typeof versionName==='string'&&/^\d{1,5}(\.\d{1,5}){1,3}$/.test(versionName)&&
    typeof versionCode==='number'&&Number.isSafeInteger(versionCode)&&versionCode>=0&&versionCode<=2147483647;
  const value=(v:boolean):string=>v===true?l.yes:v===false?l.no:l.unknown;
  const lines = [l.title,l.version+': '+(versionValid?versionName:l.unknown),
    l.code+': '+(versionValid?String(versionCode):l.unknown),l.ready+': '+value(ready),l.busy+': '+value(busy)];
  // Explicit label lookup only. Do not stringify invalid input.
  if (exit !== undefined) {
    const label = typeof exit==='string'&&Object.prototype.hasOwnProperty.call(l.exits,exit) ? l.exits[exit] : l.unknown;
    lines.push(l.lastExit+': '+label);
  }
  lines.push(l.safeMode+(safeMode===true?l.safeOn:safeMode===false?l.safeOff:l.unknown),exit===undefined?l.scope:l.exitScope);
  return Object.freeze({versionAvailable:versionValid,report:lines.join('\n')});
}
