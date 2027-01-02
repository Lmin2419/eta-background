// Android SystemSpeechProbe.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { operationCancelled } from '../operationCancellation';
import { RunControl } from '../types';
import type { VoiceDevice } from './voiceSession';

export type ProbeOutcome='none'|'ready'|'refused'|'denied'|'network'|'busy'|'language'|'audio'|'silent'|'failed';
export interface ProbeResult { outcome:ProbeOutcome;code?:number }

/** The public emulator has no device engine. On device, wait for both engine
 * readiness and a successful audio-capture start. Ignore all recognized text.
 * The Android five-second deadline starts after the permission prompt. */
export function probeSpeech(device:VoiceDevice|undefined,control:RunControl,progress:()=>void):Promise<ProbeResult|undefined>{
  if(!device?.available)return Promise.resolve({outcome:'none'});
  return new Promise(resolve=>{
    let timer:ReturnType<typeof setTimeout>|undefined;
    let finished=false,engine=false,capturer=false,detach:()=>void=()=>{};
    const complete=(report?:ProbeResult)=>{
      if(finished)return;
      finished=true;
      clearTimeout(timer);detach();
      try{device.cancel();}finally{resolve(report);}
    };
    const deadline=()=>{
      if(finished||timer!==undefined)return;
      timer=setTimeout(()=>complete({outcome:'silent'}),5000);
      progress();
    };
    detach=control.onStop(()=>complete());
    if(finished)return;
    void device.start(()=>{},(_text,event,reason)=>{
      if(finished)return;
      if(event==='permissionGranted'){deadline();return;}
      if(event==='permissionDenied'){complete({outcome:'denied'});return;}
      if(event==='audioUnavailable'){complete({outcome:'audio'});return;}
      if(event==='failed'){
        // Only the numeric code emitted by the adapter may leave this function.
        const code=typeof reason==='number'&&Number.isInteger(reason)?reason:undefined;
        complete(code===201?{outcome:'refused'}:{outcome:'failed',code});
        return;
      }
      if(event==='started'||event==='completed'){
        engine=true;
        if(capturer)complete({outcome:'ready'});
      }
    },'system').then(()=>{
      if(finished)return;
      capturer=true;
      if(engine)complete({outcome:'ready'});else deadline();
    }).catch(error=>{
      if(finished)return;
      if(operationCancelled(error)){complete();return;}
      const code=typeof error?.code==='number'&&Number.isInteger(error.code)?error.code:undefined;
      const message=typeof error?.message==='string'?error.message:'';
      if(code===201)complete({outcome:'refused'});
      else if(/language (?:is )?not supported|unsupported language|language pack/i.test(message))complete({outcome:'language'});
      else if(/network (?:is )?unavailable|connection failed/i.test(message))complete({outcome:'network'});
      else if(/device busy|microphone (?:is )?in use/i.test(message))complete({outcome:'busy'});
      else complete({outcome:'failed',code});
    });
  });
}
