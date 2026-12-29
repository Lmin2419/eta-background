// DesktopToolPresentation.kt, DesktopToolDetail.kt and DesktopChatProjector.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DeskFrame,list,object,seq,str} from './desktopControls';
import {safeDiagnostic} from './desktopFailure';

export interface DeskCard {id:string;action:string;title:string;brief:string;phase:string}
export interface CardAnswer {status:string;reason:string;phase:string}
export function readCards(raw:unknown):DeskCard[]{
  const cards=new Map<string,DeskCard>();
  for(const card of list(raw)){
    const id=str(card.cardId),title=str(card.title).trim(),brief=str(card.brief).trim();
    if(!id.trim()||!title||!brief)continue;
    cards.set(id,{id,title,brief,phase:str(card.phase),action:str(card.action)});
  }
  return Array.from(cards.values());
}
export function cardAnswer(raw:DeskFrame):CardAnswer{
  const status=str(raw.status);
  return {status,reason:safeDiagnostic(str(raw.reason))||status,
    phase:status==='unconfirmed'?'unconfirmed':status==='refused'?'':str(raw.phase)};
}
export function settledCard(card:DeskCard):boolean{
  return ['dismissed','enabled','restart_required','restart','created','removed','cancelled','creating'].includes(card.phase);
}
export function canActCard(card:DeskCard,verb:string,confirmed:boolean):boolean{
  return !settledCard(card)&&(verb==='dismiss'||verb==='enable'&&confirmed&&card.action==='enable_official_plugin');
}
export interface CardText {text:string;card?:DeskCard}
export function splitCard(id:string,text:string):CardText{
  if(!/action-card/i.test(text))return {text};
  const kept:string[]=[],found:string[]=[];
  let close:RegExp|undefined,body:string[]|undefined;
  for(const original of text.split('\n')){
    const line=original.replace(/\r$/,'');
    if(!close){
      const open=/^ {0,3}(\x60{3,}|~{3,})\s*([A-Za-z0-9_-]*)[^\x60]*$/.exec(line);
      if(open){
        close=new RegExp('^ {0,3}'+open[1][0]+'{'+open[1].length+',}[ \\t]*$');
        if(open[2].toLowerCase()==='action-card'){body=[];continue;}
      }
      kept.push(original);
    }else if(close.test(line)){
      if(body)found.push(body.join('\n'));else kept.push(original);
      close=undefined;body=undefined;
    }else if(body)body.push(original);else kept.push(original);
  }
  if(body)found.push(body.join('\n'));
  let card:DeskCard|undefined;
  for(const content of found){
    try{
      const json=object(JSON.parse(content));
      const title=str(json.title).trim(),brief=str(json.brief).trim();
      if(id&&title&&brief){card={id,title,brief,action:str(json.action),phase:''};break;}
    }catch{/* An unfinished suggestion must never produce an interactive card. */}
  }
  return {text:kept.join('\n').replace(/\n{3,}/g,'\n\n').replace(/^\n+|\n+$/g,''),card};
}

