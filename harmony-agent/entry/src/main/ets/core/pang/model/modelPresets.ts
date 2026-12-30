// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/ModelPresetRepository.kt,
// ui/screens/settings/ModelPresetsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AgentModelPickerUiState, AgentModelOptionUi } from '../../eta/modelPicker';
import type { ModelProfile } from '../../profiles';
import { ReasoningEffort, REASONING_EFFORTS } from '../../eta/protocol/providerTypes';
import { foundationReasoningChoices } from '../../eta/foundationReasoningConfig';
import { renderKey } from '../../eta/renderKey';
export interface PresetTarget {
  profileId:string;
  modelId:string;
  /** Null means the existing inherited/default policy, not an invented supported effort. */
  effort:ReasoningEffort|null;
}
export interface ModelPreset extends PresetTarget {id:string;name:string}
export interface PresetDocument {version:1;presets:ModelPreset[]}
export interface PresetStorage {read():Promise<string>;write(value:string):Promise<void>}
const isRecord=(value:unknown):value is Record<string,unknown>=>value!==null&&typeof value==='object'&&!Array.isArray(value);
const exact=(value:Record<string,unknown>,keys:string[]):boolean=>Object.keys(value).length===keys.length&&keys.every(key=>Object.prototype.hasOwnProperty.call(value,key));
function validString(value:unknown):value is string{
  return typeof value==='string'&&value.trim().length>0&&!/[\u0000-\u001f\u007f]/.test(value);
}
export function validPresetName(name:unknown):name is string{return validString(name);}
function validId(id:unknown):id is string{return typeof id==='string'&&/^[A-Za-z0-9_-]{1,100}$/.test(id);}
function validTarget(t:PresetTarget):boolean{
  return validString(t.profileId)&&validString(t.modelId)&&(t.effort===null||REASONING_EFFORTS.includes(t.effort));
}
/** Preserve malformed old values; never silently replace them with an empty list. */
/** Compatibility reader for the original bounded interchange format only.
 * The on-device repository below accepts Android-sized lists. */
export function parseModelPresets(raw:string):PresetDocument{
  if(raw.length>256000)throw Error('model preset document too large');
  const doc=readStoredPresets(raw);
  if(doc.presets.length>128)throw Error('model preset document invalid');
  return doc;
}
function readStoredPresets(raw:string):PresetDocument{
  if(raw==='')return {version:1,presets:[]};
  let value:unknown;
  try{value=JSON.parse(raw);}catch(_){throw Error('model preset document invalid');}
  if(!isRecord(value)||!exact(value,['version','presets'])||value.version!==1||!Array.isArray(value.presets))throw Error('model preset document invalid');
  const presets:ModelPreset[]=[],ids=new Set<string>();
  for(const row of value.presets){
    if(!isRecord(row)||!exact(row,['id','name','profileId','modelId','effort'])||!validId(row.id)||ids.has(row.id)||
      !validPresetName(row.name)||!validString(row.profileId)||!validString(row.modelId)||
      (row.effort!==null&&(typeof row.effort!=='string'||!REASONING_EFFORTS.includes(row.effort as ReasoningEffort))))throw Error('model preset document invalid');
    presets.push({id:row.id,name:row.name,profileId:row.profileId,modelId:row.modelId,effort:row.effort as ReasoningEffort|null});
    ids.add(row.id);
  }
  return {version:1,presets};
}
function same(a:ModelPreset,b:ModelPreset):boolean{
  return a.id===b.id&&a.name===b.name&&a.profileId===b.profileId&&a.modelId===b.modelId&&a.effort===b.effort;
}
/** Exact locally visible available provider/model pair; no fallback based on label or model ID alone. */
export function availablePresetModel(profiles:readonly ModelProfile[],picker:AgentModelPickerUiState,t:PresetTarget):AgentModelOptionUi|null{
  if(!validTarget(t))return null;
  const candidates=picker.providerGroups.filter(group=>group.providerId===t.profileId).flatMap(group=>group.models.filter(model=>model.providerId===t.profileId&&model.modelId===t.modelId));
  const matchingProfiles=profiles.filter(p=>p.id===t.profileId);
  if(candidates.length!==1||matchingProfiles.length!==1)return null;
  const option=candidates[0],profile=matchingProfiles[0];
  if(!option||!profile||profile.isEnabled===false||profile.metadata?.find(model=>model.id===t.modelId)?.enabled===false)return null;
  if(t.effort!==null&&!foundationReasoningChoices(profile,t.modelId).includes(t.effort))return null;
  return option;
}
/** Recreate the captured visible group when its displayed row identities change.
 * Provider/model identity and raw configuration are deliberately not included. */
