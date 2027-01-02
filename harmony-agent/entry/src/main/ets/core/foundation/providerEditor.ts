import { supportsHostedSearch } from '../pang/model/providerDeployment';
// Ported provider interaction from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderConfigDraft.kt, ProviderModelsTab.kt, RemoteModelImportSheet.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ProviderHeaderDraft, headersRecord, ProviderModelUi, filterProviderModels, contextWindowInputError } from '../eta/providerConfigDraft';
import { DraftRepository } from '../drafts';
import { outputOverride, parseBody } from '../pang/model/customBody';
import { modelRoute, sameCatalogOrigin, catalogProtocol, supportsModelProtocolOverride } from '../eta/catalogRouting';
import { ModelDraft, copyModelDraft, emptyModelDraft, editModelAddress, modelSnapshot, profileDraft } from '../modelForm';
import { validGeminiModelId } from '../eta/geminiModelCapabilities';
import { fetchModels, HttpTransport, OpenAIClient, testVertexConnection } from '../model';
import { ProfileRepository, ModelProfile } from '../profiles';
import { ModelProtocol } from '../protocols';
import { RemoteModelCatalog } from '../pang/model/remoteModelReconciliation';
import { officialModels,PANG_CATALOG_REVISION } from '../eta/officialModelCatalog';
import { ModelCapabilityEdit } from '../eta/modelCapabilityEditor';
import { foundationReasoningConfig } from '../eta/foundationReasoningConfig';
import { RunControl } from '../types';
import { redactSecrets } from '../conversations';

export type ModelEditNotice='added'|'saved'|'deleted'|'current'|'empty'|'syncError';
export type ProviderConnectionInput='name'|'baseUrl';
export interface ProviderEditorState {
  inputSession?:number;
  outcome?:'created'|'saved'|'disabled'|'reset'|'resetError'|'deleteError'|'missing';
  checking?:boolean;resetting?:boolean;deleting?:boolean;vertexTestModel?:string;testCount?:number;
  modelNotice?:ModelEditNotice;modelNoticeName?:string;
  draft: ModelDraft; persistedName?:string; busy: boolean; working: string; error: string; message: string;
  headersExpanded:boolean;modelQuery:string;selectionMode:boolean;modelSelection:string[];connection: string; catalog: string[]; selected: string[]; query: string; tab: 'config' | 'models';
}
export interface ModelRequestEdit {maxOutput:string;customBody:string;protocol?:ModelProtocol;baseUrl:string}
export type ProviderText = 'vertexProject' | 'vertexLocation' | 'customBody' | 'name' | 'baseUrl' | 'apiKey' | 'model' | 'systemPrompt' | 'anthropicVersion';
export type ProviderFlag = 'hostedWebSearchEnabled' | 'rememberKey' | 'streaming' | 'allowInsecureHttp' | 'isEnabled';
export function emptyProviderEditor(): ProviderEditorState { return {headersExpanded:false,modelQuery:'',selectionMode:false,modelSelection:[], draft: emptyModelDraft(), busy: false, working: '', error: '', message: '', connection: '', catalog: [], selected: [], query: '', tab: 'config' }; }

