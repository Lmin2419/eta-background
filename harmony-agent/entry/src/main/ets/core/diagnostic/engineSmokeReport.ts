// Ported from ui/screens/permissions/EngineSmokeReport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
const stages=['01-install','02-display','03-launch','04-input','05-handoff','06-recents'];
export const maxEngineReportBytes=256*1024;
export enum EngineStep {NotRun,Started,Passed,Failed}
// A stage marker is enough. Never forward the text of the selected document.
export function engineReport(text:string):EngineStep[]|undefined{
  const states:EngineStep[]=stages.map(()=>EngineStep.NotRun);
  let current=-1;
  for(const line of text.split(/\r\n|\r|\n/)){
    const words=line.trim().split(' ',4);
    if(words.length===2&&words[0]==='STEP'){
      const next=stages.indexOf(words[1]);
      if(next<0)continue;
      if(next===0){states.fill(EngineStep.NotRun);current=-1;}
      if(next!==current+1)return undefined;
      if(current>=0&&states[current]===EngineStep.Started)states[current]=EngineStep.Passed;
      current=next;
      states[current]=EngineStep.Started;
    }else if(current>=0){
      const stage=stages[current];
      if(line.startsWith('FAIL '+stage+':')||line.startsWith('STEP FAIL '+stage+' '))states[current]=EngineStep.Failed;
      else if(states[current]===EngineStep.Started&&(line.startsWith('PASS '+stage+':')||
        (line==='PASS all six stages'&&current===stages.length-1)))states[current]=EngineStep.Passed;
    }
  }
  return current<0?undefined:states;
}
