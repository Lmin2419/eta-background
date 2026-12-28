// EtaBackupJsonStreams.stage @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { parseBoundedLocalJson } from '../../import/boundedLocalJson';

const arrays=new Set(['providers','conversations','conversationGroups','messages','contextCheckpoints']);
type Phase='start'|'field'|'key'|'colon'|'value'|'array'|'item'|'scan'|'separator'|'done';
function invalid():never{throw Error('INVALID_BACKUP');}

/** The root object and its record arrays are framed here. A record is parsed
 * exactly once, with duplicate-key and depth checks, then immediately handed
 * to the stage. No full-file string or quadratic rescanning of partial records. */
export class BackupJsonStream {
  private phase:Phase='start';
  private fields=new Set<string>();
  private roleFields=new Set<string>();
  private inRoles=false;
  private key='';
  private list=false;
  private parts:string[]=[];
  private depth=0;
  private quoted=false;
  private escaped=false;
  private first=true;
  constructor(private put:(key:string,value:unknown,inRoles:boolean)=>Promise<void>){}
  private endObject():void{
    this.phase=this.inRoles?'separator':'done';
    this.inRoles=false;
  }
  async feed(chunk:string):Promise<void>{
    if(!chunk)return;
    let from=this.first&&chunk.charCodeAt(0)===0xfeff?1:0;
    this.first=false;
    for(let i=from;i<chunk.length;i++){
      const c=chunk[i];
      if(this.phase==='scan'){
        if(this.quoted){
          if(this.escaped)this.escaped=false;
          else if(c==='\\')this.escaped=true;
          else if(c==='"'){
            this.quoted=false;
            if(this.depth===0&&this.key===''){
              this.parts.push(chunk.slice(from,i+1));
              const name:unknown=JSON.parse(this.parts.join(''));this.parts=[];
              const seen=this.inRoles?this.roleFields:this.fields;
              if(typeof name!=='string'||!name||seen.has(name))invalid();
              seen.add(name);this.key=name;this.phase='colon';
            }
          }
          continue;
        }
        if(c==='"'){this.quoted=true;continue;}
        if(this.depth===0&&(c===','||c==='}'||c===']')){
          this.parts.push(chunk.slice(from,i));
          const raw=this.parts.join('');this.parts=[];
          if(raw.charCodeAt(0)===0xfeff)invalid();
          await this.put(this.key,parseBoundedLocalJson(raw,raw.length,128),this.inRoles);
          this.phase='separator';
        }else{
          if(c==='['||c==='{')this.depth++;
          if(c===']'||c==='}')this.depth--;
          if(this.depth<0||this.depth>129)invalid();
          continue;
        }
      }
      if(c===' '||c==='\t'||c==='\r'||c==='\n')continue;
      switch(this.phase){
        case 'start':
          if(c!=='{')invalid();
          this.phase='field';break;
        case 'field':
        case 'key':
          if(this.phase==='field'&&c==='}'){this.endObject();break;}
          if(c!=='"')invalid();
          this.key='';from=i;this.phase='scan';this.quoted=true;break;
        case 'colon':
          if(c!==':')invalid();
          this.phase='value';break;
        case 'value':
        case 'array':
        case 'item':
          // An avatar may be tens of MiB. Frame role assets individually too.
          if(this.phase==='value'&&!this.inRoles&&this.key==='roleplay'&&c==='{'){
            await this.put('roleplay',{},false);
            this.inRoles=true;this.phase='field';break;
          }
          if(this.phase==='value'&&(this.inRoles?['characters','assets'].includes(this.key):arrays.has(this.key))){
            if(c!=='[')invalid();
            this.list=true;this.phase='array';break;
          }
          if(this.phase==='array'&&c===']'){this.list=false;this.phase='separator';break;}
          if(c===','||c==='}'||c===']')invalid();
          from=i;this.phase='scan';i--;break;
        case 'separator':
          if(this.list&&c===']'){this.list=false;break;}
          if(!this.list&&c==='}'){this.endObject();break;}
          if(c!==',')invalid();
          this.phase=this.list?'item':'key';break;
        default: invalid();
      }
    }
    if(this.phase==='scan')this.parts.push(chunk.slice(from));
  }
  /** Empty arrays produce no records, but an inventory must distinguish
   * an explicit empty array from fields omitted by an older schema. */
  hasField(name:string,inRoles=false):boolean {
    return (inRoles?this.roleFields:this.fields).has(name);
  }
  finish():void{if(this.phase!=='done')invalid();}
}
