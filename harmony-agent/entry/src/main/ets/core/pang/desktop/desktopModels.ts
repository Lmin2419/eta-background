// Ported from Android DesktopBridgeProtocol.kt and DesktopChatProjector.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskFrame, list, object, str } from './desktopControls';

export interface DeskModelSelection {provider:string;model:string;reasoningEffort?:string}
export interface DeskModel {id:string;name:string;efforts:string[];defaultEffort:string}
export interface DeskProvider {id:string;name:string;models:DeskModel[]}
export interface DeskCatalog {checked?:boolean;fallback:DeskModelSelection|null;groups:DeskProvider[]}
export interface DeskModelState {
  catalog:DeskCatalog;
  model:DeskModelSelection|null;
}
export interface DeskEfforts {items:string[];current:string}
const levels=['off','default','minimal','low','medium','high','xhigh','max'];

export function modelSelection(value:unknown):DeskModelSelection|null{
  const row=object(value),provider=str(row.provider),model=str(row.model);
  if(!provider||!model)return null;
  const reasoningEffort=str(row.reasoningEffort);
  return reasoningEffort?{provider,model,reasoningEffort}:{provider,model};
}
export function readCatalog(data:DeskFrame={}):DeskCatalog{
  const groups:DeskProvider[]=[];
  for(const group of list(data.groups)){
    const provider=str(group.id);
    if(!provider)continue;
    const models:DeskModel[]=[];
    for(const option of list(group.models)){
      const id=str(option.id);
      if(!id)continue;
      const reasoning=object(option.reasoning);
      const efforts=list(reasoning.efforts).map(level=>str(level.id)).filter(id=>levels.includes(id));
      models.push({id,name:str(option.name)||id,efforts,defaultEffort:str(reasoning.defaultEffort)});
    }
    if(models.length)groups.push({id:provider,name:str(group.name)||provider,models});
  }
  return {checked:Array.isArray(data.groups),fallback:modelSelection(data.default),groups};
}
export function findModel(catalog:DeskCatalog,selection:DeskModelSelection):DeskModel|undefined{
  return catalog.groups.find(group=>group.id===selection.provider)?.models.find(item=>item.id===selection.model);
}
export function selectableModel(state:DeskModelState):DeskModelSelection|null{
  const current=state.model||state.catalog.fallback;
  return current&&findModel(state.catalog,current)?current:null;
}
export function modelCaption(state:DeskModelState):string{
  const selection=state.model||state.catalog.fallback;
  return selection?findModel(state.catalog,selection)?.name||selection.model:'';
}
export function modelEfforts(state:DeskModelState):DeskEfforts{
  const selection=state.model||state.catalog.fallback;
  const model=selection?findModel(state.catalog,selection):undefined;
  const items=model?.efforts||[];
  const preferred=selection?.reasoningEffort||model?.defaultEffort||'';
  return {items,current:items.includes(preferred)?preferred:items[0]||'default'};
}
export function validModelChoice(state:DeskModelState,choice:DeskModelSelection):boolean{
  const item=findModel(state.catalog,choice);
  if(!item)return false;
  if(choice.reasoningEffort===undefined)return true;
  // An effort drag started for one model must never switch a later model back.
  const active=state.model||state.catalog.fallback;
  return active?.provider===choice.provider&&active.model===choice.model&&item.efforts.includes(choice.reasoningEffort);
}

// The bridge publishes provider ids, not Android ProviderSourceTypes.
export function desktopProviderSource(provider:string):string{
  const id=provider.toLowerCase();
  if(id.includes('deepseek'))return 'deepseek';
  if(id.includes('anthropic')||id.includes('claude'))return 'anthropic';
  if(id.includes('gemini')||id.includes('google'))return 'gemini';
  if(id.includes('openai')||id.includes('codex'))return 'openai';
  if(id.includes('moonshot')||id.includes('kimi'))return 'moonshot';
  if(id.includes('volcengine')||id.includes('doubao')||id==='ark')return 'volcengine';
  if(id.includes('zhipu')||id.includes('bigmodel')||id.includes('glm')||id==='zai')return 'zhipu';
  if(id.includes('hunyuan')||id.includes('tencent'))return 'hunyuan';
  if(id.includes('openrouter'))return 'openrouter';
  return 'custom';
}
