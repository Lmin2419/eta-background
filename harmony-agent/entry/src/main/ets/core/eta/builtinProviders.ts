// Ported from app/src/main/kotlin/io/github/mangi/eta/data/provider/BuiltinProviders.kt,
// data/repository/ProviderRepository.kt @ 3b1794d. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelProfile, ProfileDocument } from '../profiles';
import { officialModels, officialModelsAddedSince, catalogSource, OFFICIAL_CATALOG_REVISION, PANG_CATALOG_REVISION } from './officialModelCatalog';
export const DEFAULT_ETA_SYSTEM_PROMPT = '你是随身助手，运行在 HarmonyOS 设备上的 AI 助手。你可以回答问题、与用户交流，也可以通过当前可用的工具了解设备情况并执行操作。回答使用用户的语言，简洁、直接、自然。';
export const BUILTIN_PROVIDERS: ModelProfile[] = [
  ['builtin-openai','OpenAI','https://api.openai.com/v1','responses'],
  ['builtin-anthropic','Anthropic','https://api.anthropic.com','anthropic'],
  ['builtin-dashscope','阿里百炼','https://dashscope.aliyuncs.com/compatible-mode/v1','chat_completions'],
  ['builtin-deepseek','DeepSeek','https://api.deepseek.com','chat_completions'],
  ['builtin-kimi','Kimi','https://api.moonshot.cn/v1','chat_completions'],
  ['builtin-mimo','MiMo','https://api.xiaomimimo.com/v1','chat_completions'],
  ['builtin-minimax','MiniMax','https://api.minimaxi.com/v1','chat_completions'],
  ['builtin-stepfun','StepFun','https://api.stepfun.com/v1','chat_completions'],
  ['builtin-siliconflow','硅基流动','https://api.siliconflow.cn/v1','chat_completions'],
  ['builtin-openrouter','OpenRouter','https://openrouter.ai/api/v1','chat_completions'],
  ['builtin-xai','xAI','https://api.x.ai/v1','chat_completions'],
  ['builtin-gemini','Gemini','https://generativelanguage.googleapis.com/v1beta','gemini']
].map(([id,name,baseUrl,protocol])=>({id,name,baseUrl,protocol:protocol as ModelProfile['protocol'],model:'',models:[],metadata:[],screenshots:true,
  allowInsecureHttp:false,streaming:true,isEnabled:true,isBuiltIn:true,systemPrompt:DEFAULT_ETA_SYSTEM_PROMPT}));
// PANG defaults from BuiltinProviders.kt @ bc970716. Existing endpoints are never
// migrated automatically, so a saved key remains bound to its original address.
export const PANG_BUILTIN_PROVIDERS:ModelProfile[]=[
  ['openai'],['anthropic'],['gemini'],['xai','responses'],
  ['deepseek','anthropic','https://api.deepseek.com/anthropic'],['dashscope'],
  ['volcengine','responses','https://ark.cn-beijing.volces.com/api/v3','火山方舟'],
  ['zhipu','responses','https://open.bigmodel.cn/api/v1','智谱 AI'],
  ['hunyuan','responses','https://tokenhub.tencentmaas.com/v1','腾讯混元'],
  ['kimi','anthropic','https://api.moonshot.cn/anthropic'],
  ['minimax','anthropic','https://api.minimaxi.com/anthropic'],
  ['mimo'],['stepfun'],['openrouter'],['siliconflow']
].map(([source,protocol,url,name])=>{
  const id='builtin-'+source,old=BUILTIN_PROVIDERS.find(p=>p.id===id);
  return {...(old||BUILTIN_PROVIDERS[0]),id,protocol:protocol as ModelProfile['protocol']||old?.protocol,
    name:name||old!.name,baseUrl:url||old!.baseUrl};
});
export function builtinPresets(revision=OFFICIAL_CATALOG_REVISION):ModelProfile[]{
  return revision>=PANG_CATALOG_REVISION?PANG_BUILTIN_PROVIDERS:BUILTIN_PROVIDERS;
}
export function seedOfficialModels(p: ModelProfile,target=OFFICIAL_CATALOG_REVISION): ModelProfile {
  if(p.models?.length)return p;const metadata=officialModels(p,target);return {...p,metadata,models:metadata.map(m=>m.id),model:metadata[0]?.id||''};
}
export function mergeBuiltinProviders(document: ProfileDocument,target=OFFICIAL_CATALOG_REVISION): ProfileDocument {
  const revision=document.officialCatalogRevision||0;target=Math.max(target,revision);
  const defaults=builtinPresets(target);
  const profiles=document.profiles.map(p=>{
    if(revision>=target)return p;
    const meta=(p.metadata||[]).filter(m=>(p.models||[]).includes(m.id)),source=catalogSource(p);
    let models=meta.slice(),ids=(p.models||[]).slice();
    if(source==='openai'&&revision<2){
      const current=officialModels(p); const remove=meta.filter(m=>m.source==='catalog'&&!current.some(c=>c.id.toLowerCase()===m.id.toLowerCase())).map(m=>m.id);
      ids=ids.filter(id=>!remove.includes(id));models=models.filter(m=>!remove.includes(m.id));
      // A remote catalog or an intentionally cleared connection must stay untouched.
      if(meta.some(m=>m.source==='catalog')&&!meta.some(m=>m.source==='provider')){
        for(const m of officialModelsAddedSince(p,revision,target))if(!ids.some(id=>id.toLowerCase()===m.id.toLowerCase())){ids.push(m.id);models.push(m);}
      }
    }else if(p.isBuiltIn&&defaults.some(b=>b.id===p.id)){
      for(const m of officialModelsAddedSince(p,revision,target))if(!ids.some(id=>id.toLowerCase()===m.id.toLowerCase())){ids.push(m.id);models.push(m);}
    }
    if(source==='openai'&&revision<3){
      const presets=officialModels(p);models=models.map(m=>m.contextWindow!==undefined||m.source==='custom'?m:{...m,contextWindow:m.catalogContextWindow??(m.source==='catalog'?presets.find(o=>o.id.toLowerCase()===m.id.toLowerCase())?.catalogContextWindow:undefined)});
    }
    // Harmony had no earlier catalog capability serialization: no legacy Kotlin JSON to replace.
    return {...p,models:ids,metadata:models,model:ids.includes(p.model)?p.model:ids[0]||''};
  });
  for(const preset of defaults)if(!profiles.some(p=>p.id===preset.id))profiles.push(seedOfficialModels(preset,target));
  return {...document,profiles,selectedId:document.selectedId||profiles.find(p=>p.isEnabled!==false)?.id||'',officialCatalogRevision:target};
}
