// Synthetic own-app Previewer only; production does not import this fixture.
// Match the final explicit plain-text user request exactly. No network or tool behavior.
import { modelNetworkFailure } from './networkFailure';
import { AgentModelFailure } from '../../eta/protocol/agentModelFailure';
import { array, object } from '../../eta/protocol/providerTypes';

const requests: Record<string, number> = {
  'model-failure-402-fixture':402,
  'model-failure-503-fixture':503
};
function ordinaryFinalText(body:string):string {
  try{
    const request=object(JSON.parse(body));
    if(!request)return '';
    if(request.tools!==undefined){
      const tools=array(request.tools),tool=object(tools[0]);
      if(tools.length!==1||tool?.type!=='function'||object(tool.function)?.name!=='web_search')return '';
    }
    const messages=array(request.messages),last=object(messages[messages.length-1]);
    if(last?.role!=='user'||Object.prototype.hasOwnProperty.call(last,'tool_calls'))return '';
    const parts=array(last.content),part=parts.length===1?object(parts[0]):null;
    return typeof last.content==='string'?last.content:part?.type==='text'&&typeof part.text==='string'?part.text:'';
  }catch(_){return '';}
}
export function previewOrdinaryHttpFailure(body:string):AgentModelFailure|null {
  const text=ordinaryFinalText(body);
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
