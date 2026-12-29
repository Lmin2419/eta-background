// Dedicated in-memory own-app context-display fixture. Explicit synthetic user
// sends only; automatic compaction is disabled and all external traffic absent.
import { ConversationRepository } from '../../conversations';
import { ProfileRepository } from '../../profiles';
import { DraftRepository } from '../../drafts';
import { FoundationController } from '../../foundation/controller';
import { HttpTransport } from '../../model';
import { RuntimePreferencesRepository } from '../../eta/runtimePreferences';
import { array, object } from '../../eta/protocol/providerTypes';
export const CONTEXT_LOW_FIXTURE_TRIGGER='context-low-fixture-41';
export const CONTEXT_KNOWN_FIXTURE_TRIGGER='context-known-fixture-41';
export const CONTEXT_FIXTURE_WINDOW=10000;
export const CONTEXT_LOW_FIXTURE_REPLY='Synthetic low context measurement.';
export const CONTEXT_KNOWN_FIXTURE_REPLY='Synthetic known context measurement.';
class ContextFixtureMemory{
  constructor(private raw:string=''){}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}
function exactTrigger(body:string,expected:string):boolean{
  try{
    const request=object(JSON.parse(body));
    if(array(request?.tools).length!==0)return false;
    const messages=array(request?.messages),last=object(messages[messages.length-1]);
    const parts=array(last?.content),part=parts.length===1?object(parts[0]):null;
    return last?.role==='user'&&(last.content===expected||
      (part?.type==='text'&&part.text===expected));
  }catch(_){return false;}
}
export interface ContextRingPreviewFixture{
  controller:FoundationController;
  requestCount:()=>number;
}
export function createContextRingPreviewFixture():ContextRingPreviewFixture{
  let sequence=0,calls=0;
  const id=()=> 'context-ring-preview-'+String(++sequence);
  const preferences=new RuntimePreferencesRepository(new ContextFixtureMemory(JSON.stringify({thinkingEnabled:true,autoCompactionEnabled:false})));
  const profiles=new ProfileRepository(new ContextFixtureMemory(JSON.stringify({selectedId:'context-ring-preview-profile',profiles:[
    {id:'context-ring-preview-profile',name:'示例模型服务',baseUrl:'https://fixture.invalid/v1',model:'示例模型',models:['示例模型'],streaming:true,screenshots:false,allowInsecureHttp:false,
      metadata:[{id:'示例模型',name:'示例模型',source:'custom',contextWindow:CONTEXT_FIXTURE_WINDOW}]}
  ]})),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  let controller:FoundationController;
  const chats=new ConversationRepository(new ContextFixtureMemory(),id,Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(new ContextFixtureMemory());
  const transport=():HttpTransport=>{
    let stopped=false;
    return {
      cancel:()=>{stopped=true;},
      post:async()=>{calls++;throw Error('Synthetic context fixture requires the exact streaming request');},
      get:async()=>{throw Error('Synthetic context fixture has no catalog endpoint');},
      stream:async(_url,_headers,body,onChunk)=>{
        calls++;
        if(stopped)throw Error('CANCELLED');
        const low=calls===1&&exactTrigger(body,CONTEXT_LOW_FIXTURE_TRIGGER);
        const known=calls===2&&exactTrigger(body,CONTEXT_KNOWN_FIXTURE_TRIGGER);
        if(!low&&!known)throw Error('Synthetic context fixture rejects all other requests');
        const input=low?2999:3000,output=3;
        onChunk('data: '+JSON.stringify({choices:[{delta:{content:low?CONTEXT_LOW_FIXTURE_REPLY:CONTEXT_KNOWN_FIXTURE_REPLY},finish_reason:null}]})+'\n\n');
        onChunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\n');
        onChunk('data: '+JSON.stringify({choices:[],usage:{prompt_tokens:input,completion_tokens:output,total_tokens:input+output}})+'\n\n');
        onChunk('data: [DONE]\n\n');
      }
    };
  };
  controller=new FoundationController({elapsed:Date.now,chats,profiles,drafts,runtimePreferences:preferences,uuid:id,transport,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();await preferences.load();}});
  return {controller,requestCount:()=>calls};
}
