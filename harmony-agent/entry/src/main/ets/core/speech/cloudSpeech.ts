import { BoundConnection,BoundOutput,SpeechBinding,bindSpeech,boundOutput,boundTranscript,copyBinding,validBindings } from './boundSpeech';
import { normalizeDoubao } from './doubaoTts';
import { RealtimeEngine,QwenAsrConfig,DoubaoAsrConfig,realtime,qwenEndpoint,readyStream,validRealtimeFields,flashModel,fileModel } from './realtimeAsr';
import { TtsConnection, TtsConnections, TtsProvider, ttsDefaults, allTtsProviders, ttsProviders, activeTts, validTts } from './providerTts';
// Adapted from agent/voice/{FileSpeechRecognition,OssSpeechSigner,SpeechOssUpload}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AsrConnections, AsrProvider, activeConnection, asrDefaults, isProviderEngine, providerTranscript, validConnection } from './providerAsr';
import { utf8Size } from '../eta/searchSuggestionsBudget';
import { ProfileRepository, SecretStorage } from '../profiles';
import { ConversationStorage } from '../conversations';

export type SpeechEngine='system'|'bound'|'flash'|'file'|AsrProvider|RealtimeEngine;
export interface OssConfig {
  region:string;
  endpoint:string;
  bucket:string;
  prefix:string;
  accessId:string;
  accessSecret:string;
}
export interface CloudAccount {
  international:boolean;
  key:string;
  oss:OssConfig;
  asr?:AsrConnections;
  tts?:TtsConnections;
  qwenAsr?:QwenAsrConfig;
  doubaoAsr?:DoubaoAsrConfig;
  silenceMs?:number;
  asrBinding?:SpeechBinding;
  ttsBinding?:SpeechBinding;
}
export const emptyCloud=():CloudAccount=>({international:false,key:'',oss:{region:'cn-beijing',
  endpoint:'https://oss-cn-beijing.aliyuncs.com',bucket:'',prefix:'eta-speech/',accessId:'',accessSecret:''}});
const validHeader=(value:string)=>typeof value==='string'&&/^[!-~]+$/.test(value);
// SpeechOssScreen.kt @ 263f2bc56. Visual wrapping is not part of the address.
export function normalizeOssEndpoint(value:string):string{return value.replace(/[\r\n]/g,'').trim();}
export function validOss(oss:OssConfig):boolean{
  return !!oss&&typeof oss.region==='string'&&typeof oss.prefix==='string'&&typeof oss.accessId==='string'&&typeof oss.bucket==='string'&&
    /^[a-z]+-[a-z0-9-]+$/.test(oss.region)&&oss.endpoint==='https://oss-'+oss.region+'.aliyuncs.com'&&
    /^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$/.test(oss.bucket)&&/^([A-Za-z0-9_-]+\/)*[A-Za-z0-9_-]*$/.test(oss.prefix)&&
    /^[A-Za-z0-9_-]+$/.test(oss.accessId)&&validHeader(oss.accessSecret);
}
export function cloudReady(engine:SpeechEngine,account:CloudAccount):boolean{
  if(engine==='bound')return !!account?.asrBinding&&validBindings(account);
  if(realtime(engine))return !!account&&readyStream(engine,account);
  if(isProviderEngine(engine))return !!account?.asr&&validConnection(engine,account.asr[engine]);
  return engine==='system'||!!account&&validRealtimeFields(account)&&typeof account.international==='boolean'&&validHeader(account.key)&&(engine==='flash'||engine==='file'&&validOss(account.oss));
}

// The alias identifies the exact unreadable entry. A second attempt must not
// discard a working account or a credential written by another page.
export class SpeechCredentialsLost extends Error {
  constructor(readonly alias:string){super('speech credentials');}
}

/** Only a generated pointer lives in the document store. Rotation publishes
 * the replacement ASSET entry before removing the previous one. */
