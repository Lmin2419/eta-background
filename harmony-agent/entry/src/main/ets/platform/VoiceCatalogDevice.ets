// SpeechAccountVoices.kt service requests for HarmonyOS API 23 and above.
import { http } from '@kit.NetworkKit';
import { deviceInfo } from '@kit.BasicServicesKit';
import { VoiceRequest, VoiceResponse } from '../core/speech/accountVoices';

export async function loadAccountVoices(input:VoiceRequest,onCancel:(stop:()=>void)=>void):Promise<VoiceResponse>{
  if(deviceInfo.sdkApiVersion<23)throw Error('unsupported');
  const request=http.createHttp();
  let closed=false;
  const close=():void=>{
    if(closed)return;
    closed=true;
    try{request.destroy();}catch(_){}
  };
  onCancel(close);
  try{
    const options:http.HttpRequestOptions={method:input.post?http.RequestMethod.POST:http.RequestMethod.GET,
      header:input.headers,maxRedirects:0,usingCache:false,connectTimeout:20000,readTimeout:20000,expectDataType:http.HttpDataType.STRING};
    if(input.post)options.extraData=input.post;
    const response=await request.request(input.url,options);
    const result:VoiceResponse={status:response.responseCode,body:typeof response.result==='string'?response.result:''};
    return result;
  }catch(_){throw Error('network');}
  finally{close();}
}
