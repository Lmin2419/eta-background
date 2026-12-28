// 原生验收专用（只进一次性目录里的安装包）：走产品真的 HTTP，只在空白安装时放一个指向本机假服务的示例模型。
import { HarmonyHttpTransport } from './ModelHttp';
import { HttpTransport } from '../core/model';
import { ModelProfile, ProfileRepository } from '../core/profiles';
import { ConversationRepository } from '../core/conversations';
import { ShellState } from '../core/foundation/controller';
import { NativeBridge } from './NativeBridge';
export function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}
export async function prepareProductChat(profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{
  if(!NativeBridge.seed||profiles.document.profiles.some(p=>!p.isBuiltIn))return;
  // 预览里它的编号就叫 preview，场景按这个编号找，两边保持一致。
  const sample:ModelProfile={id:'',name:'示例模型服务',baseUrl:'http://10.0.2.2:18080/v1',model:'示例模型',models:['示例模型','示例推理模型'],
    protocol:'chat_completions',streaming:true,screenshots:false,allowInsecureHttp:true};
  if(NativeBridge.reasoningModel){
    sample.metadata=[{id:sample.model,name:sample.model,source:'custom',reasoning:true,
      reasoningCapabilities:{supportedEfforts:['low','medium','high'],canDisable:true}}];
  }
  const saved=await profiles.save(sample,'',false);
  saved.id='preview';
  await profiles.reorder(['preview',...profiles.document.profiles.filter(p=>p.id!=='preview').map(p=>p.id)]);await profiles.select('preview');
}
export type ProductChatStage='LOAD_START'|'DIAGNOSTICS_READY'|'PREFERENCES_READY'|'PROFILES_READY'|'CATALOG_READY'|'CONVERSATIONS_READY'|'FIXTURE_PREPARED'|'DRAFTS_READY'|'LEDGER_READY'|'LOAD_OK'|'LOAD_FAILED';
export function recordProductChatStage(_stage:ProductChatStage):void{}
export function productChatModelId(_state:ShellState):string{return 'eta-model-switch';}
export function productChatFixtureBadge(_state:ShellState):string{return '';}
export function productChatProcessWitness(_state:ShellState):string{return '';}