export class CloudSpeechStore {
  private tail:Promise<void>=Promise.resolve();
  constructor(private pointer:ConversationStorage,private secrets:SecretStorage,private uuid:()=>string,private profiles?:ProfileRepository,readonly voiceLoader?:import('./accountVoices').VoiceLoader){}
  /** The native ASSET store accepts at most 1024 bytes per item. Publish
   * the manifest last, so a failed write never shadows the old alias. */
  private async writeAsset(name:string,value:string):Promise<void>{
    if(utf8Size(value)<=1024){await this.secrets.put(name,value);return;}
    let count=0,chunk='',size=0;
    const stage=async()=>{await this.secrets.put(name+'-'+count,chunk);count++;};
    try{
      for(const char of value){
        const bytes=utf8Size(char);
        if(size+bytes>1024){await stage();chunk='';size=0;}
        chunk+=char;size+=bytes;
      }
      if(chunk)await stage();
      await this.secrets.put(name,'parts:'+count);
    }catch(e){
      while(count)await this.secrets.remove(name+'-'+ --count).catch(()=>{});
      throw e;
    }
  }
  private async readAsset(name:string,remove=false):Promise<string>{
    const value=await this.secrets.get(name);
    let data=value;
    if(/^parts:[0-9]+$/.test(value)){
      const parts=Number(value.slice(6));
      if(!Number.isSafeInteger(parts)||parts<=1)throw Error('speech credentials');
      data='';
      for(let i=0;i<parts;i++){
        if(remove)await this.secrets.remove(name+'-'+i);
        else{
          const chunk=await this.secrets.get(name+'-'+i);
          if(!chunk)throw Error('speech credentials');
          data+=chunk;
        }
      }
    }
    if(remove)await this.secrets.remove(name);
    return data;
  }
  async boundInput(account:CloudAccount):Promise<BoundConnection>{
    return bindSpeech(this.profiles,account.asrBinding,false);
  }
  async boundSpeaker(binding?:SpeechBinding):Promise<BoundOutput>{
    const account=await this.read();
    return boundOutput(await bindSpeech(this.profiles,binding||account.ttsBinding,true),account);
  }
  async effective(engine:SpeechEngine,account?:CloudAccount):Promise<CloudAccount>{
    const saved=account||await this.read();
    if(engine==='bound')await this.boundInput(saved);
    if(!isProviderEngine(engine))return saved;
    const asr=saved.asr||asrDefaults();
    const result=await activeConnection(engine,asr[engine],this.profiles);
    return {...saved,asr:{...asr,[engine]:result}};
  }
  async effectiveTts(provider:TtsProvider,preview?:TtsConnection):Promise<TtsConnection>{
    return activeTts(provider,preview||((await this.read()).tts||ttsDefaults())[provider],this.profiles);
  }
  private async alias():Promise<string>{
    const name=await this.pointer.read()||'';
    if(name&&!/^speech-[a-zA-Z0-9_-]{1,80}$/.test(name))throw Error('speech credentials');
    return name;
  }
  async read():Promise<CloudAccount>{
    const name=await this.alias();
    if(!name)return emptyCloud();
    try{return await this.readAccount(name);}
    catch(_){throw new SpeechCredentialsLost(name);}
  }
  private async readAccount(name:string):Promise<CloudAccount>{
    let account:CloudAccount;
    try{account=JSON.parse(await this.readAsset(name)) as CloudAccount;}
    catch(_){throw Error('speech credentials');}
    if(!account||!validBindings(account)||!validRealtimeFields(account)||typeof account.key!=='string'||typeof account.international!=='boolean'||!account.oss)throw Error('speech credentials');
    if(account.asr&&(!validConnection('mimo',account.asr.mimo,false)||!validConnection('deepseek',account.asr.deepseek,false)||
      !validConnection('openai',account.asr.openai,false)))throw Error('speech credentials');
    // Old vault records lack both additions. Never repair partially missing
    // fields by silently discarding a credential or replacing a damaged entry.
    if(account.tts&&account.tts.qwen===undefined&&account.tts.doubao===undefined&&
      ttsProviders.every(provider=>!!account.tts![provider])){
      const defaults=ttsDefaults();
      account.tts.qwen=defaults.qwen;account.tts.doubao=defaults.doubao;
    }
    if(account.tts&&allTtsProviders.some(provider=>!validTts(provider,account.tts![provider],false)))throw Error('speech credentials');
    if(account.tts)account.tts.doubao=normalizeDoubao(account.tts.doubao);
    return account;
  }
  // Called only after showing the affected account types and an explicit
  // reset confirmation. Failed writes keep the old pointer for a later retry.
  recover(failure:SpeechCredentialsLost):Promise<void>{
    const next=this.tail.then(async()=>{
      const previous=await this.alias();
      if(!previous||previous!==failure.alias)throw Error('speech credentials changed');
      try{await this.readAccount(previous);return;}catch(_){}
      const name='speech-'+this.uuid();
      if(name===previous||!/^speech-[a-zA-Z0-9_-]{1,80}$/.test(name))throw Error('speech credentials');
      await this.writeAsset(name,JSON.stringify(emptyCloud()));
      try{
        if(previous!==await this.alias())throw Error('speech credentials changed');
        await this.pointer.write(name);
      }catch(e){await this.readAsset(name,true).catch(()=>{});throw e;}
      await this.readAsset(previous,true).catch(()=>{});
    });
    this.tail=next.catch(()=>{});
    return next;
  }
  save(change:Partial<CloudAccount>):Promise<void>{
    const patch={...change,...(change.asrBinding?{asrBinding:copyBinding(change.asrBinding)}:{}),
      ...(change.ttsBinding?{ttsBinding:copyBinding(change.ttsBinding)}:{}),...(change.qwenAsr?{qwenAsr:{...change.qwenAsr}}:{}),
      ...(change.doubaoAsr?{doubaoAsr:{...change.doubaoAsr}}:{}),...(change.tts?{tts:JSON.parse(JSON.stringify(change.tts)) as TtsConnections}:{}),...(change.asr?{asr:JSON.parse(JSON.stringify(change.asr)) as AsrConnections}:{}),...(change.oss?{oss:{...change.oss}}:{})};
    const next=this.tail.then(async()=>{
      const old=await this.alias(),account={...await this.read(),...patch};
      if(!validBindings(account)||!validRealtimeFields(account)||(account.key&&!validHeader(account.key))||typeof account.international!=='boolean'||patch.oss&&!validOss(patch.oss))throw Error('speech credentials');
      if(account.asr&&(!validConnection('mimo',account.asr.mimo,false)||!validConnection('deepseek',account.asr.deepseek,false)||
        !validConnection('openai',account.asr.openai,false)))throw Error('speech credentials');
      if(account.tts&&allTtsProviders.some(provider=>!validTts(provider,account.tts![provider],false)))throw Error('speech credentials');
      const name='speech-'+this.uuid();
      if(name===old||!/^speech-[a-zA-Z0-9_-]{1,80}$/.test(name))throw Error('speech credentials');
      await this.writeAsset(name,JSON.stringify(account));
      try{await this.pointer.write(name);}
      catch(e){await this.readAsset(name,true).catch(()=>{});throw e;}
      if(old)await this.readAsset(old,true).catch(()=>{});
    });
    this.tail=next.catch(()=>{});
    return next;
  }
}
export interface SpeechCrypto {
  sha256(data:string):Promise<string>;
  hmac(key:Uint8Array,data:string):Promise<Uint8Array>;
  base64(data:Uint8Array):string;
  encode(data:string):Uint8Array;
}
export interface SpeechHttp {
  send(method:'POST'|'GET'|'PUT'|'DELETE',url:string,headers:Record<string,string>,body?:Uint8Array|string):Promise<string>;
  pause():Promise<void>;
}
export function asWav(pcm:Uint8Array):Uint8Array{
  if(!pcm.length||pcm.length>1920000||pcm.length%2)throw Error('audio length');
  const bytes=new Uint8Array(44+pcm.length),view=new DataView(bytes.buffer);
  const ascii=(index:number,value:string)=>{for(let i=0;i<value.length;i++)bytes[index+i]=value.charCodeAt(i);};
  ascii(0,'RIFF');view.setUint32(4,36+pcm.length,true);ascii(8,'WAVEfmt ');view.setUint32(16,16,true);
  view.setUint16(20,1,true);view.setUint16(22,1,true);view.setUint32(24,16000,true);view.setUint32(28,32000,true);
  view.setUint16(32,2,true);view.setUint16(34,16,true);ascii(36,'data');view.setUint32(40,pcm.length,true);bytes.set(pcm,44);
  return bytes;
}
const hex=(bytes:Uint8Array)=>Array.from(bytes).map(v=>v.toString(16).padStart(2,'0')).join('');
// FileSpeechRecognition.kt times the entire recognition, including uploads.
// SpeechHttp.kt caps JSON bytes. A task id has a character set but no length cap.
export const speechFileTimeout=300000;
const taskPattern=/^[A-Za-z0-9_-]+$/;
const validKey=(name:string)=>/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\.wav$/.test(name);
interface Pending {account:string;name:string}
export class CloudSpeech {
  private working=false;
  constructor(private crypto:SpeechCrypto,private journal:ConversationStorage,private uuid:()=>string,private now:()=>number=Date.now){}
  private async pending():Promise<Pending[]>{
    let rows:Pending[];
    try{rows=JSON.parse(await this.journal.read()||'[]') as Pending[];}
    catch(_){throw Error('speech cleanup');}
    if(!Array.isArray(rows)||rows.length>100||rows.some(r=>!r||typeof r.account!=='string'||!validKey(r.name)))throw Error('speech cleanup');
    return rows;
  }
  private async identity(oss:OssConfig):Promise<string>{
    return this.crypto.sha256(JSON.stringify([oss.region,oss.bucket,oss.prefix,oss.accessId]));
  }
  private async sign(oss:OssConfig,name:string,method:'PUT'|'DELETE'|'GET'):Promise<{url:string;headers:Record<string,string>}>{
    if(!validOss(oss)||!validKey(name))throw Error('speech configuration');
    const host=oss.bucket+'.'+oss.endpoint.slice(8),prefix=oss.prefix.replace(/\/$/,'');
    const path='/'+(prefix?prefix+'/':'')+name,url='https://'+host+path;
    const stamp=new Date(this.now()).toISOString().replace(/[-:]/g,'').slice(0,15)+'Z';
    const parts=[stamp.slice(0,8),oss.region,'oss','aliyun_v4_request'],scope=parts.join('/');
    const algorithm='OSS4-HMAC-SHA256',credential=oss.accessId+'/'+scope;
    const headers:Record<string,string>={'x-oss-content-sha256':'UNSIGNED-PAYLOAD','x-oss-date':stamp};
    if(method==='PUT'){headers['content-type']='audio/wav';headers['x-oss-object-acl']='private';}
    const query=method==='GET'?'x-oss-additional-headers=host&x-oss-credential='+encodeURIComponent(credential)+
      '&x-oss-date='+stamp+'&x-oss-expires=900&x-oss-signature-version='+algorithm:'';
    const fields=method==='GET'?'host:'+host+'\n\nhost':Object.keys(headers).sort().map(key=>key+':'+headers[key]+'\n').join('')+'\n';
    const canonical=[method,'/'+oss.bucket+path,query,fields,'UNSIGNED-PAYLOAD'].join('\n');
    const input=[algorithm,stamp,scope,await this.crypto.sha256(canonical)].join('\n');
    let key=this.crypto.encode('aliyun_v4'+oss.accessSecret);
    try{
      for(const part of parts){const fresh=await this.crypto.hmac(key,part);key.fill(0);key=fresh;}
      const signature=hex(await this.crypto.hmac(key,input));
      if(method==='GET')return {url:url+'?'+query+'&x-oss-signature='+signature,headers:{}};
      headers.Authorization=algorithm+' Credential='+credential+', Signature='+signature;
      return {url,headers};
    }finally{key.fill(0);}
  }
  private async cleanup(http:SpeechHttp,oss:OssConfig,row:Pending,remove:boolean):Promise<void>{
    const request=await this.sign(oss,row.name,'DELETE');
    await http.send('DELETE',request.url,request.headers);
    if(remove)await this.journal.write(JSON.stringify((await this.pending()).filter(r=>r.account!==row.account||r.name!==row.name)));
  }
  async retry(http:SpeechHttp,oss:OssConfig,alive:()=>boolean=()=>true):Promise<void>{
    if(this.working||!validOss(oss))return;
    this.working=true;
    try{
      const owner=await this.identity(oss);
      // SpeechOssUpload.kt retains a failed entry and keeps cleaning the rest.
      for(const row of (await this.pending()).filter(r=>r.account===owner).slice(0,20)){
        if(!alive())break;
        await this.cleanup(http,oss,row,true).catch(()=>{});
      }
    }finally{this.working=false;}
  }
  async transcribe(engine:SpeechEngine,account:CloudAccount,pcm:Uint8Array,http:SpeechHttp,alive:()=>boolean,bound?:BoundConnection):Promise<string>{
    if(this.working||engine==='system'||realtime(engine)||!cloudReady(engine,account)||!alive())throw Error('speech configuration');
    const deadline=this.now()+speechFileTimeout;
    const check=()=>{
      if(!alive())throw Error('speech cancelled');
      if(this.now()>=deadline)throw Error('speech timeout');
    };
    const base=qwenEndpoint(account),language=account.qwenAsr?.language.trim()||undefined;
    const auth={Authorization:'Bearer '+account.key};
    const wav=asWav(pcm);
    this.working=true;
    try{
      if(engine==='bound'){
        if(!bound)throw Error('speech binding');
        const text=await boundTranscript(bound,account,wav,this.crypto,http,this.uuid);
        check();return text;
      }
      if(isProviderEngine(engine)){
        const text=await providerTranscript(engine,account.asr![engine],wav,this.crypto,http,this.uuid);
        check();return text;
      }
      if(engine==='flash'){
        const audio={type:'input_audio',input_audio:{data:'data:audio/wav;base64,'+this.crypto.base64(wav)}};
        const body=JSON.stringify({model:account.qwenAsr?.flashModel.trim()||flashModel,stream:false,messages:[{role:'user',content:[audio]}],asr_options:{enable_itn:true,language}});
        const data=JSON.parse(await http.send('POST',base+'/compatible-mode/v1/chat/completions',{...auth,'Content-Type':'application/json'},body));
        check();return data.choices[0].message.content.trim();
      }
      const rows=await this.pending(),oss=account.oss;
      if(rows.length>=100)throw Error('speech cleanup limit');
      const row={account:await this.identity(oss),name:this.uuid()+'.wav'};
      const request=await this.sign(oss,row.name,'PUT');check();
      try{await this.journal.write(JSON.stringify([...rows,row]));}
      catch(_){throw Error('speech cleanup');}
      let uploaded=false;
      try{
        check();await http.send('PUT',request.url,request.headers,wav);uploaded=true;check();
        const source=await this.sign(oss,row.name,'GET');check();
        const body=JSON.stringify({model:account.qwenAsr?.fileModel.trim()||fileModel,input:{file_url:source.url},parameters:{channel_id:[0],enable_itn:true,language}});
        const data=JSON.parse(await http.send('POST',base+'/api/v1/services/audio/asr/transcription',
          {...auth,'Content-Type':'application/json','X-DashScope-Async':'enable'},body));
        const task=data.output?.task_id;
        if(typeof task!=='string'||!taskPattern.test(task))throw Error('speech task');
        while(true){
          check();await http.pause();check();
          const status=JSON.parse(await http.send('GET',base+'/api/v1/tasks/'+task,auth)).output;
          check();if(status.task_status==='PENDING'||status.task_status==='RUNNING')continue;
          const url=status.result?.transcription_url;
          if(status.task_status!=='SUCCEEDED'||typeof url!=='string'||!/^https:\/\/[a-z0-9.-]+\.aliyuncs\.com\/[^\\\s]+$/i.test(url))throw Error('speech result');
          const result=JSON.parse(await http.send('GET',url,{}));
          if(!Array.isArray(result.transcripts)||result.transcripts.some((part:{text:string})=>typeof part?.text!=='string'))throw Error('speech result');
          check();return result.transcripts.map((part:{text:string})=>part.text).join('\n').trim();
        }
      }finally{await this.cleanup(http,oss,row,uploaded).catch(()=>{});}
    }finally{wav.fill(0);this.working=false;}
  }
}
