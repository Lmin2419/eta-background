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

export class BrowserSites {
  private readonly key:string;
  private entries=new Set<string>();
  constructor(owner:string,private store:BrowserSiteStore){
    if(!owner.trim())throw Error('BROWSER_CLOSED');
    // The old unscoped "origins" preference has no owner information. Do
    // not silently assign its links to whichever chat happens to open first.
    this.key='sites:'+JSON.stringify(owner);
    const raw=store.read(this.key);
    if(!raw)return;
    const rows:unknown=JSON.parse(raw);
    if(!Array.isArray(rows))throw Error('INVALID_SITES');
    for(const value of rows){
      if(typeof value!=='string')continue;
      try{this.entries.add(originOf(value));}catch{/* Keep other valid entries. */}
    }
  }
  all():string[]{return Array.from(this.entries);}
  visit(url:string):string[]{
    const origin=originOf(url);
    const sites=[origin,...this.all().filter(item=>item!==origin)];
    this.store.write(this.key,JSON.stringify(sites));
    this.entries=new Set(sites);
    return sites;
  }
  clear():void{
    this.store.remove(this.key);
    this.entries.clear();
  }
}
