// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AttachmentPage } from './chatAttachments';
import { cellWindow, column, DocumentQuery, inside } from './tableReader';

export interface TableCell { x:number; y:number; value:string; }
export interface PreviewCell { text:string; address:string; label:boolean; rowHeading:boolean; target:boolean; }
export interface PreviewRow { cells:PreviewCell[]; }

/** Android previews show surrounding cells. This never changes the exact range sent to read_file. */
export function tablePreviewQuery(query:DocumentQuery):DocumentQuery {
  if(!query.range)return query;
  const {left,top}=cellWindow(query);
  const last=column(Math.min(left+11,16384))+Math.min(top+29,1048576);
  return {...query,range:column(left)+top+':'+last};
}

export function followingTableAddress(range:string|undefined,through:number):string {
  const left=cellWindow({range}).left;
  return column(left)+(through+1);
}

export function tableRows(page:AttachmentPage,range?:string):PreviewRow[] {
  const window=cellWindow(tablePreviewQuery({range,page:page.page}));
  const rows=new Set<number>([window.top]),columns=new Set<number>([window.left]);
  const values=new Map<string,string>();
  // Use coordinates recorded by the readers. A quoted line like "B1=..." in
  // another cell is text and must never replace the real B1.
  for(const item of page.cells||[]){
    if(!inside(window,item.x,item.y))continue;
    rows.add(item.y);columns.add(item.x);
    values.set(column(item.x)+item.y,item.value);
  }
  const xs=[0,...Array.from(columns).sort((a,b)=>a-b)];
  return [0,...Array.from(rows).sort((a,b)=>a-b)].map(y=>({cells:xs.map(x=>{
    const address=column(x)+(y||''),label=x===0||y===0;
    return {address,label,text:label?address:values.get(address)||'',rowHeading:x===0,
      target:!!range&&x===window.left&&y===window.top};
  })}));
}
