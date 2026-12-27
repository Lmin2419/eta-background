// Dedicated own-app Previewer fixture; never imported by Index or normal FoundationPreview.
// No real HTTP transport, secrets, device execution, or storage outside this in-memory session.
import { ConversationRepository } from '../../conversations';
import { ProfileRepository } from '../../profiles';
import { DraftRepository } from '../../drafts';
import { FoundationController } from '../../foundation/controller';
import { HttpTransport } from '../../model';
import { array, object } from '../../eta/protocol/providerTypes';
export const QUEUE_PREVIEW_TRIGGER='queue-fixture-41';
export const QUEUE_PREVIEW_PARTIAL='Queue fixture is waiting for manual stop.';
const WATCHDOG_MS=90000;
class QueueFixtureMemory {
  constructor(private raw:string=''){}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}
function isExactTrigger(body:string):boolean {
  try {
    const messages=array(object(JSON.parse(body))?.messages), last=object(messages[messages.length-1]);
    const parts=array(last?.content),part=parts.length===1?object(parts[0]):null;
    return last?.role==='user'&&(last.content===QUEUE_PREVIEW_TRIGGER||
      (part?.type==='text'&&part.text===QUEUE_PREVIEW_TRIGGER));
  } catch (_) { return false; }
}
export interface QueuePreviewFixture {
  controller:FoundationController;
  requestCount:()=>number;
}
export function createQueuePreviewFixture():QueuePreviewFixture {
  let seq=0,calls=0;
  const id=()=> 'queue-preview-'+String(++seq);
  const profiles=new ProfileRepository(new QueueFixtureMemory(JSON.stringify({selectedId:'queue-preview-profile',profiles:[
    {id:'queue-preview-profile',name:'示例模型服务',baseUrl:'https://fixture.invalid/v1',model:'示例模型',models:['示例模型'],streaming:true,screenshots:false,allowInsecureHttp:false}
  ]})),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  let controller:FoundationController;
  const chats=new ConversationRepository(new QueueFixtureMemory(),id,Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(new QueueFixtureMemory());
  const transport=():HttpTransport=>{
    let stopped=false,release:(()=>void)|undefined;
    return {
      cancel:()=>{stopped=true;release?.();},
      post:async()=>{calls++;throw Error('Synthetic queue fixture requires the exact first streaming request');},
      get:async()=>{throw Error('Synthetic queue fixture has no model catalog endpoint');},
      stream:async(_url,_headers,body,onChunk)=>{
        calls++;
        if(calls!==1||!isExactTrigger(body))throw Error('Synthetic queue fixture rejects all other requests');
        if(stopped)throw Error('CANCELLED');
        onChunk('data: '+JSON.stringify({choices:[{delta:{content:QUEUE_PREVIEW_PARTIAL},finish_reason:null}]})+'\n\n');
        // No completion event: only explicit Stop releases the ordinary controller's
        // pending stream. Watchdog disables this fixture session, never marks success.
        await new Promise<void>((resolve,reject)=>{
          if(stopped){resolve();return;}
          const timer=setTimeout(()=>{
            release=undefined;
            reject(Error('Synthetic queue fixture watchdog expired before manual stop'));
            // Only this isolated Previewer fixture: prevent a failed watchdog
            // from automatically admitting queued inputs after the deadline.
            controller.foreground(false);
          },WATCHDOG_MS);
          release=()=>{clearTimeout(timer);release=undefined;resolve();};
        });
        throw Error('CANCELLED');
      }
    };
  };
  controller=new FoundationController({chats,profiles,drafts,uuid:id,transport,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,requestCount:()=>calls};
}
