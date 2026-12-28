// Dedicated offline Previewer-only ordinary-chat fixture; never imported by
// Index or normal FoundationPreview. All data and provider responses are synthetic.
import { ConversationRepository } from '../../conversations';
import { ProfileRepository } from '../../profiles';
import { DraftRepository } from '../../drafts';
import { previewPaneDate } from '../../foundation/previewPaneDate';
import { FoundationController } from '../../foundation/controller';
import { HttpTransport } from '../../model';
import { array, object } from '../../eta/protocol/providerTypes';
export const THINKING_PREVIEW_TRIGGER='thinking-fixture-41';
export const THINKING_PREVIEW_FIRST='Recorded fixture thought A. ';
export const THINKING_PREVIEW_SECOND='Recorded fixture thought B.';
export const THINKING_PREVIEW_ANSWER='Synthetic final answer.';
class ThinkingFixtureMemory {
  constructor(private raw:string=''){}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}
function exactTrigger(body:string):boolean{
  try{
    const messages=array(object(JSON.parse(body))?.messages),last=object(messages[messages.length-1]);
    const parts=array(last?.content),part=parts.length===1?object(parts[0]):null;
    return last?.role==='user'&&(last.content===THINKING_PREVIEW_TRIGGER||
      (part?.type==='text'&&part.text===THINKING_PREVIEW_TRIGGER));
  }catch(_){return false;}
}
function delta(value:Record<string,string>):string{
  return 'data: '+JSON.stringify({choices:[{delta:value,finish_reason:null}]})+'\n\n';
}
export interface ThinkingPreviewFixture{
  controller:FoundationController;
  requestCount:()=>number;
}
export function createThinkingPreviewFixture():ThinkingPreviewFixture{
  let sequence=0,calls=0;
  const id=()=> 'thinking-preview-'+String(++sequence);
  const profiles=new ProfileRepository(new ThinkingFixtureMemory(JSON.stringify({selectedId:'thinking-preview-profile',profiles:[
    {id:'thinking-preview-profile',name:'示例模型服务',baseUrl:'https://fixture.invalid/v1',model:'示例模型',models:['示例模型'],streaming:true,screenshots:false,allowInsecureHttp:false}
  ]})),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  let controller:FoundationController;
  const chats=new ConversationRepository(new ThinkingFixtureMemory(),id,Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(new ThinkingFixtureMemory());
  const transport=():HttpTransport=>{
    let stopped=false;
    return {
      cancel:()=>{stopped=true;},
      post:async()=>{calls++;throw Error('Synthetic thinking fixture requires the exact first streaming request');},
      get:async()=>{throw Error('Synthetic thinking fixture has no catalog endpoint');},
      stream:async(_url,_headers,body,onChunk)=>{
        calls++;
        if(calls!==1||!exactTrigger(body))throw Error('Synthetic thinking fixture rejects all other requests');
        if(stopped)throw Error('CANCELLED');
        onChunk(delta({reasoning_content:THINKING_PREVIEW_FIRST}));
        onChunk(delta({reasoning_content:THINKING_PREVIEW_SECOND}));
        onChunk(delta({content:THINKING_PREVIEW_ANSWER}));
        onChunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');
      }
    };
  };
  controller=new FoundationController({chats,profiles,drafts,uuid:id,transport,paneDate:previewPaneDate,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,requestCount:()=>calls};
}

// Separate read-only fixture: the ordinary local history is already durable.
// The controller projects it as normal; every transport attempt fails before any request.
export const RECORDED_LOCAL_TIME_REPLY='Recorded local clock answer.';
export const RECORDED_LOCAL_TIME_PRIVATE_DETAIL='SYNTHETIC PRIVATE DETAIL MUST NOT DISPLAY';
export function createRecordedLocalTimePreviewFixture():ThinkingPreviewFixture{
  let sequence=0,attempts=0;
  const id=()=> 'recorded-local-time-preview-'+String(++sequence);
  const profiles=new ProfileRepository(new ThinkingFixtureMemory(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  const fixtureDocument={
    version:1,selectedId:'local-time-preview-chat',conversations:[{
      id:'local-time-preview-chat',title:'Recorded local chat',createdAt:1,updatedAt:3,
      profileId:'',mode:'chat',turns:[{
        id:'local-time-preview-turn',request:'Recorded local question.',reply:RECORDED_LOCAL_TIME_REPLY,
        mode:'chat',modelLabel:'',startedAt:1,endedAt:3,status:'completed',notice:'',steps:[{
          id:'synthetic-local-time-private-step-id',tool:'time_now',status:'completed',startedAt:1,endedAt:2,
          detail:RECORDED_LOCAL_TIME_PRIVATE_DETAIL
        }]
      }]
    }]
  };
  let controller:FoundationController;
  const chats=new ConversationRepository(new ThinkingFixtureMemory(JSON.stringify(fixtureDocument)),id,Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(new ThinkingFixtureMemory());
  const transport=():HttpTransport=>{attempts++;throw Error('Read-only local history fixture rejects all transport');};
  controller=new FoundationController({chats,profiles,drafts,uuid:id,transport,paneDate:previewPaneDate,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,requestCount:()=>attempts};
}
