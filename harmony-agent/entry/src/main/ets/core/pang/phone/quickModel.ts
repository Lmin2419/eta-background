// 看屏幕用的小请求。Ported from agent/operate/ScreenOperator.kt（QuickScreenModel）@ bc97071。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {HttpTransport,OpenAIClient} from '../../model';
import type {ModelProfile} from '../../profiles';
import type {ModelMetadata} from '../../modelMetadata';
import type {ReasoningEffort} from '../../eta/protocol/providerTypes';
import type {RuntimePreferences} from '../../eta/runtimePreferences';
import {modelRoute} from '../../eta/catalogRouting';
import {foundationReasoningChoices,foundationReasoningConfig} from '../../eta/foundationReasoningConfig';
import {ContentPart,RunControl} from '../../types';
import type {QuickModel} from './phoneWork';

const TIMEOUT_MS=25_000,PLAIN_TOKENS=900,THINKING_TOKENS=4096,QUICK_ORDER:ReasoningEffort[]=['off','minimal','low'];
export interface QuickPorts {runId:string;profile:ModelProfile;model:string;preferences:RuntimePreferences;apiKey:string;transport:()=>HttpTransport;interrupted:()=>boolean;timeoutMs?:number}
const QUICK_NAMES=['flash','mini','lite','haiku','turbo','fast','nano'];
const pictured=(row:ModelMetadata):boolean=>row.vision===true||row.attachment===true||row.inputModalities?.some(item=>item.toLowerCase()==='image')===true;
/** 目录或服务商明说只认文字的才算；手动添加、没写明的照样放行图片。 */
const textOnly=(row:ModelMetadata|undefined):boolean=>!!row&&(row.vision===false||row.attachment===false||row.source==='catalog'&&!pictured(row));
export function seesPictures(profile:ModelProfile,model:string):boolean{return !textOnly(profile.metadata?.find(item=>item.id===model));}
/** 主会话的模型只认文字时借一个看截图：只在同一个服务商里找，截图不发给用户这次没选的服务商。名字像快的那档优先。 */
export function borrowViewer(own:ModelProfile,current:string):string|undefined{
  if(own.isEnabled===false)return undefined;
  const rows=(own.metadata||[]).filter(item=>item.enabled!==false&&item.id!==current&&pictured(item)&&!textOnly(item)&&(!item.outputModalities?.length||item.outputModalities.includes('text')));
  return (rows.find(item=>QUICK_NAMES.some(name=>item.id.toLowerCase().includes(name)))||rows[0])?.id;
}
/** 主会话的模型和服务商，两条消息、不带工具，思考能关就关、不能关用最低档。只有带截图的那几步用借来的模型。 */
export function quickModel(ports:QuickPorts):QuickModel{
  const own=seesPictures(ports.profile,ports.model),viewer=own?undefined:borrowViewer(ports.profile,ports.model);
  const settings=(model:string)=>{
    const {profile,apiKey}=ports,choices=foundationReasoningChoices(profile,model),effort=QUICK_ORDER.find(item=>choices.includes(item)),route=modelRoute(profile,model),limit=effort==='off'?PLAIN_TOKENS:THINKING_TOKENS;
    return {...route,...foundationReasoningConfig(profile,model,ports.preferences,effort),model,apiKey,streaming:false,screenshots:false,systemPrompt:'',
      maxOutputTokens:route.maxOutputTokens?Math.min(route.maxOutputTokens,limit):limit};
  };
  return {runId:ports.runId,ownEyes:own,sees:own||!!viewer,interrupted:ports.interrupted,
    ask:async(system,user,images,control)=>{
      const config=settings(images.length&&viewer||ports.model);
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
