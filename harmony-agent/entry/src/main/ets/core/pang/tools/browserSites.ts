// Owner isolation follows agent/browser/BrowserSessionRegistry.kt @ bc970716.
// Site shortcuts contain origins only. A shortcut never restores a page, its
// form state, a live browser instance or an agent observation.
import { browserAddress } from './chatBrowser';

export interface BrowserSiteStore {
  read(key:string):string;
  write(key:string,value:string):void;
  remove(key:string):void;
}

function originOf(value:string):string{
  const address=browserAddress(value);
  const authority=/^https:\/\/([a-z0-9.-]+)(?::([0-9]{1,5}))?(?:[/?#]|$)/i.exec(address);
  if(!authority)throw Error('INVALID_URL');
  const port=Number(authority[2]||443);
  return 'https://'+authority[1].toLowerCase()+(port===443?'':':'+port);
}

function siteKey(owner:string):string{
  if(!owner.trim())throw Error('BROWSER_CLOSED');
  return 'sites:'+JSON.stringify(owner);
}

function siteEntries(raw:string):Set<string>{
  const entries=new Set<string>();
  if(!raw)return entries;
  const rows:unknown=JSON.parse(raw);
  if(!Array.isArray(rows))throw Error('INVALID_SITES');
  for(const value of rows){
    if(typeof value!=='string')continue;
    try{entries.add(originOf(value));}catch{/* Keep other valid entries. */}
  }
  return entries;
}

function withVisit(entries:Set<string>,url:string):string[]{
  const origin=originOf(url);
  return [origin,...Array.from(entries).filter(item=>item!==origin)];
}

export class BrowserSites {
  private readonly key:string;
  private entries=new Set<string>();
  constructor(owner:string,private store:BrowserSiteStore){
    // The old unscoped "origins" preference has no owner information. Do
    // not silently assign its links to whichever chat happens to open first.
    this.key=siteKey(owner);
    this.entries=siteEntries(store.read(this.key));
  }
  all():string[]{return Array.from(this.entries);}
  visit(url:string):string[]{
    const sites=withVisit(this.entries,url);
    this.store.write(this.key,JSON.stringify(sites));
    this.entries=new Set(sites);
    return sites;
  }
  clear():void{
    this.store.remove(this.key);
    this.entries.clear();
  }
}

export interface SitePreferences {
  read(key:string):Promise<string>;
  write(key:string,value:string):Promise<void>;
  remove(key:string):Promise<void>;
  clear():Promise<void>;
}

// One preferences file is shared by the panels. A visit waiting for flush must
// finish before either a reopened panel reads or another panel clears it.
class SiteOperations {
  private pending:Promise<void>=Promise.resolve();
  run<T>(operation:()=>Promise<T>):Promise<T>{
    const result=this.pending.then(operation);
    this.pending=result.then(()=>{},()=>{});
    return result;
  }
}
const siteOperations=new SiteOperations();

export class AsyncBrowserSites {
  private key:string;
  constructor(owner:string,private store:SitePreferences){
    this.key=siteKey(owner);
  }
  all():Promise<string[]>{return this.load();}
  visit(url:string):Promise<string[]>{return this.load(url);}
  private load(url?:string):Promise<string[]>{
    return siteOperations.run(async()=>{
      const entries=siteEntries(await this.store.read(this.key));
      if(url===undefined)return Array.from(entries);
      const result=withVisit(entries,url);
      await this.store.write(this.key,JSON.stringify(result));
      return result;
    });
  }
  clear():Promise<void>{return siteOperations.run(()=>this.store.remove(this.key));}
  clearAll():Promise<void>{return siteOperations.run(()=>this.store.clear());}
}
