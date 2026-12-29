// Android BoundSpeechScreenTest.kt @ bc970716. In-memory screenshot fixture only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { FoundationController } from '../foundation/controller';

export async function seedSpeechExample(controller:FoundationController):Promise<void>{
  await controller.initialize();
  const profiles=controller.ports.profiles;
  const model=await profiles.save({id:'',name:'我的语音服务',baseUrl:'https://voice.example/v1',
    model:'whisper-1',models:['whisper-1','tts-1'],protocol:'chat_completions',
    metadata:[{id:'whisper-1',name:'语音转写',source:'custom'},{id:'tts-1',name:'朗读',source:'custom'}],
    screenshots:false,allowInsecureHttp:false},'test-fixture',false);
  await controller.ports.cloudSpeech?.save({asrBinding:{providerId:model.id,modelId:'whisper-1'},
    ttsBinding:{providerId:model.id,modelId:'tts-1'}});
  await controller.saveVoiceSettings({engine:'bound',recognition:true,tts:'bound',synthesis:true});
}
