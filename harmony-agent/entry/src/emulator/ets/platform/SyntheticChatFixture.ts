/** OpenHarmony emulator target only. This is not a model and has no network I/O. */
import type { ShellState } from '../../../main/ets/core/foundation/controller';
import type { HttpTransport } from '../../../main/ets/core/model';
import { ModelProfile, ProfileRepository } from '../../../main/ets/core/profiles';
import { ConversationRepository } from '../../../main/ets/core/conversations';
export const FIXTURE_LABEL='PANG SYNTHETIC FIXTURE';
export const FIXTURE_MODEL='pang-synthetic-only';
export const FIXTURE_BASE='https://pang-synthetic.invalid/v1';
const QUESTIONS=['PANG-Q1','PANG-Q2','PANG-Q3'];
const ANSWERS=['PANG-SYNTHETIC-A1','PANG-SYNTHETIC-A2','PANG-SYNTHETIC-A3'];
const reject=():never=>{throw new Error('Synthetic emulator fixture rejected non-fixture data; no network request was made');};
function validProfile(p:ModelProfile):boolean{
  return p.name===FIXTURE_LABEL&&p.baseUrl===FIXTURE_BASE&&p.model===FIXTURE_MODEL&&p.protocol==='chat_completions'&&p.models?.length===1&&p.models[0]===FIXTURE_MODEL&&p.streaming!==false&&!p.secretRef&&!p.headersRef&&!p.hasApiKey&&!p.allowInsecureHttp&&!p.screenshots&&!Object.keys(p.extraHeaders||{}).length&&p.isEnabled!==false;
}
/** A badge/selector is evidence of the actual ready state and exact local fixture identity,
 * not merely an arbitrary model alias or a nonblank home screen. */
export function syntheticFixtureReady(state:ShellState):boolean{
  if(!state.ready||state.busy||!state.chat.id||state.chat.model!==FIXTURE_MODEL||state.chat.provider!==FIXTURE_LABEL||!state.chat.profileId||state.selectedProviderId!==state.chat.profileId)return false;
  const profile=state.providers.find(p=>p.id===state.chat.profileId),selected=state.picker.selectedModel;
  return Boolean(profile&&!profile.isBuiltIn&&validProfile(profile)&&selected&&selected.id===profile.id+':'+FIXTURE_MODEL&&selected.providerId===profile.id&&selected.providerName===FIXTURE_LABEL&&selected.modelId===FIXTURE_MODEL);
}
/** Only the fixed synthetic fixture may expose its own process witness. Invalid or
 * unavailable self data is not evidence. Never consult the reader for a different state. */
export interface SyntheticProcessIdentity {pid:number;start:number;}
export function syntheticFixtureProcessWitness(state:ShellState,read:()=>SyntheticProcessIdentity):string{
  if(!syntheticFixtureReady(state))return '';
  try{
    const v=read();
    if(!Number.isSafeInteger(v.pid)||v.pid<=0||!Number.isSafeInteger(v.start)||v.start<0)return '';
    return 'PANG FIXTURE PID '+v.pid+' START '+v.start;
  }catch(_){return '';}
}
/** Seed only a blank installation. On reopen, retain precisely the same existing ID and state.
 * Never overwrite a configured service, import a conversation, or start a request. */
export async function prepareSyntheticChat(profiles:ProfileRepository,chats:ConversationRepository):Promise<void>{
  const custom=profiles.document.profiles.filter(p=>!p.isBuiltIn);
  const conversations=chats.snapshot().conversations;
  if(custom.length===0&&conversations.length===0){
    await profiles.save({id:'',name:FIXTURE_LABEL,baseUrl:FIXTURE_BASE,model:FIXTURE_MODEL,models:[FIXTURE_MODEL],metadata:[{id:FIXTURE_MODEL,name:FIXTURE_MODEL,source:'custom',toolCall:false}],protocol:'chat_completions',streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    return;
  }
  if(custom.length!==1||!validProfile(custom[0])||profiles.document.selectedId!==custom[0].id)reject();
  if(conversations.length>1||conversations.some(c=>c.profileId!==custom[0].id||c.turns.length>3||c.turns.some((turn,index)=>turn.request!==QUESTIONS[index]||turn.reply!==ANSWERS[index]||turn.status!=='completed')))reject();
}
export class SyntheticChatFixture implements HttpTransport {
  private cancelled=false;
  async post(_url:string,_headers:Record<string,string>,_body:string):Promise<string>{return reject();}
  async stream(url:string,headers:Record<string,string>,body:string,onChunk:(chunk:string)=>boolean|void,onStatus?:(status:number)=>void):Promise<void>{
    if(this.cancelled||url!==FIXTURE_BASE+'/chat/completions'||Object.keys(headers).some(k=>!['accept','content-type','user-agent'].includes(k.toLowerCase()))||body.length>10000)reject();
    const request:Record<string,unknown>=JSON.parse(body);
    if(request.model!==FIXTURE_MODEL||request.stream!==true||request.tools!==undefined||request.tool_choice!==undefined||!Array.isArray(request.messages))reject();
    const messages=request.messages as Record<string,unknown>[];
    const history=messages.filter(m=>m.role!=='system');
    // Require exact prior synthetic dialogue, not merely the last question. A restart losing prior
    // history cannot satisfy Q2/Q3. No unknown, user-supplied or tool data is returned or logged.
    const round=(history.length+1)/2;
    if(!Number.isInteger(round)||round<1||round>3||messages.length!==history.length+1||messages[0]?.role!=='system'||typeof messages[0].content!=='string')reject();
    for(let i=0;i<history.length;i++){
      const user=i%2===0,expected=user?QUESTIONS[Math.floor(i/2)]:ANSWERS[Math.floor(i/2)];
      const message=history[i];if(message.role!==(user?'user':'assistant')||message.content!==expected||message.tool_calls!==undefined||message.tool_call_id!==undefined)reject();
    }
    onStatus?.(200);
    if(onChunk('data: '+JSON.stringify({choices:[{delta:{content:ANSWERS[round-1]},finish_reason:null}]})+'\n\n')===false)return;
    if(this.cancelled)reject();
    if(onChunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\n')===false)return;
    onChunk('data: [DONE]\n\n');
  }
  cancel():void{this.cancelled=true;}
}
