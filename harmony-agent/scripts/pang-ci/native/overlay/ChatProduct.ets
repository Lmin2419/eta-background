// 原生验收专用（只进一次性目录里的安装包）：走产品真的 HTTP，只在空白安装时放一个指向本机假服务的示例模型。
import { util } from '@kit.ArkTS';
import { HarmonyHttpTransport } from './ModelHttp';
import { HttpTransport } from '../core/model';
import { ModelProfile, ProfileRepository } from '../core/profiles';
import { ConversationRepository } from '../core/conversations';
import { ShellState } from '../core/foundation/controller';
import { NativeBridge } from './NativeBridge';
export function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}
export async function prepareProductChat(profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{
  if(!NativeBridge.seed||profiles.document.profiles.some(p=>!p.isBuiltIn))return;
  await NativeBridge.prepareDocument();
  // 预览里它的编号就叫 preview，场景按这个编号找，两边保持一致。
  const sample:ModelProfile={id:'',name:'示例模型服务',baseUrl:'http://10.0.2.2:18080/v1',model:'示例模型',models:['示例模型','示例推理模型'],
    protocol:'chat_completions',streaming:true,screenshots:false,allowInsecureHttp:true};
  if(NativeBridge.settingsModels){
    // Match the eight-plus-one picker fixture, keeping the normal local service selected.
    sample.models=['示例模型','示例推理模型','fixture-a','fixture-b','fixture-c','fixture-d','fixture-e','fixture-f'];
    const second:ModelProfile={id:'',name:'Second provider',baseUrl:'https://second.example.invalid/v1',
      model:'fixture-extra',models:['fixture-extra'],protocol:'chat_completions',streaming:true,screenshots:false,allowInsecureHttp:false};
    const savedSecond=await profiles.save(second,'',false);
    savedSecond.id='model41-second';
  }
  if(NativeBridge.regenerateModels)sample.models=['示例模型','示例推理模型','fixture-a','fixture-b','fixture-c','fixture-d','fixture-e','fixture-f','fixture-extra'];
  if(NativeBridge.reasoningModel){
    sample.metadata=[{id:sample.model,name:sample.model,source:'custom',reasoning:true,
      reasoningCapabilities:{supportedEfforts:['low','medium','high'],canDisable:true}}];
  }
  if(NativeBridge.syntheticProfiles){
    sample.baseUrl='https://preview.invalid/v1';sample.allowInsecureHttp=false;
    const overflow:ModelProfile={id:'',name:'超长测试服务',baseUrl:'https://overflow.invalid/v1',model:sample.model,models:sample.models,
      protocol:sample.protocol,streaming:true,screenshots:false,allowInsecureHttp:false,metadata:sample.metadata};
    const transient=await profiles.save(overflow,'',false);
    transient.id='oversize';
    profiles.rememberSessionKey(transient.id,transient.baseUrl,util.generateRandomUUID().repeat(29));
  }
  const saved=await profiles.save(sample,'',false);
  saved.id='preview';
  if(NativeBridge.syntheticProfiles)profiles.rememberSessionKey(saved.id,saved.baseUrl,util.generateRandomUUID());
  const first=NativeBridge.syntheticProfiles?['preview','oversize']:['preview'];
  await profiles.reorder([...first,...profiles.document.profiles.filter(p=>!first.includes(p.id)).map(p=>p.id)]);await profiles.select('preview');
}
export type ProductChatStage='LOAD_START'|'DIAGNOSTICS_READY'|'PREFERENCES_READY'|'PROFILES_READY'|'CATALOG_READY'|'CONVERSATIONS_READY'|'FIXTURE_PREPARED'|'DRAFTS_READY'|'LEDGER_READY'|'LOAD_OK'|'LOAD_FAILED';
export function recordProductChatStage(_stage:ProductChatStage):void{}
export function productProvidesModel(state:ShellState):boolean{
  if(!NativeBridge.seed||!state.ready||state.busy||state.selectedProviderId!=='preview')return false;
  return state.providers.some((profile:ModelProfile)=>profile.id==='preview'&&profile.name==='示例模型服务'&&
    profile.isEnabled!==false&&profile.model==='示例模型'&&profile.models?.includes(profile.model)===true);
}
export function productChatModelId(_state:ShellState):string{return 'eta-model-switch';}
export function productChatFixtureBadge(_state:ShellState):string{return '';}
export function productChatProcessWitness(_state:ShellState):string{return '';}