export function presetGroupRenderKey(rows:readonly ModelPreset[]):string{
  return renderKey('preset-group',rows.map(row=>[row.id,row.name,row.effort]));
}
/** One host-owned repository instance serializes all operations on the fixed document.
 * Only ID/name/provider/model/effort persist; credentials, addresses, messages and tools never enter it.
 */
export class ModelPresetRepository{
  private tail:Promise<void>=Promise.resolve();
  private populated=false;
  hasSaved():boolean{return this.populated;}
  constructor(private storage:PresetStorage,private newId:()=>string){}
  private serial<T>(fn:()=>Promise<T>):Promise<T>{
    const result=this.tail.then(fn);this.tail=result.then(()=>{},()=>{});return result;
  }
  async list():Promise<ModelPreset[]>{
    return this.serial(async()=>{
      // A rejected read says nothing about the last known document. Keep
      // the running-conversation entry available so the user can retry.
      const rows=readStoredPresets(await this.storage.read()).presets;
      this.populated=rows.length>0;
      return rows;
    });
  }
  /** Keep the exact stored preset stable during one explicit local selection; no preset write. */
  selectStored(expected:ModelPreset,apply:(preset:PresetTarget)=>Promise<void>):Promise<void>{
    const captured={...expected};
    return this.serial(async()=>{
      const rows=readStoredPresets(await this.storage.read()).presets;
      const current=rows.find(p=>p.id===captured.id);
      if(!current||!same(current,captured))throw Error('model preset changed');
      await apply({profileId:current.profileId,modelId:current.modelId,effort:current.effort});
    });
  }
  add(name:string,target:PresetTarget,stillAvailable:(value:PresetTarget)=>boolean):Promise<ModelPreset[]>{
    // Explicitly project target to exclude extra caller properties (including credentials).
    const selected:PresetTarget={profileId:target.profileId,modelId:target.modelId,effort:target.effort};
    return this.serial(async()=>{
      if(!validPresetName(name)||!validTarget(selected))throw Error('model preset invalid');
      const doc=readStoredPresets(await this.storage.read());
      const id=this.newId();
      if(!validId(id)||doc.presets.some(preset=>preset.id===id))throw Error('model preset id invalid');
      // Recheck actual availability and identity after any asynchronous read.
      if(!stillAvailable(selected))throw Error('model unavailable');
      doc.presets.push({id,name:name.trim(),...selected});
      await this.storage.write(JSON.stringify(doc));
      this.populated=doc.presets.length>0;
      return doc.presets.map(preset=>({...preset}));
    });
  }
  rename(expected:ModelPreset,name:string):Promise<ModelPreset[]>{
    const old={...expected};
    return this.serial(async()=>{
      if(!validPresetName(name))throw Error('model preset invalid');
      const doc=readStoredPresets(await this.storage.read()),index=doc.presets.findIndex(p=>p.id===old.id);
      if(index<0||!same(doc.presets[index],old))throw Error('model preset changed');
      doc.presets[index]={...doc.presets[index],name:name.trim()};
      await this.storage.write(JSON.stringify(doc));
      this.populated=doc.presets.length>0;
      return doc.presets.map(preset=>({...preset}));
    });
  }
  delete(expected:ModelPreset,confirmed:boolean):Promise<ModelPreset[]>{
    const old={...expected};
    return this.serial(async()=>{
      if(confirmed!==true)throw Error('model preset delete not confirmed');
      const doc=readStoredPresets(await this.storage.read()),index=doc.presets.findIndex(p=>p.id===old.id);
      if(index<0||!same(doc.presets[index],old))throw Error('model preset changed');
      doc.presets.splice(index,1);
      await this.storage.write(JSON.stringify(doc));
      this.populated=doc.presets.length>0;
      return doc.presets.map(preset=>({...preset}));
    });
  }
}