export interface DetailLine {kind:'added'|'removed'|'context'|'gap';text:string;old?:number;next?:number}
export interface DetailFile {path:string;added:number;deleted:number;lines:DetailLine[];truncated:boolean}
export interface DeskSource {title:string;url:string}
export interface DeskTodo {content:string;status:string}
export interface ToolDetail {
  id:string;name:string;background:boolean;created?:number;files:DetailFile[];truncated:boolean;todos:DeskTodo[];sources:DeskSource[];
}
export interface ToolFields {id:string;name:string;fields:DeskFrame}
export function toolFields(row:DeskFrame):ToolFields{
  let args=object(row.args);
  if(typeof row.args==='string')try{args=object(JSON.parse(row.args));}catch{/* DSH keeps a structured summary for truncated args. */}
  return {id:str(row.id)||str(row.callId),name:str(row.name),fields:{...args,...object(row.summary)}};
}
export function compareLines(oldText:string|undefined,newText:string):DetailLine[]{
  const old=oldText===undefined?[]:oldText.split('\n'),next=!newText&&oldText!==undefined?[]:newText.split('\n');
  let prefix=0,suffix=0;
  while(prefix<old.length&&prefix<next.length&&old[prefix]===next[prefix])prefix++;
  while(suffix<old.length-prefix&&suffix<next.length-prefix&&old[old.length-1-suffix]===next[next.length-1-suffix])suffix++;
  const lines:DetailLine[]=old.slice(0,prefix).map(text=>({kind:'context',text}));
  const a=old.slice(prefix,old.length-suffix),b=next.slice(prefix,next.length-suffix),n=a.length,m=b.length;
  let i=0,j=0;
  // Match LineDiff.MAX_CELLS. A larger change shows the full removed and added text.
  if(n&&m&&n*m<=250_000){
    const matrix=new Uint32Array((n+1)*(m+1)),width=m+1;
    for(let x=n-1;x>=0;x--)for(let y=m-1;y>=0;y--){
      const at=x*width+y;
      matrix[at]=a[x]===b[y]?1+matrix[at+width+1]:Math.max(matrix[at+width],matrix[at+1]);
    }
    while(i<n&&j<m){
      if(a[i]===b[j]){lines.push({kind:'context',text:a[i++]});j++;}
      else if(matrix[(i+1)*width+j]>=matrix[i*width+j+1])lines.push({kind:'removed',text:a[i++]});
      else lines.push({kind:'added',text:b[j++]});
    }
  }
  while(i<n)lines.push({kind:'removed',text:a[i++]});
  while(j<m)lines.push({kind:'added',text:b[j++]});
  for(let k=old.length-suffix;k<old.length;k++)lines.push({kind:'context',text:old[k]});
  return lines;
}
export function unifiedLines(raw:unknown):DetailLine[]{
  const result:DetailLine[]=[];
  for(const hunk of list(raw)){
    let old=seq(hunk.oldStart),next=seq(hunk.newStart);
    if(result.length)result.push({kind:'gap',text:''});
    for(const raw of Array.isArray(hunk.lines)?hunk.lines:[]){
      const line=str(raw),text=line.slice(1);
      if(line.startsWith('+'))result.push({kind:'added',text,next:next++});
      else if(line.startsWith('-'))result.push({kind:'removed',text,old:old++});
      else if(line.startsWith(' '))result.push({kind:'context',text,old:old++,next:next++});
    }
  }
  return result;
}
function groupFiles(diffs:DeskFrame[]):DetailFile[]{
  const files=new Map<string,DetailFile>();
  for(const diff of diffs){
    const path=str(diff.path);if(!path)continue;
    const file:DetailFile=files.get(path)||{path,added:0,deleted:0,lines:[],truncated:false};
    if(file.lines.length)file.lines.push({kind:'gap',text:''});
    for(const line of compareLines(typeof diff.oldText==='string'?diff.oldText:undefined,str(diff.newText))){
      if(line.kind==='added')file.added++;
      if(line.kind==='removed')file.deleted++;
      file.lines.push(line);
    }
    file.truncated=file.truncated||diff.truncated===true;files.set(path,file);
  }
  return Array.from(files.values());
}
export function detailFor(tool:ToolFields,result?:DeskFrame):ToolDetail{
  const {id,name,fields}=tool,meta=result||{};
  const diffs=list(meta.diffs);
  if(!result&&['write','edit','apply_patch','str_replace_editor'].includes(name)&&fields.edit){
    const edit=object(fields.edit);
    diffs.push({path:str(fields.file_path)||str(fields.path),oldText:str(edit.oldText)||undefined,newText:str(edit.newText)});
  }
  const created=name==='write'&&meta.operation==='create'&&seq(fields.lines)>=0?seq(fields.lines):undefined;
  const todos=name==='todo_write'?list(fields.todos).map(t=>({content:str(t.content),status:str(t.status)})).filter(t=>t.content):[];
  const sources=list(meta.sources).map(x=>({url:str(x.url),title:str(x.title)})).filter(x=>x.url);
  return {id,name,background:fields.run_in_background===true,created,files:groupFiles(diffs),truncated:meta.diffsTruncated===true,todos,sources};
}
