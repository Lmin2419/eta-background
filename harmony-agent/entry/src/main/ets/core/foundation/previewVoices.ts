// Localized use of the preview stack. No production network or key store.
import { VoiceRequest,VoiceResponse } from '../speech/accountVoices';

export async function previewAccountVoices(request:VoiceRequest,onCancel:(stop:()=>void)=>void):Promise<VoiceResponse>{
  let stopped=false;
  onCancel(()=>{stopped=true;});
  await new Promise<void>(resolve=>setTimeout(resolve,400));
  if(stopped)throw Error('cancelled');
  const respond=(value:object):VoiceResponse=>({status:200,body:JSON.stringify(value)});
  if(request.url.includes('empty.example'))return respond({voices:[]});
  if(request.url.includes('denied.example'))return {status:403,body:''};
  if(request.post)return respond({voice_cloning:[{voice_id:'mini-sun',voice_name:'Sunny'}],system_voice:[{voice_id:'mini-lake'}]});
  if(request.url.includes('pageToken='))return respond({voices:[{voiceId:'voice-mist',display_name:'Mist',voice_type:'DESIGN',languageCode:'en-US'}]});
  return respond({voices:[{name:'voices/Kore',displayName:'Kore',type:'SYSTEM',language_code:'en-US'},
    {id:'voice-river',display_name:'River',type:'CLONED',description:['Soft','Low'],language_code:'zh-CN'}],next_page_token:'more'});
}