/** Provider edits never change the conversation's model. Results belong to a specific editor epoch. */
export class ProviderEditor {
  state = emptyProviderEditor();
  private pendingRemote:RemoteModelCatalog|undefined;
  private formSequence=0;
  private epoch = 0;private headerSequence=0;
  private io: HttpTransport | undefined;
  private control: RunControl | undefined;
  private timer: ReturnType<typeof setTimeout> | undefined;
  constructor(private profiles: ProfileRepository, private drafts: DraftRepository,
    private transport: () => HttpTransport, private changed: () => void) {}
  snapshot(): ProviderEditorState { return { ...this.state, persistedName:this.profiles.document.profiles.find(profile=>profile.id===this.state.draft.id)?.name, draft: copyModelDraft(this.state.draft), catalog: this.state.catalog.slice(), selected: this.state.selected.slice(),modelSelection:this.state.modelSelection.slice() }; }
  private publish(): void { this.changed(); }
  private cache(): void {
    this.drafts.setProvider(this.state.draft);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => { void this.flush().catch(e => { this.state.error = (e as Error).message; this.publish(); }); }, 400);
  }
  async flush(): Promise<void> { clearTimeout(this.timer); await this.drafts.flush(); }
  cancelRequest(): void {
    this.pendingRemote=undefined;
    this.state.checking=false;this.epoch++; this.control?.stop(); this.io?.cancel(); this.io = undefined; this.control = undefined;
    this.state.busy = false; this.state.working = '';
  }
  async open(id = '',newProtocol?:ModelProtocol): Promise<void> {
    this.cancelRequest(); const epoch = this.epoch;
    this.state = emptyProviderEditor(); this.state.inputSession=++this.formSequence; this.state.busy = true; this.state.working = '载入'; this.publish();
    try {
      const profile = this.profiles.document.profiles.find(p => p.id === id);
      if(id&&!profile){this.state.outcome='missing';throw new Error('服务已删除，请重新选择');}
      const cached = this.drafts.provider(id);
      let draft = (newProtocol&&cached?.protocol!==newProtocol?undefined:cached) || (profile ? profileDraft(profile, '') : {...emptyModelDraft(),name:'',protocol:newProtocol||'chat_completions',baseUrl:newProtocol==='anthropic'?'https://api.anthropic.com':newProtocol==='gemini'?'https://generativelanguage.googleapis.com/v1beta':'',anthropicVersion:newProtocol==='anthropic'?'2023-06-01':undefined});
      if (profile && !draft.apiKey && !this.drafts.hasProviderKey(id) && draft.baseUrl === profile.baseUrl) {
        const key = await this.profiles.key(profile);
        draft = { ...draft, apiKey: key };
      }
      if (epoch !== this.epoch) return;
      if(draft.headerDrafts===undefined&&profile&&draft.baseUrl===profile.baseUrl){
        draft.extraHeaders={...profile.extraHeaders};draft.customBody=profile.customBody;draft.modelBodies=profile.modelBodies;
      }
      draft.headerDrafts??=Object.entries(draft.extraHeaders||{}).map(([name,value])=>({id:'header-'+(++this.headerSequence),name,value}));
      this.state.draft = copyModelDraft(draft);
    } catch (e) { if (epoch === this.epoch) this.state.error = (e as Error).message; }
    finally { if (epoch === this.epoch) { this.state.busy = false; this.state.working = ''; this.publish(); } }
  }
  text(field: ProviderText, value: string): void {
    if(this.changeText(field,value))this.publish();
  }
  // Name/address edits only affect this form until save. Return the complete
  // current view to its owner without rebuilding conversations and hidden pages.
  // An input event from an unmounted, saved or reset form must be ignored.
  connectionInput(session:number,field:ProviderConnectionInput,value:string):ProviderEditorState|undefined{
    if(!session||session!==this.state.inputSession||this.state.busy||this.state.outcome==='missing')return undefined;
    const old=this.state.draft;
    if(!this.changeText(field,value))return undefined;
    // Also invalidate any retained copy of credentials immediately on a
    // destination change, including custom headers and request bodies.
    if(field==='baseUrl'&&old.headerDrafts!==this.state.draft.headerDrafts&&
      (old.apiKey||old.headerDrafts?.length||old.customBody||old.modelBodies?.length))this.publish();
    return this.snapshot();
  }
  private changeText(field:ProviderText,value:string):boolean{
    if (this.state.working === '保存' || this.state.working === '删除' || this.state.working === '载入' || value === this.state.draft[field]) return false;
    this.cancelRequest();
    this.state.draft = field === 'baseUrl' ? editModelAddress(this.state.draft, value) : { ...this.state.draft, [field]: value };
    this.state.outcome=undefined;this.state.vertexTestModel=undefined;this.state.testCount=undefined;
    this.state.modelNotice=undefined;this.state.catalog = []; this.state.selected = []; this.state.error = ''; this.state.message = ''; this.state.connection = '';
    this.cache(); return true;
  }
  private savedRequestBody():string {
    const draft=this.state.draft;
    const saved=this.profiles.document.profiles.find(p=>p.id===draft.id);
    return saved&&saved.baseUrl===draft.baseUrl?saved.customBody||'':'';
  }
  canRevertRequestBody():boolean {
    return !this.state.busy&&(this.state.draft.customBody||'')!==this.savedRequestBody();
  }
  revertRequestBody():void {
    if(this.canRevertRequestBody())this.text('customBody',this.savedRequestBody());
  }
  toggleHeaders():void{this.state.headersExpanded=!this.state.headersExpanded;this.publish();}
  header(id:string,field:'name'|'value',value:string):void{
    if(['保存','删除','载入'].includes(this.state.working))return;
    this.cancelRequest();this.state.draft.headerDrafts=(this.state.draft.headerDrafts||[]).map(h=>h.id===id?{...h,[field]:value}:h);this.state.catalog=[];this.state.selected=[];this.cache();this.publish();
  }
  addHeader():void{if(this.state.busy)return;this.state.draft.headerDrafts=(this.state.draft.headerDrafts||[]).concat([{id:'header-'+(++this.headerSequence),name:'',value:''}]);this.cache();this.publish();}
  removeHeader(id:string):void{if(this.state.busy)return;this.state.draft.headerDrafts=(this.state.draft.headerDrafts||[]).filter(h=>h.id!==id);this.cache();this.publish();}
  private prepareHeaders():boolean{try{parseBody(this.state.draft.customBody);this.state.draft.extraHeaders=headersRecord(this.state.draft.headerDrafts||[]);return true;}catch(e){this.state.error=(e as Error).message;this.publish();return false;}}
  modelSearch(query:string):void{this.state.modelQuery=query;this.publish();}
  models():ProviderModelUi[]{return filterProviderModels(this.state.draft.models.map((id,index)=>{const m=this.state.draft.metadata?.find(x=>x.id===id);return{id,modelId:id,displayName:m?.name||id,sortOrder:index,enabled:m?.enabled!==false,contextWindow:m?.contextWindow,vision:m?.vision,metadata:m};}),this.state.modelQuery);}
  beginModelSelection(id:string):void{if(this.state.busy)return;this.state.selectionMode=true;this.state.modelSelection=[id];this.publish();}
  endModelSelection():void{this.state.selectionMode=false;this.publish();}
  toggleModelSelection(id:string):void{if(this.state.busy)return;this.state.modelSelection=this.state.modelSelection.includes(id)?this.state.modelSelection.filter(x=>x!==id):this.state.modelSelection.concat(id);this.publish();}
  toggleAllModels():void{const ids=this.models().map(m=>m.id);const all=ids.length>0&&ids.every(id=>this.state.modelSelection.includes(id));this.state.modelSelection=all?this.state.modelSelection.filter(id=>!ids.includes(id)):[...new Set([...this.state.modelSelection,...ids])];this.publish();}
  deleteSelectedModels():void{if(this.state.busy)return;for(const id of this.state.modelSelection)this.removeModel(id);this.state.selectionMode=false;this.publish();}
  editModel(previous:string,id:string,name:string,context:string,vision:boolean|undefined,capabilities?:ModelCapabilityEdit,request?:ModelRequestEdit):boolean{
    if(this.state.busy)return false;id=id.trim();if(!id){this.state.error='模型 ID 无效';this.publish();return false;}
    if(contextWindowInputError(context)){this.state.error='上下文窗口必须是正整数';this.publish();return false;}
    if(id!==previous&&this.state.draft.models.includes(id)){this.state.error='模型 ID 已存在';this.publish();return false;}
    const prior=this.state.draft.metadata?.find(m=>m.id===previous);
    const overrides:Partial<import('../modelMetadata').ModelMetadata>={};
    if(request){
      try{
        parseBody(request.customBody);
        overrides.maxOutputTokensOverride=outputOverride(request.maxOutput,prior?.maxOutputTokens);
        if(supportsModelProtocolOverride(this.state.draft)){
          if(request.protocol&&!catalogProtocol(request.protocol))throw Error('不支持的模型协议');
          if(request.baseUrl.trim()&&!sameCatalogOrigin(this.state.draft.baseUrl,request.baseUrl))throw Error('模型地址必须与服务商使用相同的 HTTPS 来源');
          overrides.protocolOverride=request.protocol;
          overrides.baseUrlOverride=request.baseUrl.trim()||undefined;
          overrides.geminiGenerateContent=request.protocol==='gemini';
        }
      }catch(e){this.state.error=(e as Error).message;this.publish();return false;}
    }
    const bodies=this.state.draft.modelBodies||[];
    const json=request?.customBody??bodies.find(row=>row.id===previous)?.json;
    if(bodies.length||json?.trim()){
      this.state.draft.modelBodies=bodies.filter(row=>row.id!==previous&&row.id!==id);
      if(json?.trim())this.state.draft.modelBodies.push({id,json});
    }
    this.state.draft.models=this.state.draft.models.map(m=>m===previous?id:m);
    if(!previous)this.addModel(id);if(this.state.draft.model===previous)this.state.draft.model=id;
    this.state.draft.metadata=(this.state.draft.metadata||[]).filter(m=>m.id!==previous&&m.id!==id).concat([{...prior,...capabilities,...overrides,id,name:name.trim()||id,contextWindow:Number(context.trim()),...(vision!==undefined?{vision}:{}),source:prior?.source||'custom'}]);this.cache();this.publish();return true;
  }
  enableModel(id:string,enabled:boolean):void{if(this.state.busy)return;const prior=this.state.draft.metadata?.find(m=>m.id===id);this.state.draft.metadata=(this.state.draft.metadata||[]).filter(m=>m.id!==id).concat([{...prior,id,name:prior?.name||id,source:prior?.source||'custom',enabled}]);this.cache();this.publish();}
  flag(field: ProviderFlag, value: boolean): void {
    if(this.state.busy||field==='hostedWebSearchEnabled'&&value&&!supportsHostedSearch(this.state.draft))return;
    this.state.draft = { ...this.state.draft, [field]: value }; this.cache(); this.publish();
  }
  protocol(value: ModelProtocol,geminiMode:'interactions'|'generate'|'vertex'='interactions'): void {
    if (this.state.busy) return;
    this.cancelRequest();
    const vertex=value==='gemini'&&geminiMode==='vertex';
    this.state.draft = { ...this.state.draft, protocol: value,geminiGenerateContent:value==='gemini'&&geminiMode!=='interactions',
      geminiVertex:vertex,vertexLocation:vertex?this.state.draft.vertexLocation||'global':this.state.draft.vertexLocation };
    if(!supportsHostedSearch(this.state.draft))delete this.state.draft.hostedWebSearchEnabled;
    this.state.error='';this.state.message='';
    this.state.catalog = []; this.state.connection = ''; this.cache(); this.publish();
  }
  tab(value: 'config' | 'models'): void { this.state.tab = value; this.publish(); }
  search(value: string): void { this.state.query = value; this.publish(); }
  remoteName(id:string):string{return this.pendingRemote?.name(id)||id;}
  filteredCatalog(): string[] { return filterProviderModels(this.state.catalog.map((id,index)=>({id,modelId:id,displayName:this.remoteName(id),sortOrder:index,enabled:true})),this.state.query).map(m=>m.id); }
  toggle(id: string): void {
    if (!this.state.catalog.includes(id)) return;
    this.state.selected = this.state.selected.includes(id) ? this.state.selected.filter(x => x !== id) : this.state.selected.concat(id); this.publish();
  }
  toggleVisible(): void {
    const visible=this.filteredCatalog(),selected=new Set(this.state.selected);
    const all=visible.every(id=>selected.has(id));
    for(const id of visible){if(all)selected.delete(id);else selected.add(id);}
    this.state.selected=Array.from(selected);this.publish();
  }
  private clearCatalog():void{
    this.pendingRemote=undefined;
    this.state.catalog=[];this.state.selected=[];this.state.query='';
  }
  dismissCatalog():void{this.clearCatalog();this.state.message='';this.publish();}
  /** A new service has no stored row yet. Its models remain part of the creation draft. */
  importCatalog():void{
    const ids=this.state.selected.filter(id=>this.state.catalog.includes(id));
    if(!this.pendingRemote||!ids.length)return;
    this.state.draft=this.pendingRemote.reconcile(this.state.draft,ids);
    this.state.message='已添加 '+ids.length+' 个模型，保存服务后生效';
    this.state.tab='models';this.clearCatalog();this.cache();this.publish();
  }
  private async applyRemote(epoch:number,catalog:RemoteModelCatalog,ids:string[]):Promise<boolean>{
    const draft=this.state.draft;
    const current=this.profiles.document.profiles.find(row=>row.id===draft.id);
    if(!current||current!==catalog.saved)throw Error('服务商连接已变更，请重新拉取模型');
    const key=await this.profiles.key(current);
    if(epoch!==this.epoch)return false;
    if(!catalog.matches(draft,key))throw Error('请先保存服务连接设置');
    if(!this.profiles.document.profiles.includes(current))throw Error('服务商连接已变更，请重新拉取模型');
    const next=catalog.reconcile(draft,ids);
    await this.profiles.saveModelCatalog(next);
    if(epoch!==this.epoch)return false;
    this.state.draft=next;
    this.state.modelNotice=ids.length?'added':'current';
    this.state.modelNoticeName=String(ids.length);
    this.state.message=this.profiles.warning;
    this.cache();return true;
  }
  async confirmCatalog():Promise<boolean>{
    const catalog=this.pendingRemote,ids=this.state.selected.filter(id=>this.state.catalog.includes(id));
    if(this.state.busy||!catalog||!ids.length)return false;
    if(!this.state.draft.id){this.importCatalog();return true;}
    const epoch=++this.epoch;
    this.clearCatalog();
    this.state.busy=true;this.state.working='保存';this.state.error='';this.state.message='';this.publish();
    try{return await this.applyRemote(epoch,catalog,ids);}
    catch(e){
      if(epoch===this.epoch){
        this.state.modelNotice='syncError';
        this.state.error=redactSecrets((e as Error).message,[this.state.draft.apiKey,...Object.values(this.state.draft.extraHeaders||{})]);
      }
      return false;
    }finally{
      if(epoch===this.epoch){this.state.busy=false;this.state.working='';this.publish();}
    }
  }
  removeModel(id: string): void {
    if (this.state.busy) return;
    this.state.draft.metadata=this.state.draft.metadata?.filter(m=>m.id!==id);
    this.state.draft.models = this.state.draft.models.filter(m => m !== id);
    this.state.draft.modelBodies=this.state.draft.modelBodies?.filter(row=>row.id!==id);
    if (this.state.draft.model === id) this.state.draft.model = this.state.draft.models[0] || '';
    this.cache(); this.publish();
  }
  addModel(id: string): void {
    const value = id.trim(); if (!value || this.state.busy) return;
    this.state.draft.models = [...new Set([...this.state.draft.models, value])];
    if (!this.state.draft.model) this.state.draft.model = value;
    this.cache(); this.publish();
  }
  /** Called by an explicit model confirmation. The generic draft API stays staged. */
  async persistModels(notice?:ModelEditNotice,label?:string):Promise<boolean>{
    const draft=copyModelDraft(this.state.draft);
    if(!draft.id||this.state.busy)return false;
    const epoch=++this.epoch;
    this.state.busy=true;this.state.modelNotice=undefined;this.state.error='';this.state.message='';this.publish();
    try{
      await this.profiles.saveModelCatalog(draft);
      if(epoch!==this.epoch)return false;
      this.state.modelNotice=notice;
      this.state.modelNoticeName=label;
      this.state.message=this.profiles.warning;
      this.cache();return true;
    }catch(error){
      if(epoch===this.epoch){
        const committed=this.profiles.document.profiles.find(p=>p.id===draft.id);
        if(committed){
          const restored=profileDraft(committed,'');
          this.state.draft={...this.state.draft,models:restored.models,model:restored.model,metadata:restored.metadata,
            modelBodies:committed.baseUrl===draft.baseUrl?restored.modelBodies:undefined};
          this.cache();
        }
        this.state.error=redactSecrets((error as Error).message,[draft.apiKey,...Object.values(draft.extraHeaders||{})]);
      }
      return false;
    }finally{
      if(epoch===this.epoch){this.state.busy=false;this.publish();}
    }
  }
  /** Read-only test. It neither imports model IDs nor sends any chat history. */
  async testConnection():Promise<boolean>{
    if(this.state.busy||this.state.outcome==='missing'||!this.prepareHeaders())return false;
    this.cancelRequest();
    const epoch=this.epoch,io=this.transport(),draft=copyModelDraft(this.state.draft),request=modelSnapshot(draft);
    this.io=io;this.state.busy=true;this.state.checking=true;this.state.error='';this.state.message='';
    this.state.outcome=undefined;this.state.testCount=undefined;this.state.connection='';this.state.vertexTestModel=undefined;
    this.publish();
    try{
      if(request.geminiVertex){
        const list=draft.models.length?draft.models:officialModels(draft,PANG_CATALOG_REVISION).map(m=>m.id);
        const id=[draft.model,...list].find(id=>id&&validGeminiModelId(id)&&
          draft.metadata?.find(m=>m.id===id)?.enabled!==false)||'';
        const checked=await testVertexConnection({...request,model:id},io);
        if(epoch!==this.epoch)return false;
        this.state.vertexTestModel=checked;
      }else{
        const result=await fetchModels(request,io);
        if(epoch!==this.epoch)return false;
        this.state.testCount=result.ids.length;
      }
      return true;
    }catch(error){
      if(epoch===this.epoch)this.state.error=redactSecrets((error as Error).message,[draft.apiKey,...Object.values(draft.extraHeaders||{})]);
      return false;
    }finally{
      io.cancel();
      if(epoch===this.epoch){this.io=undefined;this.state.busy=false;this.state.checking=false;this.publish();}
    }
  }
  async probe(testFirst: boolean): Promise<boolean> {
    if (this.state.busy||!this.prepareHeaders()) return false;
    this.cancelRequest(); const epoch = this.epoch, snapshot = modelSnapshot(this.state.draft), io = this.transport(), control = new RunControl();
    const saved=this.profiles.document.profiles.find(row=>row.id===this.state.draft.id);
    this.clearCatalog();this.state.modelNotice=undefined;this.io = io; this.control = control; this.state.busy = true; this.state.working = '连接'; this.state.error = ''; this.state.message = ''; this.state.connection = ''; this.publish();
    try {
      if (testFirst && snapshot.model.trim()) {
        const routed=modelRoute(this.state.draft,snapshot.model);
        const test={...modelSnapshot(routed),...foundationReasoningConfig(routed,snapshot.model,{thinkingEnabled:true,autoCompactionEnabled:false})};
        const reply = await new OpenAIClient(test, io, []).complete([{ role: 'user', content: '请只回复 OK。这是连接测试。' }], control);
        if (epoch !== this.epoch) return false;
        if (reply.finishReason !== 'stop' || !reply.message.content) throw new Error('未收到完整文本回复');
        this.state.connection = '文本连接成功'; this.publish();
      }
      const result = await fetchModels(snapshot, io);
      if (epoch !== this.epoch) return false;
      const catalog=new RemoteModelCatalog(this.state.draft,result,saved);
      this.state.catalog=catalog.candidates;
      if(this.state.catalog.length)this.pendingRemote=catalog;
      this.state.message = '已获取 ' + result.ids.length + ' 个模型' + (result.partial ? '（部分目录）' : '') + (this.state.catalog.length ? '，请选择要添加的模型' : '，均已添加');
      if(!this.state.catalog.length){
        if(!result.ids.length)this.state.modelNotice='empty';
        else if(saved){
          this.state.working='保存';
          if(!await this.applyRemote(epoch,catalog,[]))return false;
        }else this.state.modelNotice='current';
      }
      if (!this.state.connection) this.state.connection = '模型目录连接成功';
      return this.state.catalog.length > 0;
    } catch (e) {
      if(epoch===this.epoch)this.state.modelNotice=(e as Error).message==='没有可选模型，请手动输入模型 ID'?'empty':'syncError';
      if (epoch === this.epoch) this.state.error = (this.state.connection ? this.state.connection + '；目录获取未完成，可手动添加模型。' : '') + redactSecrets((e as Error).message, [snapshot.apiKey,...Object.values(snapshot.extraHeaders||{})]);
      return false;
    } finally {
      io.cancel();
      if (epoch === this.epoch) { this.io = undefined; this.control = undefined; this.state.busy = false; this.state.working = ''; this.publish(); }
    }
  }
  async save(): Promise<boolean> {
    if (this.state.busy||this.state.outcome==='missing'||!this.prepareHeaders()) return false;
    const draft = copyModelDraft(this.state.draft), epoch = ++this.epoch;
    this.state.busy = true; this.state.modelNotice=undefined;this.state.working = '保存'; this.state.error = ''; this.publish();
    try {
      const profile: ModelProfile = { ...draft };
      const saved = await this.profiles.save(profile, draft.apiKey, draft.rememberKey);
      if (epoch !== this.epoch) return false;
      if (!draft.id) this.drafts.removeProvider('');
      if(this.state.inputSession!==undefined)this.state.inputSession=++this.formSequence;
      this.state.draft = {...profileDraft(saved, draft.apiKey),headerDrafts:draft.headerDrafts}; this.cache();
      this.state.outcome=saved.isEnabled===false?'disabled':draft.id?'saved':'created';
      this.state.message = this.profiles.warning || '服务已保存'; return true;
    } catch (e) { if (epoch === this.epoch) this.state.error = redactSecrets((e as Error).message, [draft.apiKey,...Object.values(draft.extraHeaders||{})]); return false; }
    finally { if (epoch === this.epoch) { this.state.busy = false; this.state.working = ''; this.publish(); } }
  }
  async resetBuiltIn():Promise<void>{
    if(this.state.busy||!this.state.draft.isBuiltIn)return;
    this.cancelRequest();
    const epoch=this.epoch,id=this.state.draft.id;
    this.state.busy=true;this.state.working='保存';this.state.resetting=true;this.state.error='';this.publish();
    try{
      const restored=await this.profiles.resetBuiltIn(id);
      this.drafts.removeProvider(id);
      // An address change invalidates the old key. Never republish it, even
      // if persisting the draft deletion or reading a retained key fails.
      if(epoch===this.epoch)this.state.draft=profileDraft(restored,'');
      await this.flush();
      if(epoch!==this.epoch)return;
      const key=await this.profiles.key(restored);
      if(epoch!==this.epoch)return;
      // Replace all fields together. open() first publishes an empty, custom
      // provider, unmounting built-in fields while ArkUI is laying them out.
      const next=emptyProviderEditor();
      if(this.state.inputSession!==undefined)next.inputSession=++this.formSequence;
      next.draft=profileDraft(restored,key);
      next.draft.headerDrafts=[];
      next.message='已重置';next.outcome='reset';
      this.state=next;
    }catch(e){
      if(epoch===this.epoch){this.state.error=(e as Error).message;this.state.outcome='resetError';}
    }finally{
      if(epoch===this.epoch){this.state.resetting=false;this.state.busy=false;this.state.working='';this.publish();}
    }
  }
  async remove(): Promise<boolean> {
    if (this.state.busy || !this.state.draft.id) return false;
    this.state.busy = true; this.state.deleting=true;this.state.working = '删除'; this.publish();
    try { await this.profiles.remove(this.state.draft.id); this.drafts.removeProvider(this.state.draft.id); await this.flush(); return true; }
    catch (e) { this.state.error = (e as Error).message;this.state.outcome='deleteError';return false; }
    finally { this.state.deleting=false;this.state.busy = false; this.state.working = ''; this.publish(); }
  }
  close(): void { this.state.inputSession=undefined; if (!['保存', '删除'].includes(this.state.working)) this.cancelRequest(); clearTimeout(this.timer); void this.flush().catch(() => {}); }
}
