// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/RemoteModelReconciliation.kt
// and RemoteModelCatalog.kt, ModelRepository.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelDraft } from '../../modelForm';
import type { ModelList } from '../../model';
import type { ModelMetadata } from '../../modelMetadata';
import type { ModelProfile } from '../../profiles';
import { enrichOfficialModels } from '../../eta/officialModelCatalog';

function key(id:string):string{return id.trim().toLowerCase();}

/** Pending candidates live only as long as the open sheet. Never mix them into a configuration draft. */
export class RemoteModelCatalog {
  private byKey=new Map<string,ModelMetadata>();
  readonly candidates:string[]=[];
  constructor(draft:ModelDraft,result:ModelList,readonly saved:ModelProfile|undefined,private partial=result.partial){
    const known=new Set(draft.models.map(key));
    const metadata=new Map(enrichOfficialModels(draft,result.metadata||[]).map(m=>[m.id,m]));
    for(const raw of result.ids){
      const id=raw.trim(),k=key(id);
      if(!id||this.byKey.has(k))continue;
      const source=metadata.get(raw);
      const row:ModelMetadata={...source,id,name:source?.name.trim()||id,source:'provider'};
      this.byKey.set(k,row);
      if(!known.has(k))this.candidates.push(id);
    }
  }
  name(id:string):string{return this.byKey.get(key(id))?.name||id;}

  matches(draft:ModelDraft,savedKey:string):boolean{
    const saved=this.saved;
    if(!saved||savedKey!==draft.apiKey||saved.anthropicVersion!==draft.anthropicVersion||
      (saved.isEnabled!==false)!==(draft.isEnabled!==false))return false;
    const headers=draft.extraHeaders||{},stored=saved.extraHeaders||{};
    return Object.keys(headers).length===Object.keys(stored).length&&Object.keys(headers).every(k=>headers[k]===stored[k]);
  }

  reconcile(draft:ModelDraft,selected:string[]):ModelDraft {
    if(!this.byKey.size)return draft;
    const adopted=new Set(selected.map(key)),known=new Map((draft.metadata||[]).map(m=>[m.id,m]));
    const kept=new Set<string>(),metadata:ModelMetadata[]=[],remap=new Map<string,string>();
    for(const id of draft.models){
      const fresh=this.byKey.get(key(id)),old=known.get(id);
      if(!fresh){
        // Absence on a partial page says nothing about whether a model still exists.
        if(old?.source==='provider'&&!this.partial)continue;
        kept.add(id);remap.set(id,id);if(old)metadata.push(old);
        continue;
      }
      const stored:ModelMetadata={...old,...fresh,source:old?.source==='custom'?'custom':'provider',
        name:old?.source==='custom'?old.name:fresh.name,
        contextWindowOverride:old?.contextWindowOverride??fresh.contextWindow,
        catalogContextWindow:fresh.contextWindow??fresh.catalogContextWindow??old?.catalogContextWindow,
        contextWindow:old?.contextWindowOverride??fresh.contextWindow??old?.contextWindow,
        vision:fresh.vision??old?.vision,maxOutputTokens:fresh.maxOutputTokens??old?.maxOutputTokens,
        reasoningField:fresh.reasoningField??old?.reasoningField,reasoning:fresh.reasoning??old?.reasoning,
        reasoningCapabilities:fresh.reasoningCapabilities??old?.reasoningCapabilities};
      remap.set(id,fresh.id);
      if(!kept.has(fresh.id)){kept.add(fresh.id);metadata.push(stored);}
    }
    for(const [k,row]of this.byKey){
      if(!adopted.has(k)||kept.has(row.id))continue;
      kept.add(row.id);
      metadata.push({...row,contextWindowOverride:row.contextWindow,catalogContextWindow:row.contextWindow??row.catalogContextWindow});
    }
    const models=Array.from(kept);
    const modelBodies=draft.modelBodies?.filter(row=>remap.has(row.id)).map(row=>({...row,id:remap.get(row.id)!}));
    const disabled=new Set(metadata.filter(m=>m.enabled===false).map(m=>m.id));
    const model=remap.get(draft.model)||models.find(id=>!disabled.has(id))||models[0]||'';
    return {...draft,models,metadata,model,modelBodies};
  }
}
