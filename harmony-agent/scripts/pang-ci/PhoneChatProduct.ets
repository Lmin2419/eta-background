// 只进「试一试」那条检查的一次性安装包：走产品真的 HTTP，空白安装时放一个指向本机假服务的示例模型，好让它真的操作一次模拟器。
import { HarmonyHttpTransport } from './ModelHttp';
import { HttpTransport } from '../core/model';
import { ModelProfile, ProfileRepository } from '../core/profiles';
import { ConversationRepository } from '../core/conversations';
import { ShellState } from '../core/foundation/controller';
export function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}
export async function prepareProductChat(profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{
  if(profiles.document.profiles.some((p:ModelProfile)=>!p.isBuiltIn))return;
  const sample:ModelProfile={id:'',name:'示例模型服务',baseUrl:'http://10.0.2.2:18081/v1',model:'phone-fixture',models:['phone-fixture'],
    protocol:'chat_completions',streaming:true,screenshots:false,allowInsecureHttp:true};
  const saved=await profiles.save(sample,'',false);
  await profiles.select(saved.id);
}
export type ProductChatStage='LOAD_START'|'DIAGNOSTICS_READY'|'PREFERENCES_READY'|'PROFILES_READY'|'CATALOG_READY'|'CONVERSATIONS_READY'|'FIXTURE_PREPARED'|'DRAFTS_READY'|'LEDGER_READY'|'LOAD_OK'|'LOAD_FAILED';
export function recordProductChatStage(_stage:ProductChatStage):void{}
export function productProvidesModel(_state:ShellState):boolean{return false;}
export function productChatModelId(_state:ShellState):string{return 'eta-model-switch';}
export function productChatFixtureBadge(_state:ShellState):string{return '';}
export function productChatProcessWitness(_state:ShellState):string{return '';}
