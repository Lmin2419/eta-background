// Synthetic own-app Previewer only; production does not import this fixture.
// Match the final explicit plain-text user request exactly. No network or tool behavior.
import { WORKSPACE_TOOLS } from '../../workspace';
import { planTools } from '../chat/planTool';
import { modelHttpFailure,modelNetworkFailure } from './networkFailure';
import { AgentModelFailure } from '../../eta/protocol/agentModelFailure';
import { array, object } from '../../eta/protocol/providerTypes';

const requests: Record<string, number> = {
  'limit-48':429,
  'model-failure-402-fixture':402,
  'model-unknown-53':418,
  'model-failure-503-fixture':503
};
function ordinaryFinalText(body:string):string {
  try{
    const request=object(JSON.parse(body));
    if(!request)return '';
    if(request.tools!==undefined){
      // Both standalone and home previews send explicit function schemas.
      // Accept only their exact tool sets, never follow-ups or arbitrary tools.
      const names:string[]=[];
      for(const row of array(request.tools)){
        const tool=object(row),name=object(tool?.function)?.name;
        if(tool?.type!=='function'||typeof name!=='string')return '';
        names.push(name);
      }
      names.sort();
      const search=names.length===1&&names[0]==='web_search';
      const home=names.length===3&&names[0]==='calendar_draft'&&names[1]==='system_status'&&names[2]==='web_search';
      // The registered planner carries its complete schema. The standalone
      // and home transports retain their exact sets, including duplicate checks.
      const planner=names.filter(name=>name==='update_plan').length===1&&
        array(request.tools).some(row=>JSON.stringify(row)===JSON.stringify(planTools().definitions[0]));
      const planned=planner&&(
        (names.length===2&&names[0]==='update_plan'&&names[1]==='web_search')||
        (names.length===4&&names[0]==='calendar_draft'&&names[1]==='system_status'&&names[2]==='update_plan'&&names[3]==='web_search'));
      const read=WORKSPACE_TOOLS.find(row=>object(row.function)?.name==='file_read');
      const local=planner&&!!read&&array(request.tools).some(row=>JSON.stringify(row)===JSON.stringify(read))&&(
        (names.length===3&&names[0]==='file_read'&&names[1]==='update_plan'&&names[2]==='web_search')||
        (names.length===5&&names[0]==='calendar_draft'&&names[1]==='file_read'&&names[2]==='system_status'&&names[3]==='update_plan'&&names[4]==='web_search'));
      if(!search&&!home&&!planned&&!local)return '';
    }
    const messages=array(request.messages),last=object(messages[messages.length-1]);
    if(last?.role!=='user'||Object.prototype.hasOwnProperty.call(last,'tool_calls'))return '';
    const parts=array(last.content),part=parts.length===1?object(parts[0]):null;
    return typeof last.content==='string'?last.content:part?.type==='text'&&typeof part.text==='string'?part.text:'';
  }catch(_){return '';}
}
export function previewOrdinaryHttpFailure(body:string):AgentModelFailure|null {
  const text=ordinaryFinalText(body);
  if(text==='quota-prefix-51'){
    const error='{"error":{"code":"insufficient_quota","message":"SYNTHETIC PRIVATE BODY MUST NOT DISPLAY"}}';
    return modelHttpFailure(429,error+' '.repeat(70000),0);
  }
  if(text==='model-network-fixture'||text==='model-timeout-fixture'){
    const failure=modelNetworkFailure(text==='model-timeout-fixture'?2300028:2300006);
    return failure instanceof AgentModelFailure?failure:null;
  }
  if(!Object.prototype.hasOwnProperty.call(requests,text))return null;
  return AgentModelFailure.http(requests[text],'{"error":{"message":"SYNTHETIC PRIVATE BODY MUST NOT DISPLAY"}}');
}
/** Real parser sees accepted ordinary partial content but no SSE terminal event. */
export function previewOrdinaryIncompleteChunk(body:string):string|null {
  return ordinaryFinalText(body)==='743030'?
    'data: '+JSON.stringify({choices:[{delta:{content:'Retained incomplete fixture text.'},finish_reason:null}]})+'\n\n':null;
}
