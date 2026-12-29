// Ported from agent/terminal/FileActivityPayload.kt and ui/components/FileActivityPresentation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ToolResult } from '../../types';
import { utf8Size } from '../../eta/searchSuggestionsBudget';

export type FileOperation='list'|'glob'|'stat'|'read'|'grep'|'write'|'append'|'edit';
export interface ActivityEntry {name:string;size:number;}
export interface ActivityHit {name:string;line:number;text:string;}
export interface WorkspaceActivity {
  kind:FileOperation;
  path:string;
  query?:string;
  bytes?:number;
  before?:string;
  text?:string;
  entries?:ActivityEntry[];
  matches?:ActivityHit[];
  count?:number;
  truncated?:boolean;
}
export interface ActivityRef {owner:string;turn:string;step:string;}
export interface SavedActivity {step:string;copy:string;bytes:number;kind:FileOperation}

// These maps are local capabilities. A response field, a pasted transcript,
// or a remote tool claiming the same name cannot fabricate a workspace receipt.
const recorded=new WeakMap<ToolResult,WorkspaceActivity>();
const stepIds=new WeakMap<object,string>();
export function identifyToolStep(args:object,id:string):void{stepIds.set(args,id);}
export function currentToolStep(args:object):string{return stepIds.get(args)||'';}
export function workspaceReceipt(result:ToolResult,activity:WorkspaceActivity):ToolResult{
  if(result.ok&&!/^MEMORY(?:-role-.*)?\.md$/i.test(activity.path))recorded.set(result,activity);
  return result;
}
export function readReceipt(result:ToolResult):WorkspaceActivity|undefined{return recorded.get(result);}
export function isFileOperation(kind:string):kind is FileOperation{
  return ['list','glob','stat','read','grep','write','append','edit'].includes(kind);
}

// Workspace names have one segment. Use a wildcard matcher rather than
// interpreting a user pattern as a regular expression or filesystem path.
export function workspaceGlob(pattern:string,name:string):boolean{
  if(!pattern||/[\\/\0]/.test(pattern)||pattern.startsWith('.'))return false;
  const p=Array.from(pattern),s=Array.from(name);
  let i=0,j=0,star=-1,restart=0;
  while(i<s.length){
    if(p[j]==='?'||p[j]!=='*'&&s[i]===p[j]){i++;j++;}
    else if(p[j]==='*'){star=j++;restart=i;}
    else if(star>=0){j=star+1;i=++restart;}
    else return false;
  }
  while(p[j]==='*')j++;
  return j===p.length;
}

export function grepLines(name:string,text:string,query:string):ActivityHit[]{
  const target=query.toLocaleLowerCase();
  return text.split(/\r?\n/).flatMap((line,n)=>
    line.toLocaleLowerCase().includes(target)?[{name,line:n+1,text:line}]:[]);
}
export function validActivity(value:WorkspaceActivity):boolean{
  return !!value&&isFileOperation(value.kind)&&typeof value.path==='string'&&
    (value.query===undefined||typeof value.query==='string')&&
    (value.text===undefined||typeof value.text==='string')&&
    (value.before===undefined||typeof value.before==='string')&&
    (value.bytes===undefined||Number.isSafeInteger(value.bytes)&&value.bytes>=0)&&
    (value.count===undefined||Number.isSafeInteger(value.count)&&value.count>=0)&&
    (value.truncated===undefined||typeof value.truncated==='boolean')&&
    (!value.entries||Array.isArray(value.entries)&&value.entries.every(item=>!!item&&typeof item.name==='string'&&Number.isSafeInteger(item.size)&&item.size>=0))&&
    (!value.matches||Array.isArray(value.matches)&&value.matches.every(item=>!!item&&typeof item.name==='string'&&Number.isSafeInteger(item.line)&&item.line>0&&typeof item.text==='string'));
}
export function activityPreview<T>(items:T[],edge:number):T[]{
  if(items.length<=edge*2)return items.slice();
  return items.slice(0,edge).concat(items.slice(-edge));
}
export function activitySnapshot(activity:WorkspaceActivity,limit:number):string{
  const payload={...activity};
  let serialized=JSON.stringify(payload);
  if(utf8Size(serialized)<=limit)return serialized;
  payload.truncated=true;
  if(payload.matches)payload.count=payload.matches.length;
  if(payload.entries)payload.count=payload.entries.length;
  // Reuse the Android evidence budget. Carry a visible truncation flag and
  // both ends of the original, never an unmarked partial edit.
  for(;;){
    let shrunk=false;
    for(const key of ['text','before'] as const){
      const value=payload[key];
      if(value&&value.length>4){
        const size=Math.floor(value.length/4);
        payload[key]=value.slice(0,size).replace(/[\ud800-\udbff]$/,'')+'…'+value.slice(-size).replace(/^[\udc00-\udfff]/,'');
        shrunk=true;
      }
    }
    if(payload.entries&&payload.entries.length>2){
      payload.entries=activityPreview(payload.entries,Math.max(1,Math.floor(payload.entries.length/4)));shrunk=true;
    }
    if(payload.matches&&payload.matches.length>2){
      payload.matches=activityPreview(payload.matches,Math.max(1,Math.floor(payload.matches.length/4)));shrunk=true;
    }
    if(!shrunk)throw Error('Workspace evidence unavailable');
    serialized=JSON.stringify(payload);
    if(utf8Size(serialized)<=limit)return serialized;
  }
}

