// Ported from DesktopBridgeProtocol.kt and DesktopQuestionSheet.kt at bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DeskFrame,list,object,str} from './desktopControls';

export interface DesktopQuestionOption {label:string;description:string}
export interface DesktopQuestionItem {
  id:string;question:string;header:string;detail:string;options:DesktopQuestionOption[];
  multiSelect:boolean;review:boolean;approve:string;
}
export interface DesktopQuestion {
  sessionId:string;questionId:string;callId:string;items:DesktopQuestionItem[];
}
export interface DesktopAnswer {id:string;selected:string[];custom?:string}
export type QuestionResult='sent'|'closed'|'error';

function parseItems(source:unknown):DesktopQuestionItem[]{
  const items:DesktopQuestionItem[]=[],seen=new Set<string>();
  for(const data of list(source)){
    const id=str(data.id),question=str(data.question),intent=object(data.intent),labels=new Set<string>();
    // A duplicate id or label makes it impossible to say which answer was selected.
    if(!id.trim()||!question.trim()||seen.has(id))return [];
    seen.add(id);
    const options:DesktopQuestionOption[]=[];
    for(const row of list(data.options)){
      const label=str(row.label);
      if(!label.trim()||labels.has(label))return [];
      labels.add(label);options.push({label,description:str(row.description)});
    }
    const approve=str(intent.approve);
    items.push({id,question,header:str(data.header),detail:str(data.detail),options,
      multiSelect:data.multiSelect===true,review:intent.kind==='plan-review',approve:labels.has(approve)?approve:''});
  }
  return items;
}
export function activeQuestion(frame:DeskFrame):DesktopQuestion|null{
  const sessionId=str(frame.sessionId),questionId=str(frame.id),callId=str(frame.callId),items=parseItems(frame.questions);
  return sessionId&&questionId&&items.length?{sessionId,questionId,callId,items}:null;
}
export function questionKey(target:DesktopQuestion):string{
  return JSON.stringify([target.sessionId,target.questionId,target.callId]);
}
export function addQuestion(all:DesktopQuestion[],q:DesktopQuestion):DesktopQuestion[]{
  if(all.some(item=>q.questionId?item.questionId===q.questionId:!!q.callId&&item.sessionId===q.sessionId&&item.callId===q.callId))return all;
  return all.filter(item=>!!item.questionId||item.sessionId!==q.sessionId||!q.callId||item.callId!==q.callId).concat(q);
}
// Only a continued question can use question.reply. Waiting rows use a separate live UUID.
export function projectQuestions(all:DesktopQuestion[],sessionId:string,data:unknown):DesktopQuestion[]{
  if(data===undefined)return all;
  let next=all.filter(q=>q.sessionId!==sessionId||!!q.questionId);
  for(const record of list(object(data).active)){
    const callId=str(record.callId),items=parseItems(record.questions);
    if(record.state==='continued'&&sessionId&&callId&&items.length)next=addQuestion(next,{sessionId,callId,questionId:'',items});
  }
  return next;
}
export function blankAnswers(q:DesktopQuestion):DesktopAnswer[]{return q.items.map(item=>({id:item.id,selected:[]}));}
export function toggleOption(item:DesktopQuestionItem,answer:DesktopAnswer,label:string):DesktopAnswer{
  if(item.review||!item.options.some(option=>option.label===label))return answer;
  const selected=answer.selected.includes(label)?answer.selected.filter(s=>s!==label):
    item.multiSelect?answer.selected.concat(label):[label];
  return {id:item.id,selected,custom:item.multiSelect?answer.custom:undefined};
}
export function typeAnswer(item:DesktopQuestionItem,answer:DesktopAnswer,text:string):DesktopAnswer{
  return {id:item.id,selected:item.multiSelect||!text.trim()?answer.selected:[],custom:text};
}
export function reviewAnswer(item:DesktopQuestionItem,answer:DesktopAnswer,approve:boolean):DesktopAnswer|null{
  if(!item.review||approve&&!item.approve)return null;
  const label=approve?item.approve:item.options.find(option=>option.label!==item.approve)?.label;
  return {id:item.id,selected:label?[label]:[],custom:approve?undefined:answer.custom?.trim()||undefined};
}
export function validAnswers(target:DesktopQuestion,answers:DesktopAnswer[]):boolean{
  return target.items.length===answers.length&&target.items.every((item,index)=>{
    const a=answers[index];
    return item.id===a.id&&new Set(a.selected).size===a.selected.length&&
      (item.multiSelect||a.selected.length<=1)&&a.selected.every(label=>item.options.some(option=>option.label===label))&&
      (item.review||item.multiSelect||!a.selected.length||!a.custom?.trim());
  });
}
