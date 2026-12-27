// Own-app A3 preview fixture: exactly two manually sent synthetic text turns.
// No network, external operations, device tools, background requests or replay.
import { ConversationRepository } from '../../conversations';
import { ProfileRepository } from '../../profiles';
import { DraftRepository } from '../../drafts';
import { FoundationController } from '../../foundation/controller';
import { HttpTransport } from '../../model';
import { RuntimePreferencesRepository } from '../../eta/runtimePreferences';
import { array, object } from '../../eta/protocol/providerTypes';

export const A3_PRIOR_REQUEST='prior a3';
export const A3_PRIOR_REPLY='Synthetic first reply completed.';
export const A3_PARTIAL_REQUEST='partial a3';
export const A3_PARTIAL_REPLY='Synthetic second reply received.';
class FixtureMemory{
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
    return last?.role==='user'&&(last.content===expected||(part?.type==='text'&&part.text===expected));
  }catch(_){return false;}
}
function delta(content:string):string{
  return 'data: '+JSON.stringify({choices:[{delta:{content},finish_reason:null}]})+'\n\n';
}
export interface PartialResponsePreviewFixture{
  controller:FoundationController;
  requestCount:()=>number;
  disconnectReady:()=>boolean;
  disconnect:()=>void;
}
export function createPartialResponsePreviewFixture():PartialResponsePreviewFixture{
  let sequence=0,calls=0,release:(()=>void)|undefined;
  const id=()=> 'a3-preview-'+String(++sequence);
  const preferences=new RuntimePreferencesRepository(new FixtureMemory(JSON.stringify({thinkingEnabled:true,autoCompactionEnabled:false})));
  const profiles=new ProfileRepository(new FixtureMemory(JSON.stringify({selectedId:'a3-preview-profile',profiles:[
    {id:'a3-preview-profile',name:'示例模型服务',baseUrl:'https://fixture.invalid/v1',model:'示例模型',models:['示例模型'],
      streaming:true,screenshots:false,allowInsecureHttp:false}
  ]})),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  let controller:FoundationController;
  const chats=new ConversationRepository(new FixtureMemory(),id,Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(new FixtureMemory());
  function disconnect():void{
    const current=release;release=undefined;current?.();
  }
  const transport=():HttpTransport=>({
    cancel:disconnect,
    post:async()=>{calls++;throw Error('Synthetic fixture requires explicit streaming text');},
    get:async()=>{throw Error('Synthetic fixture has no catalog endpoint');},
    stream:async(_url,_headers,body,onChunk)=>{
      calls++;
      if(calls===1&&exactTrigger(body,A3_PRIOR_REQUEST)){
        onChunk(delta(A3_PRIOR_REPLY));
        onChunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');
        return;
      }
      if(calls!==2||!exactTrigger(body,A3_PARTIAL_REQUEST))throw Error('Synthetic fixture rejects all other requests');
      const pending=new Promise<void>(resolve=>{release=resolve;});
      onChunk(delta(A3_PARTIAL_REPLY));
      await pending;
      throw Error('Synthetic streaming disconnection');
    }
  });
  controller=new FoundationController({chats,profiles,drafts,runtimePreferences:preferences,uuid:id,transport,
    // As in FoundationPreview, use the same clock as the local fixture repository
    // and a UTC formatter so actual persisted conversations appear in paneGroups.
    paneDate:()=>({now:Date.now(),locale:'zh',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'昨天',recentLabel:'最近',
      formatter:{calendarDate:(ms:number)=>{const d=new Date(ms);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},
      format:(ms:number)=>new Date(ms).toISOString().slice(11,16),mediumDate:(ms:number)=>new Date(ms).toISOString().slice(0,10)}}),
    load:async()=>{await profiles.load();await chats.load();await drafts.load();await preferences.load();}});
  return {controller,requestCount:()=>calls,disconnectReady:()=>release!==undefined,disconnect};
}
