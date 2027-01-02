// Ported from agent/model/ModelIssue37.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { failureNoticeParts } from './terminalModelFailureNotice';
import { redact } from '../../diagnostics';

const issues:Record<string,string>={
  network:'network',timeout:'network',limit:'busy',unauthorized:'key',auth:'key',billing:'balance',
  forbidden:'permission',not_found:'missing',too_large:'payload',context:'context',outage:'outage',frame:'bad_frame'
};
export interface ModelIssue {titleKey:string;configure:boolean;details:string}
export function modelIssue(text:string,translate:(key:string)=>string):ModelIssue|undefined{
  const parts=failureNoticeParts(text);
  let code=parts?issues[parts.reason]:'';
  if(!code&&!parts&&text){
    const first=text.split('\n',1)[0];
    if(first)code=Object.values(issues).find(k=>translate('refine37_'+k)===first)||'';
  }
  if(!code)return;
  let detail=text;
  if(parts)detail=translate('pang_failure_intro')+' '+translate('pang_failure_'+parts.reason)+
    (parts.partial?' '+translate('pang_failure_partial'):'');
  return {titleKey:'refine37_'+code,configure:['key','balance','permission','missing'].includes(code),
    details:diagnostic(detail)};
}

/** Never use the raw notice as a title or clipboard fallback. */
export function diagnostic(text:string):string{
  const value=text.trim();
  if(!value||value.toLowerCase()==='null')return '';
  const clean=value.slice(0,4096).replace(/(?:https?|file|wss?):\/\/[^\s"'<>]+/gi,'•••')
    .replace(/(^|[\s"'(=])(?:[a-z]:[\\/]|\/)[^\r\n"'<>]+/gi,'$1•••');
  const safe=clean.replace(/\b(?:bearer\s+[^\s,;]+|(?:authorization|(?:x-)?api[-_]?key|token|password|cookie)["']?\s*[:=].*|sk-[\w-]+|AIza[\w-]+|eyJ[\w.-]+)/gi,'•••');
  return redact(safe,[],1024).slice(0,1024);
}
// An interrupted reply has a separate, fixed warning about the text
// already received. Never use an arbitrary provider suffix as this signal.
export function useUnknownIssueTitle(text:string,issue:ModelIssue|undefined):boolean{
  return issue?.titleKey==='failure_previous_unsure'&&failureNoticeParts(text)?.partial!==true;
}
export function issueCard(text:string,translate:(key:string)=>string):ModelIssue{
  const known=modelIssue(text,translate);
  if(known)return known;
  const parts=failureNoticeParts(text);
  const content=parts?translate('pang_failure_intro')+(parts.reason?' '+translate('pang_failure_'+parts.reason):'')+
    (parts.partial?' '+translate('pang_failure_partial'):''):text;
  return {titleKey:'failure_previous_unsure',configure:false,details:diagnostic(content)};
}
