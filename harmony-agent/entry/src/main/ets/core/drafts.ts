import { decodeReferences,encodeReferences,editReferences } from './pang/chat/referenceTokens53';
import { queuedMessage,QueuedMessageUi } from './eta/model/conversation';
import { validAttachment } from './pang/media/attachmentKeys';
import { ConversationStorage } from './conversations';
import { ModelDraft, copyModelDraft, emptyModelDraft } from './modelForm';

export interface EditorDraft {references?:string;retained?:true;id:string;text:string;scroll:number;followBottom?:boolean;attachments?:string[]}
interface PendingDraft { references?:string; owner:string; id:string; text:string; attachments?:string[] }
interface DraftDocument {version:1;current?:string;queue?:PendingDraft[];messages:EditorDraft[];providers:ModelDraft[]}
/** Provider secrets are never written to ordinary draft storage. */
export class DraftRepository {
  private document:DraftDocument={version:1,messages:[],providers:[]};
  private headers:Map<string,Pick<ModelDraft,'extraHeaders'|'headerDrafts'|'customBody'|'modelBodies'>>=new Map();
  private keys:Map<string,string>=new Map();
  private tail:Promise<void>=Promise.resolve();
  private readable=true;
  constructor(private storage:ConversationStorage){}
  acceptCleared():void{
    this.headers.clear();this.keys.clear();
    this.document={version:1,messages:[],providers:[]};
    this.readable=true;
  }
  async load():Promise<void>{
    this.readable=false;
    const raw=await this.storage.read();
    if(!raw){this.readable=true;return;}
    const data=JSON.parse(raw) as DraftDocument;
    if(data.version!==1||!Array.isArray(data.messages)||!Array.isArray(data.providers))throw new Error('草稿格式无效');
    for(const m of data.messages)if(!m||typeof m.id!=='string'||typeof m.text!=='string'||typeof m.scroll!=='number'||!Number.isFinite(m.scroll)||m.scroll<0||(m.attachments!==undefined&&(!Array.isArray(m.attachments)||m.attachments.length>5&&!m.attachments.every(n=>typeof n==='string'&&validAttachment(n))||m.attachments.some(n=>typeof n!=='string'||n.length>128||/[\\/\0]/.test(n)))))throw new Error('会话草稿格式无效');
    if(data.messages.some(m=>m.retained!==undefined&&m.retained!==true))throw Error('草稿格式无效');
    for(const p of data.providers)if(!p||typeof p.id!=='string'||typeof p.name!=='string'||typeof p.baseUrl!=='string'||typeof p.model!=='string'||!Array.isArray(p.models)||p.models.some(m=>typeof m!=='string'))throw new Error('服务草稿格式无效');
    if(data.queue!==undefined){
      if(!Array.isArray(data.queue))throw Error('排队消息格式无效');
      const ids=new Set<string>();
      for(const item of data.queue){
        if(!item||typeof item.owner!=='string'||!item.owner||typeof item.id!=='string'||!item.id.startsWith('queue-')||
          item.id.length>128||ids.has(item.id)||typeof item.text!=='string'||
          (item.attachments!==undefined&&(!Array.isArray(item.attachments)||item.attachments.some(k=>typeof k!=='string'||!validAttachment(k))))||
          (!item.text.trim()&&!item.attachments?.length))throw Error('排队消息格式无效');
        ids.add(item.id);
      }
    }
    this.document={version:1,...(typeof data.current==='string'?{current:data.current}:{}),queue:data.queue,messages:data.messages,providers:data.providers.map(p=>({...emptyModelDraft(),...p,customBody:undefined,modelBodies:undefined,apiKey:'',rememberKey:Boolean(p.rememberKey)}))};
    this.readable=true;
  }
  queue(owner:string):QueuedMessageUi[]{
    return (this.document.queue||[]).filter(item=>item.owner===owner).map(item=>{
      const restored=queuedMessage(item.id,item.text);
      if(item.references)restored.references=encodeReferences(decodeReferences(item.references,item.text));
      if(item.attachments?.length)restored.attachments=item.attachments.slice();
      return restored;
    });
  }
  setQueue(owner:string,queue:QueuedMessageUi[]):void{
    const pending=(this.document.queue||[]).filter(item=>item.owner!==owner);
    for(const item of queue)pending.push({owner,id:item.id,text:item.content,references:item.references,attachments:item.attachments?.slice()});
    if(pending.length)this.document.queue=pending;else delete this.document.queue;
  }
  editors():EditorDraft[]{return JSON.parse(JSON.stringify(this.document.messages));}
  message(id:string):EditorDraft{return {...(this.document.messages.find(d=>d.id===id)||{id,text:'',scroll:0})};}
  provider(id:string):ModelDraft|undefined{const p=this.document.providers.find(p=>p.id===id);return p?{...copyModelDraft(p),...this.headers.get(id),apiKey:this.keys.get(id)||''}:undefined;}
  hasProviderKey(id:string):boolean{return this.keys.has(id);}
  setMessage(id:string,text:string,scroll?:number,references?:string):void{
    const previous=this.message(id);
    scroll=scroll===undefined?previous.scroll:scroll;
    const tokens=references!==undefined?decodeReferences(references,text):
      editReferences(previous.text,text,decodeReferences(previous.references,previous.text),true).tokens;
    this.document.messages=this.document.messages.filter(d=>d.id!==id);
    if(text||scroll||previous.attachments?.length)this.document.messages.push({id,text,scroll,
      ...(tokens.length?{references:encodeReferences(tokens)}:{}),followBottom:previous.followBottom,
      attachments:previous.attachments,retained:text?previous.retained:undefined});
  }
  // Undo only the staged text. New input can have the same label but point
  // at another source, and viewport or attachment changes are independent.
  rollbackText(before:EditorDraft,staged:string,references?:string):void{
    const now=this.message(before.id);
    if(now.text!==staged||now.references!==references)return;
    this.setMessage(before.id,before.text,undefined,before.references||'');
    const row=this.document.messages.find(entry=>entry.id===before.id);
    if(row)row.retained=before.retained;
  }
  rememberText(id:string):void{
    const draft=this.document.messages.find(entry=>entry.id===id);
    if(draft?.text)draft.retained=true;
  }
  setViewport(id:string,scroll:number,followBottom:boolean):void{const m=this.message(id);this.document.messages=this.document.messages.filter(d=>d.id!==id).concat([{...m,scroll:Math.max(0,scroll),followBottom}]);}
  setAttachments(id:string,names:string[]):void{if(names.length>5&&!names.every(n=>typeof n==='string'&&validAttachment(n))||names.some(n=>typeof n!=='string'||n.length>128||/[\\/\0]/.test(n)))throw new Error('附件引用无效');const m=this.message(id);this.document.messages=this.document.messages.filter(d=>d.id!==id).concat([{...m,attachments:names.slice()}]);}
  setProvider(draft:ModelDraft):void{this.keys.set(draft.id,draft.apiKey);this.headers.set(draft.id,{customBody:draft.customBody,modelBodies:draft.modelBodies?.map(row=>({...row})),extraHeaders:{...draft.extraHeaders},headerDrafts:draft.headerDrafts?.map(h=>({...h}))});this.document.providers=this.document.providers.filter(p=>p.id!==draft.id).concat([{...copyModelDraft(draft),apiKey:'',customBody:undefined,modelBodies:undefined,extraHeaders:undefined,headerDrafts:undefined}]);}
  forgetConversation(id:string):boolean {
    const previous=this.document.messages.length;
    this.document.messages=this.document.messages.filter(row=>row.id!==id);
    const hasQueue=!!this.document.queue?.some(item=>item.owner===id);
    if(hasQueue)this.setQueue(id,[]);
    return previous!==this.document.messages.length||hasQueue;
  }
  removeProvider(id:string):void{this.keys.delete(id);this.headers.delete(id);this.document.providers=this.document.providers.filter(p=>p.id!==id);}
  /** 记下用户正停在哪个对话。没发过消息的新对话不进记录，重开后靠它找回打了一半的字。 */
  showing(id:string):boolean{if(!id||this.document.current===id)return false;this.document.current=id;return true;}
  /** 上次停在一个没发过消息的新对话。和安卓一样，重开后还是空对话，不翻出之前的旧对话。 */
  leftBlank(saved:readonly string[]):boolean{const id=this.document.current;return !!id&&!saved.includes(id);}
  /** 上次停在一个没存过的新对话，而且打了字：重开后把字搬进新开的那个。 */
  unsent(saved:readonly string[]):EditorDraft|undefined{
    const id=this.document.current;
    return id&&!saved.includes(id)?this.document.messages.find(d=>d.id===id&&!!d.text.trim()):undefined;
  }
  carry(from:string,to:string):void{for(const d of this.document.messages)if(d.id===from)d.id=to;this.showing(to);}
  flush():Promise<void>{if(!this.readable)return Promise.reject(new Error('原草稿损坏，未覆盖；请先导出诊断后恢复'));const raw=JSON.stringify(this.document);const p=this.tail.then(()=>this.storage.write(raw));this.tail=p.catch(()=>{});return p;}
}
