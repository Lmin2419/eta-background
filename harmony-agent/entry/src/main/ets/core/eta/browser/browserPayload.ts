// Ported from agent/browser/BrowserPayloadLimiter.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {utf8Size} from '../searchSuggestionsBudget';
import {prefix} from '../web/webPageContent';

type Payload=Record<string,unknown>;
export function limitBrowserPayload(envelope:Payload,maxBytes=12*1024):Payload{
  if(maxBytes<512)throw Error('INVALID_ARGUMENT');
  const page:Payload={...envelope};
  const exceeds=()=>utf8Size(JSON.stringify(page))>maxBytes;
  for(const key of ['nodes','elements']){
    const original=page[key];
    if(!Array.isArray(original)||!exceeds())continue;
    page.elements_truncated=true;page.truncated=true;
    const reduce=(count:number)=>{
      page[key]=original.slice(0,count);
      page.element_count=count;
      if(key==='nodes'&&typeof page.node_offset==='number')page.next_node_offset=page.node_offset+count;
    };
    // Leave room for the first observed control even on pages with long CJK text.
    // Otherwise node_offset could repeat forever while the text page advances.
    let low=key==='nodes'&&typeof page.text==='string'&&original.length?1:0,high=original.length;
    while(low<high){
      const middle=Math.ceil((low+high)/2);
      reduce(middle);
      if(exceeds())high=middle-1;else low=middle;
    }
    reduce(low);
  }
  if(Array.isArray(page.responses)){
    const rows:Payload[]=page.responses.map(item=>({...item}));page.responses=rows;
    for(let i=rows.length-1;i>=0&&exceeds();i--){rows[i].body='';rows[i].truncated=true;}
  }
  if(Array.isArray(page.steps)){
    const steps:Payload[]=page.steps.map(item=>({...item}));page.steps=steps;
    for(let i=0;i<steps.length&&exceeds();i++){delete steps[i].feedback;page.step_feedback_truncated=true;}
  }
  if(typeof page.text==='string'&&exceeds()){
    const original=page.text,offset=typeof page.offset==='number'?Math.max(0,page.offset):0;
    const cut=(length:number)=>{
      const text=prefix(original,length);
      page.text=text;page.returned_chars=text.length;page.next_offset=offset+text.length;
      return text.length;
    };
    page.payload_truncated=true;page.truncated=true;
    let lo=0,hi=original.length,best=0;
    while(lo<=hi){
      const mid=(lo+hi)>>>1,end=cut(mid);
      if(exceeds())hi=mid-1;
      else{best=end;lo=mid+1;}
    }
    cut(best);
  }
  if(!exceeds())return page;
  // Keep uncertainty and stop reasons ahead of evidence if the remaining metadata is too large.
  const core:Payload={payload_truncated:true,truncated:true};
  for(const key of ['ok','tool','action','status','code','failed_index','completed_count','remaining_count','operationMayHaveRun',
    'failed_step_operation_may_have_run','automatic_replay','outcome','message','content_source','network_policy','risk_challenge',
    'elapsed_ms','timing_ms','http_status','host','url','display_url','title']){
    const value=page[key];
    if(value===undefined)continue;
    core[key]=typeof value==='string'?prefix(value,240):value;
    if(utf8Size(JSON.stringify(core))>maxBytes)delete core[key];
  }
  return core;
}
