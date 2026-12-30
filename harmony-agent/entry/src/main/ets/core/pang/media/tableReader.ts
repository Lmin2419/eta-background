// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/TableReader.kt,
// DocumentReader.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DocumentIssue } from './documentIssue';
import type { AttachmentPage } from './chatAttachments';
import type { TableCell } from './tablePreview';
export interface DocumentQuery { page?:number; through?:number; sheet?:string; range?:string; }
export function checkedQuery(q:DocumentQuery):DocumentQuery {
  // DocumentSelection.page and through are Int values. Only the offset
  // uses the source file's byte limit.
  const page=q.page??1,through=q.through??page;
  if(!Number.isSafeInteger(page)||!Number.isSafeInteger(through)||page<1||through<page||through-page>9||through>2147483647||
    q.sheet!==undefined&&(typeof q.sheet!=='string'||!q.sheet||q.sheet.length>128)||
    q.range!==undefined&&(typeof q.range!=='string'||!q.range||q.range.length>30))throw Error('文档位置无效');
  if(q.range)cellWindow(q);
  return {page,through,sheet:q.sheet,range:q.range};
}
export function cell(id:string):[number,number]{
  const match=/^([a-zA-Z]{1,3})([1-9]\d{0,7})$/.exec(id);
  if(!match)throw Error('单元格地址无效');
  let column=0;
  for(const c of match[1].toUpperCase())column=column*26+c.charCodeAt(0)-64;
  const row=Number(match[2]);
  if(column>16384||row>1048576)throw Error('单元格地址越界');
  return [column,row];
}
export function column(n:number):string{
  let label='';
  while(n>0){n--;label=String.fromCharCode(65+n%26)+label;n=Math.floor(n/26);}
  return label;
}
export interface CellWindow {left:number;top:number;right:number;bottom:number;}
export function cellWindow(q:DocumentQuery):CellWindow{
  if(!q.range){
    const top=q.page??1;
    return {left:1,top,right:20,bottom:q.through&&q.through>top?q.through:top+7};
  }
  const parts=q.range.split(':');
  if(parts.length>2)throw Error('单元格范围无效');
  const [left,top]=cell(parts[0]),[right,bottom]=cell(parts[parts.length-1]);
  if(right<left||bottom<top)throw Error('单元格范围无效');
  return {left,top,right,bottom};
}
export function inside(w:CellWindow,col:number,row:number):boolean{return row>=w.top&&row<=w.bottom&&col>=w.left&&col<=w.right;}
/** Do not allocate unbounded cell or paragraph text. Offsets are UTF-16 code units. */
export class Excerpt{
  private text='';private skipped=0;private more=false;
  constructor(private offset:number,private budget:number){
    if(!Number.isInteger(offset)||offset<0||offset>52428800)throw Error('文档位置无效');
    this.budget=Math.max(1,Math.min(16000,budget));
  }
  get truncated():boolean{return this.more;}
  readonly cells:TableCell[]=[];
  private current?:{x:number;y:number;start:number;valueAt:number};
  startCell(id:string,x:number,y:number):void{
    const start=this.text.length;
    this.append(id+'=');
    this.current={x,y,start,valueAt:this.text.length};
  }
  finishCell():void{
    const cell=this.current;
    // Keep only the part in the current excerpt, including an empty value
    // when its label was in this fragment. Never buffer a whole CSV cell.
    if(cell&&this.text.length>cell.start){
      const value=this.text.slice(cell.valueAt).replace(/[\ud800-\udbff]$/,'');
      this.cells.push({x:cell.x,y:cell.y,value});
    }
    this.current=undefined;
    this.append('\n');
  }
  append(value:string):void{
    const skip=Math.min(value.length,this.offset-this.skipped);
    this.skipped+=skip;
    const take=Math.min(value.length-skip,this.budget-this.text.length);
    this.text+=value.slice(skip,skip+take);
    if(skip+take<value.length)this.more=true;
  }
  result(unit:string,count:number,page:number,through:number):AttachmentPage{
    if(this.skipped<this.offset||page>count&&page!==1)throw new DocumentIssue('range');
    const text=this.text.replace(/[\ud800-\udbff]$/,'');
    return {text,unit,count,page,through:Math.min(through,count),next:this.more&&text.length&&this.offset+text.length<=52428800?this.offset+text.length:undefined};
  }
}
export function readDelimited(source:string,ext:string,q:DocumentQuery,offset:number,budget:number):AttachmentPage{
  const window=cellWindow(checkedQuery(q)),out=new Excerpt(offset,budget),sep=ext==='tsv'?'\t':',';
  let row=1,col=1,columns=0,quoted=false,started=false,first=true;
  const startCell=()=>{
    if(first&&inside(window,col,row))out.startCell(column(col)+row,col,row);
    first=false;
  };
  const finish=()=>{
    startCell();if(inside(window,col,row))out.finishCell();
    columns=Math.max(columns,col);col++;first=true;
  };
  if(source.includes('\0')||!source.length)throw Error('文件格式无效');
  for(let i=source.charCodeAt(0)===0xfeff?1:0;i<source.length;i++){
    const c=source[i];started=true;
    if(!quoted&&(c===sep||c==='\r'||c==='\n')){
      finish();
      if(c!==sep){if(c==='\r'&&source[i+1]==='\n')i++;row++;col=1;started=false;}
    }else if(c==='"'&&(first||quoted)){
      startCell();
      if(quoted&&source[i+1]==='"'){if(inside(window,col,row))out.append('"');i++;}
      else quoted=!quoted;
    }else{
      startCell();
      if(inside(window,col,row))out.append(c);
    }
  }
  if(quoted)throw Error('表格引号未闭合');
  if(started)finish();
  const count=started?row:row-1;
  if(window.top>count||window.left>columns)throw new DocumentIssue('range');
  return {...out.result('Row',count,window.top,window.bottom),columns,cells:out.cells,
    more:out.truncated||count>window.bottom||columns>window.right};
}
export function readTextLines(text:string,q:DocumentQuery,offset:number,budget:number):AttachmentPage{
  const sel=checkedQuery(q),first=sel.page!,last=sel.through===first?first+39:sel.through!,out=new Excerpt(offset,budget);
  if(!text||text.includes('\0'))throw Error('文件格式无效');
  let row=0;
  for(const m of text.matchAll(/[^\r\n]*(?:\r\n|[\r\n]|$)/g)){
    if(!m[0])continue;
    row++;
    if(row>=first&&row<=last)out.append(m[0]);
  }
  return out.result('Line',row,first,last);
}
