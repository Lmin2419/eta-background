// 看屏幕用的小请求。Ported from agent/operate/ScreenOperator.kt（QuickScreenModel）@ bc97071。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {HttpTransport,OpenAIClient} from '../../model';
import type {ModelProfile,ProfileRepository} from '../../profiles';
import type {ReasoningEffort} from '../../eta/protocol/providerTypes';
import type {RuntimePreferences} from '../../eta/runtimePreferences';
import {modelRoute} from '../../eta/catalogRouting';
import {foundationReasoningChoices,foundationReasoningConfig} from '../../eta/foundationReasoningConfig';
import {ContentPart,RunControl} from '../../types';
import type {QuickModel} from './phoneWork';

const TIMEOUT_MS=25_000,PLAIN_TOKENS=900,THINKING_TOKENS=4096,QUICK_ORDER:ReasoningEffort[]=['off','minimal','low'];
export interface QuickPorts {runId:string;profiles:ProfileRepository;profile:ModelProfile;model:string;preferences:RuntimePreferences;apiKey:string;transport:()=>HttpTransport;interrupted:()=>boolean;timeoutMs?:number}
/** 看得了截图：目录或用户写明的才算，不知道的不猜。 */
export function seesPictures(profile:ModelProfile,model:string):boolean{
  const row=profile.metadata?.find(item=>item.id===model);
  return row?.vision===true||row?.vision===undefined&&row?.inputModalities?.includes('image')===true;
}
/** 主会话的模型看不了图时借一个：先同一个服务商，再别的；没有就没有。 */
export function borrowViewer(profiles:readonly ModelProfile[],own:ModelProfile):{profile:ModelProfile;model:string}|undefined{
  for(const profile of [own,...profiles.filter(item=>item.id!==own.id)]){
    if(profile.isEnabled===false)continue;
    const row=profile.metadata?.find(item=>item.enabled!==false&&seesPictures(profile,item.id)&&(!item.outputModalities?.length||item.outputModalities.includes('text')));
    if(row)return {profile,model:row.id};
  }
  return undefined;
}
/** 主会话的模型和服务商，两条消息、不带工具，思考能关就关、不能关用最低档。只有带截图的那几步用借来的模型。 */
export function quickModel(ports:QuickPorts):QuickModel{
  const own=seesPictures(ports.profile,ports.model),viewer=own?undefined:borrowViewer(ports.profiles.document.profiles,ports.profile);
  const settings=(profile:ModelProfile,model:string,apiKey:string)=>{
    const choices=foundationReasoningChoices(profile,model),effort=QUICK_ORDER.find(item=>choices.includes(item)),route=modelRoute(profile,model),limit=effort==='off'?PLAIN_TOKENS:THINKING_TOKENS;
    return {...route,...foundationReasoningConfig(profile,model,ports.preferences,effort),model,apiKey,streaming:false,screenshots:false,systemPrompt:'',
      maxOutputTokens:route.maxOutputTokens?Math.min(route.maxOutputTokens,limit):limit};
  };
  return {runId:ports.runId,ownEyes:own,sees:own||!!viewer,interrupted:ports.interrupted,
    ask:async(system,user,images,control)=>{
      const borrowed=images.length?viewer:undefined;
      const config=borrowed?settings(borrowed.profile,borrowed.model,await ports.profiles.key(borrowed.profile)):settings(ports.profile,ports.model,ports.apiKey);
      control.check();
      const client=new OpenAIClient({...config,systemPrompt:system},ports.transport(),[]),child=new RunControl(),detach=control.onStop(()=>{child.stop();client.cancel();});
      let late=false;const timer=setTimeout(()=>{late=true;child.stop();client.cancel();},ports.timeoutMs??TIMEOUT_MS);
      const content:string|ContentPart[]=images.length?[{type:'text',text:user},...images.map(url=>({type:'image_url',image_url:{url}}))]:user;
      try{
        const reply=await client.complete([{role:'user',content}],child);
        return typeof reply.message.content==='string'?reply.message.content:'';
      }catch(error){
        control.check();
        if(late)throw Error(`等了 ${Math.round((ports.timeoutMs??TIMEOUT_MS)/1000)} 秒没有回复`);
        throw error;
      }finally{clearTimeout(timer);detach();}
    }};
}
