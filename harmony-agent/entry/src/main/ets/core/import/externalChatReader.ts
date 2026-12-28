// Port of data/importer/ExternalChatReader.kt records and Limits @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { parseBoundedLocalJson } from './boundedLocalJson';

export const EXTERNAL_LIMITS={
  bytes:512*1024*1024,recordChars:4*1024*1024,depth:48,chats:20000,messages:10000,
  textChars:512*1024,entries:20000,id:256,title:1024
};

type Stage='start'|'first'|'item'|'object'|'separator'|'done';
function invalid():never { throw Error('Invalid external chat file'); }

/** One JSON object per conversation. Walk past oversized records, retaining
 * only nesting and quote state until their closing brace. Structural errors
 * reject the enclosing export. Never emit an incomplete record. */
export class ExternalChatFrames {
  private state:Stage='start';
  private stack:string[]=[];
  private quoted=false;
  private escaped=false;
  private oversized=false;
  private size=0;
  private parts:string[]=[];
  private first=true;
  constructor(private emit:(value:unknown)=>void){}

  feed(chunk:string):void{
    if(!chunk)return;
    let from=0;
    const start=this.first&&chunk.charCodeAt(0)===0xfeff?1:0;
    this.first=false;
    for(let i=start;i<chunk.length;i++){
      const c=chunk[i];
      if(this.state!=='object'){
        if(c===' '||c==='\t'||c==='\n'||c==='\r')continue;
        if(this.state==='start'&&c==='['){this.state='first';continue;}
        if((this.state==='first'||this.state==='separator')&&c===']'){this.state='done';continue;}
        if(this.state==='separator'&&c===','){this.state='item';continue;}
        if((this.state!=='first'&&this.state!=='item')||c!=='{')invalid();
        this.state='object';from=i;
      }
      this.size++;
      if(this.quoted){
        if(this.escaped)this.escaped=false;
        else if(c==='\\')this.escaped=true;
        else if(c==='"')this.quoted=false;
      }else if(c==='"')this.quoted=true;
      else if(c==='{')this.stack.push('}');
      else if(c==='[')this.stack.push(']');
      else if((c==='}'||c===']')&&this.stack.pop()!==c)invalid();

      if(this.stack.length>4096)invalid();
      if(!this.oversized&&(this.size>EXTERNAL_LIMITS.recordChars||this.stack.length>EXTERNAL_LIMITS.depth)){
        this.oversized=true;this.parts=[];
      }
      if(this.stack.length===0){
        if(this.oversized)this.emit(null);
        else{
          this.parts.push(chunk.slice(from,i+1));
          const text=this.parts.join('');
          this.emit(parseBoundedLocalJson(text,text.length,EXTERNAL_LIMITS.depth));
        }
        this.state='separator';this.size=0;this.parts=[];this.oversized=false;
      }
    }
    if(this.state==='object'&&!this.oversized)this.parts.push(chunk.slice(from));
  }
  finish():void{if(this.state!=='done')invalid();}
}
