// Positive allow-list projection. No diagnostic log, transport, file, clipboard,
// device metadata or free-form error input is accepted by this formatter.
export type DiagnosticReportLanguage = 'zh-Hans' | 'zh-Hant' | 'en';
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
  yes: string; no: string; unknown: string; safeMode: string; scope: string;
}
const LABELS: Record<DiagnosticReportLanguage,Labels> = {
  'zh-Hans':{
    title:'PANG 本机诊断报告',version:'应用版本',code:'版本编号',ready:'本应用已初始化',busy:'本应用操作进行中',
    yes:'是',no:'否',unknown:'未取得',safeMode:'连续崩溃安全模式：未实现',
    scope:'仅包含本应用版本和本次界面状态；未检测设备、网络、权限或历史记录。'
  },
  'zh-Hant':{
    title:'PANG 本機診斷報告',version:'應用版本',code:'版本編號',ready:'本應用已初始化',busy:'本應用操作進行中',
    yes:'是',no:'否',unknown:'未取得',safeMode:'連續崩潰安全模式：未實作',
    scope:'僅包含本應用版本及本次介面狀態；未檢測裝置、網路、權限或歷史記錄。'
  },
  'en':{
    title:'PANG local diagnostics report',version:'App version',code:'Version code',ready:'App initialized',busy:'App operation in progress',
    yes:'Yes',no:'No',unknown:'Unavailable',safeMode:'Repeated-crash safe mode: not implemented',
    scope:'Only this app version and the current UI state are included. No device, network, permission or history check was run.'
  }
};
function reportLanguage(value:string):DiagnosticReportLanguage {
  return value==='zh-Hant'?'zh-Hant':value==='en'?'en':'zh-Hans';
}
export function localDiagnosticReport(versionName:string|null,versionCode:number|null,ready:boolean,busy:boolean,locale:string):LocalDiagnosticReport {
  const l=LABELS[reportLanguage(locale)];
  // Version names are numeric segments only; reject arbitrary strings rather
  // than trying to redact possible addresses, identifiers or credentials.
  const versionValid=typeof versionName==='string'&&/^\d{1,5}(\.\d{1,5}){1,3}$/.test(versionName)&&
    typeof versionCode==='number'&&Number.isSafeInteger(versionCode)&&versionCode>=0&&versionCode<=2147483647;
  const value=(v:boolean):string=>v===true?l.yes:v===false?l.no:l.unknown;
  return Object.freeze({
    versionAvailable:versionValid,
    report:[l.title,l.version+': '+(versionValid?versionName:l.unknown),
      l.code+': '+(versionValid?String(versionCode):l.unknown),l.ready+': '+value(ready),l.busy+': '+value(busy),
      l.safeMode,l.scope].join('\n')
  });
}
