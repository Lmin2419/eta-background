// Ported from agent/runtime/UsageLedger.kt and ui/screens/usage/UsageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TokenUsage,usageOf } from '../../usage';
import type { ConversationDocument,ConversationStorage } from '../../conversations';
import { localUsageSummary,LocalUsageSummary } from '../../eta/presentation/localUsage';

export const DAILY_USAGE_CHOICES=[0,100000,500000,1000000,2000000,5000000];
export interface UsageEntry {id:string;time:number;model:string;usage:TokenUsage}
interface UsagePrefs {tokens:number;lastDay:string;}
function calendar(t:number):string{
  const d=new Date(t);
  return d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0');
}
function decode(raw:string):UsagePrefs{
  if(!raw)return {tokens:0,lastDay:''};
  const p=JSON.parse(raw) as UsagePrefs;
  if(!Number.isSafeInteger(p.tokens)||p.tokens<0||typeof p.lastDay!=='string'||
    p.lastDay!==''&&!/^\d{4}-\d{2}-\d{2}$/.test(p.lastDay))throw Error('invalid usage preferences');
  return {tokens:p.tokens,lastDay:p.lastDay};
}
function clean(row:UsageEntry):UsageEntry{
  const counts=usageOf(row.usage);
  if(!counts||typeof row.id!=='string'||!row.id||typeof row.model!=='string'||
    !Number.isSafeInteger(row.time)||!Number.isFinite(new Date(row.time).valueOf()))throw Error('invalid usage record');
  const usage:TokenUsage={input:counts.input,output:counts.output,total:counts.total};
  if(counts.cachedTokens!==undefined)usage.cachedTokens=counts.cachedTokens;
  return {id:row.id,time:row.time,model:row.model,usage};
}
// Retain counters by month independently of history pruning. No message, provider
// request, response, configuration or price is written to the accounting store.
export class UsageLedger {
  private queue:Promise<void>=Promise.resolve();
  private listeners=new Set<()=>void>();
  constructor(private storage:(name:string)=>ConversationStorage,private remind:(total:number)=>Promise<void>,
    private failed:(stage:string)=>void=()=>{}){}
  subscribe(notify:()=>void):()=>void{this.listeners.add(notify);return ()=>{this.listeners.delete(notify);};}
  private changed():void{for(const listener of this.listeners)listener();}
  private serialized(block:()=>Promise<void>):Promise<void>{
    const update=this.queue.then(block);
    this.queue=update.catch(()=>{});
    return update;
  }
  private prefs():ConversationStorage{return this.storage('eta_usage_limit');}
  private async values():Promise<UsagePrefs>{return decode(await this.prefs().read());}
  async limit():Promise<number>{await this.queue;return (await this.values()).tokens;}
  setLimit(tokens:number):Promise<void>{
    return this.serialized(async()=>{
      if(!Number.isSafeInteger(tokens)||tokens<0)throw Error('invalid token count');
      try{
        const before=await this.values();
        await this.prefs().write(JSON.stringify({tokens,lastDay:before.lastDay}));
      }catch(error){this.failed('usage preference save');throw error;}
      this.changed();
    });
  }
  private month(key:string):ConversationStorage{return this.storage('eta_usage_'+key);}
  private async rows(month:string):Promise<UsageEntry[]>{
    const raw=await this.month(month).read();
    if(!raw)return [];
    const data=JSON.parse(raw);
    if(!Array.isArray(data))throw Error('invalid usage month');
    return data.map(clean);
  }
  private async week(now:number):Promise<UsageEntry[]>{
    const start=new Date(now);start.setDate(start.getDate()-6);start.setHours(0,0,0,0);
    const first=calendar(start.valueOf()).slice(0,7),last=calendar(now).slice(0,7);
    const months=first===last?[last]:[first,last];
    const seen=new Set<string>();
    const records:UsageEntry[]=[];
    for(const month of months){
      for(const row of await this.rows(month)){
        if(row.time>now||row.time<start.valueOf()||seen.has(row.id))continue;
        records.push(row);seen.add(row.id);
      }
    }
    return records;
  }
  async summary(document:ConversationDocument,now:number):Promise<LocalUsageSummary>{
    await this.queue;
    try{return localUsageSummary(document,now,await this.week(now));}
    catch(error){this.failed('usage month read');throw error;}
  }
  record(value:UsageEntry):Promise<void>{
    return this.serialized(async()=>{
      const row=clean(value),day=calendar(row.time),month=day.slice(0,7);
      let stage='usage month read';
      try{
        const entries=await this.rows(month);
        if(entries.some(t=>t.id===row.id))return;
        entries.push(row);
        stage='usage month save';
        await this.month(month).write(JSON.stringify(entries));
        this.changed();
        stage='usage preference read';
        const prefs=await this.values();
        if(prefs.tokens===0||prefs.lastDay===day)return;
        const total=entries.reduce((sum,r)=>calendar(r.time)===day?sum+r.usage.total:sum,0);
        if(total<prefs.tokens)return;
        stage='usage alert day save';
        await this.prefs().write(JSON.stringify({tokens:prefs.tokens,lastDay:day}));
        stage='usage alert display';
        try{await this.remind(total);}
        catch(error){
          // A window that is not ready must not consume the one reminder for this date.
          try{await this.prefs().write(JSON.stringify(prefs));}catch(_){this.failed('usage alert day rollback');}
          throw error;
        }
      }catch(error){this.failed(stage);throw error;}
    });
  }
}
