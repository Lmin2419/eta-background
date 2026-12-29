// From agent/voice/SpeechAccountVoices.kt, ui/voice/SpeechAccountVoiceSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { speechRoot } from './providerAsr';
import { TtsEngine } from './providerTts';
import { object, array, JsonObject } from '../eta/protocol/providerTypes';

export type VoiceKind='cloned'|'designed'|'system'|'other';
export interface AccountVoice {id:string;name:string;category:VoiceKind;description:string;language:string}
export interface VoiceRequest {url:string;headers:Record<string,string>;post?:string}
export interface VoiceResponse {status:number;body:string}
export type VoiceLoader=(request:VoiceRequest,onCancel:(stop:()=>void)=>void)=>Promise<VoiceResponse>;
const order:VoiceKind[]=['cloned','designed','system','other'];
// SpeechAccountVoices.kt limits are shared across the entire account request.
const MAX_VOICES=500,MAX_PAGES=5,MAX_DESCRIPTION=160,DEADLINE=20000;
const text=(value:unknown)=>typeof value==='string'?value.trim():'';
function first(...values:unknown[]):string{return values.map(text).find(v=>!!v)||'';}
function description(value:unknown):string{
  return (Array.isArray(value)?value.map(text).filter(Boolean).join('；'):text(value)).slice(0,MAX_DESCRIPTION);
}
function kind(row:JsonObject,id:string):VoiceKind{
  const type=first(row.type,row.voice_type).toUpperCase();
  if(/REPLICAT|CLON/.test(type))return 'cloned';
  if(/PROMPT|DESIGN/.test(type))return 'designed';
  if(/PREBUILT|SYSTEM/.test(type))return 'system';
  return id.startsWith('voice_')?'designed':'other';
}
function data(response:VoiceResponse):JsonObject{
  let json:JsonObject|null=null;
  try{json=object(JSON.parse(response.body));}catch(_){}
  const code=Number(object(json?.error)?.code||response.status);
  const minimax=Number(object(json?.base_resp)?.status_code||0);
  if(code===401||code===403||minimax===1004)throw Error('auth');
  if(code===429||minimax===1002||minimax===1039)throw Error('rate');
  if(code===408||code===504||minimax===1001)throw Error('timeout');
  if(code<200||code>=300)throw Error('http '+code);
  if(!json||json.error!=null||minimax!==0)throw Error('unreadable');
  return json;
}
export function filterVoices(voices:AccountVoice[],query:string,selected:string):AccountVoice[]{
  const needle=query.trim().toLowerCase(),category=voices.some(v=>v.category===selected)?selected:'';
  return voices.filter(v=>(!category||v.category===category)&&(!needle||
    [v.name,v.id,v.description,v.language].some(value=>value.toLowerCase().includes(needle))));
}
export function voiceCategories(voices:AccountVoice[]):VoiceKind[]{
  return [...new Set(voices.map(v=>v.category))];
}
export class AccountVoiceQuery {
  private abort:()=>void=()=>{};
  private generation=0;
  cancel():void{this.generation++;this.abort();this.abort=()=>{};}
  async request(provider:TtsEngine,url:string,key:string,load:VoiceLoader|undefined):Promise<AccountVoice[]>{
    this.cancel();
    if(provider!=='minimax'&&provider!=='gemini'||!load)throw Error('unsupported');
    const base=speechRoot(url),secret=key.trim();
    if(!secret)throw Error('missing');
    if(!/^[!-~]+$/.test(secret))throw Error('auth');
    if(!base)throw Error('url');
    const generation=this.generation;
    let stop=()=>{},timer:ReturnType<typeof setTimeout>|undefined;
    const stopped=new Promise<never>((_resolve,reject)=>{
      const end=(code:string)=>{reject(Error(code));stop();};
      this.abort=()=>end('cancelled');
      timer=setTimeout(()=>{if(generation===this.generation){this.generation++;end('timeout');this.abort=()=>{};}},DEADLINE);
    });
    const fetch=async(request:VoiceRequest)=>{
      const result=await load(request,handler=>{stop=handler;});
      if(generation!==this.generation)throw Error('cancelled');
      stop=()=>{};return data(result);
    };
    const run=async()=>{
      const voices=new Map<string,AccountVoice>();
      if(provider==='minimax'){
        const result=await fetch({url:base+'/v1/get_voice',headers:{Authorization:'Bearer '+secret,'Content-Type':'application/json'},
          post:JSON.stringify({voice_type:'all'})});
        const collect=(field:string,category:VoiceKind)=>{
          for(const item of array(result[field])){
            if(voices.size>=MAX_VOICES)break;
            const row=object(item),id=text(row?.voice_id);
            if(!row||!id||voices.has(id))continue;
            voices.set(id,{id,category,name:first(row.voice_name,id),description:description(row.description),language:''});
          }
        };
        collect('voice_cloning','cloned');collect('voice_generation','designed');collect('system_voice','system');
      }else{
        const tokens=new Set<string>();
        let token='';
        for(let i=0;i<MAX_PAGES;i++){
          const result=await fetch({url:base+'/v1beta/voices'+(token?'?pageToken='+encodeURIComponent(token):''),headers:{'x-goog-api-key':secret}});
          for(const item of array(result.voices)){
            if(voices.size>=MAX_VOICES)break;
            const row=object(item);
            if(!row)continue;
            const id=first(row.voice_id,row.voiceId,row.id,text(row.name).split('/').pop());
            if(!id||voices.has(id))continue;
            voices.set(id,{id,category:kind(row,id),name:first(row.display_name,row.displayName,id),
              description:description(row.description)||[text(row.gender),text(row.accent)].filter(Boolean).join(' · '),
              language:first(row.language_code,row.languageCode)});
          }
          token=first(result.next_page_token,result.nextPageToken);
          if(voices.size>=MAX_VOICES||!token||tokens.has(token))break;
          tokens.add(token);
        }
      }
      return [...voices.values()].sort((a,b)=>order.indexOf(a.category)-order.indexOf(b.category));
    };
    try{return await Promise.race([run(),stopped]);}
    finally{if(timer!==undefined)clearTimeout(timer);if(generation===this.generation)this.abort=()=>{};}
  }
}
