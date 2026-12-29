// DeviceModeScreensTest.localCrashDiagnostics @ bc970716, preview entry only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { HealthHistory,RuntimeHistory } from './runtimeHealth';

export function previewHealth():RuntimeHistory{
  const original:HealthHistory={clearedAt:0,incidents:[{time:1700000000000,kind:'anr'}],starts:[
    {time:1700000400000,cold:true,total:840,process:120,activity:160,frame:560,slow:[{step:'prefs',elapsed:24},{step:'root',elapsed:9}]},
    {time:1700000300000,cold:false,total:310,process:0,activity:0,frame:310,slow:[]},
    {time:1700000200000,cold:true,total:1020,process:140,activity:180,frame:700,slow:[]},
    {time:1700000100000,cold:true,total:910,process:130,activity:170,frame:610,slow:[]}
  ]};
  let saved=JSON.stringify(original);
  return new RuntimeHistory({read:()=>saved,write:(next)=>{saved=next;}});
}