export interface ChangeLine {mark:'+'|'-'|' ';line:number;text:string;}
export function fileChanges(before:string,after:string):ChangeLine[]{
  const left=before?before.split(/\r?\n/):[],right=after?after.split(/\r?\n/):[];
  const changes:ChangeLine[]=[];
  let prefix=0,suffix=0;
  while(prefix<left.length&&left[prefix]===right[prefix])prefix++;
  while(suffix<Math.min(left.length,right.length)-prefix&&left[left.length-suffix-1]===right[right.length-suffix-1])suffix++;
  const a=left.length-prefix-suffix,b=right.length-prefix-suffix;
  for(let i=Math.max(0,prefix-2);i<prefix;i++)changes.push({mark:' ',line:i+1,text:left[i]});
  // Android FileActivityDiff uses the longest common subsequence for at most
  // 40,000 cells. Larger edits retain all removed and added lines in order.
  const lengths=a*b<=40000&&a&&b?Array.from({length:a+1},()=>new Uint32Array(b+1)):undefined;
  if(lengths)for(let i=a-1;i>=0;i--)for(let j=b-1;j>=0;j--)
    lengths[i][j]=left[prefix+i]===right[prefix+j]?1+lengths[i+1][j+1]:Math.max(lengths[i+1][j],lengths[i][j+1]);
  let i=0,j=0;
  while(i<a||j<b){
    if(lengths&&i<a&&j<b&&left[prefix+i]===right[prefix+j]){
      changes.push({mark:' ',line:prefix+j+1,text:right[prefix+j]});i++;j++;
    }else if(i<a&&(j===b||!lengths||lengths[i+1][j]>=lengths[i][j+1])){
      changes.push({mark:'-',line:prefix+i+1,text:left[prefix+i]});i++;
    }else{
      changes.push({mark:'+',line:prefix+j+1,text:right[prefix+j]});j++;
    }
  }
  for(let n=right.length-suffix;n<Math.min(right.length,right.length-suffix+2);n++)
    changes.push({mark:' ',line:n+1,text:right[n]});
  return changes;
}

export interface FileActivityRow {no:string;text:string;mark:string;}
export function fileRows(activity:WorkspaceActivity):FileActivityRow[]{
  if(activity.kind==='edit')return fileChanges(activity.before||'',activity.text||'')
    .map(line=>({no:String(line.line),text:line.text,mark:line.mark}));
  if(activity.matches)return activity.matches.map(entry=>({no:String(entry.line),text:entry.name+'  '+entry.text,mark:''}));
  if(activity.entries)return activity.entries.map(entry=>({no:'',text:entry.name+'  '+entry.size+' B',mark:''}));
  if(activity.kind==='stat')return [{no:'',text:String(activity.bytes??0)+' B',mark:''}];
  return (activity.text??'').split(/\r?\n/).map((text,i)=>({no:String(i+1),text,mark:''}));
}
export function inlineFileRows(activity:WorkspaceActivity):FileActivityRow[]{
  const rows=fileRows(activity);
  const edge=activity.entries||activity.matches?4:5;
  if(rows.length<=edge*2)return rows;
  return [...rows.slice(0,edge),{no:'',text:'⋯',mark:''},...rows.slice(-edge)];
}

export function copyFileActivity(entry:WorkspaceActivity):string{
  if(entry.kind==='edit')return fileChanges(entry.before||'',entry.text||'').map(line=>line.mark+' '+line.text).join('\n');
  if(entry.matches)return entry.matches.map(hit=>hit.name+':'+hit.line+': '+hit.text).join('\n');
  if(entry.entries)return entry.entries.map(item=>item.name).join('\n');
  return entry.text??entry.path;
}
export function showFullFileActivity(entry:WorkspaceActivity,rows:FileActivityRow[]):boolean{
  if(entry.truncated)return true;
  if(entry.matches)return rows.length>5||entry.matches.some(hit=>hit.text.length>46);
  if(entry.entries)return rows.length>6;
  return rows.length>6||rows.some(row=>row.text.length>46);
}
