// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownContent.kt,
// StreamingMarkdown.kt and StaticMarkdown.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { MarkdownBlock, InlineSpan, MarkdownText, MarkdownDocument, MarkdownTable, MarkdownTableCell, defaultInlineStyle, plainText } from './markdownModel';
import { StreamingMarkdownState, MarkdownParseCancellation, markdownTarget, StreamingMarkdownTarget } from './streamingMarkdownState';
import { StreamingGfmSnapshot } from './streamingGfmParser';
import { EtaMarkdownDefaults } from '../tokens';
import { renderKey } from '../renderKey';
export interface RenderSpan { key:string; text:string; bold:boolean; italic:boolean; strike:boolean; code:boolean; url:string; visible:boolean; }
/**
 * ForEach identity for a span. ArkUI reuses the child whose key is unchanged and does not rebuild it,
 * so the key must change whenever anything the Span draws changes (text, visibility, style, link).
 * Keying by start offset alone left the first Span with its initial text and transparent color.
 */
function spanKey(span:Omit<RenderSpan,'key'>,start:number):string {
  return [start,span.visible?1:0,span.bold?1:0,span.italic?1:0,span.strike?1:0,span.code?1:0,span.url,span.text].join('|');
}
/** Keep the complete text in layout, changing only paint at grapheme boundaries. */
export function renderSpans(value:MarkdownText,visible=value.text.length):RenderSpan[] {
  const edges=new Set([0,value.text.length,Math.max(0,Math.min(visible,value.text.length))]);
  for(const span of value.spans){edges.add(span.start);edges.add(span.end);}
  const points=[...edges].filter(n=>n>=0&&n<=value.text.length).sort((a,b)=>a-b), result:RenderSpan[]=[];
  for(let i=1;i<points.length;i++){
    const start=points[i-1],end=points[i];if(start===end)continue;
    const active=value.spans.filter(s=>s.start<=start&&s.end>=end);
    const span={text:value.text.slice(start,end),bold:active.some(s=>s.kind==='bold'),italic:active.some(s=>s.kind==='italic'),strike:active.some(s=>s.kind==='strike'),code:active.some(s=>s.kind==='code'),url:active.find(s=>s.kind==='link')?.url||'',visible:start<visible};
    result.push({key:spanKey(span,start),...span});
  }
  return result;
}
/** Missing cells are padded at the same source offset. Give each displayed column its own identity
 * without changing the parser's UTF-16 offsets or any reveal keys. */
export function tableCellRenderKey(cell:MarkdownTableCell,column:number):string {
  return renderKey(String(cell.offset)+':'+String(column),cell);
}
/** Fixed Android TableColumns.kt @ bc970716. Preserve Kotlin trim and Java regex
 * ASCII `\d`/`\s` semantics; this is literal display classification, not number parsing. */
const tableEdgeWhitespace=/^[\u0009-\u000d\u001c-\u0020\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+|[\u0009-\u000d\u001c-\u0020\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000]+$/g;
const tableNumberAndUnit=/^[+−-]?[¥￥$€£]?[ \t\n\v\f\r]*[0-9][0-9,.]*(?:[ \t\n\v\f\r]*(?:[%％]|[a-zA-Z]+|元|万|亿|个|分钟|小时|天|秒|公里))?$/;
export function numericTableCell(value:string):boolean {
  const trimmed=value.replace(tableEdgeWhitespace,'');
  return tableNumberAndUnit.exec(trimmed)?.[0]===trimmed;
}
/** Numeric cells are end-aligned regardless of the declared column alignment.
 * Headers follow that rule only when every body row at this column is numeric. */
export function tableCellAlignment(table:MarkdownTable,cell:MarkdownTableCell,column:number,header:boolean):MarkdownTable['alignments'][number] {
  const numeric=header?table.rows.length>0&&table.rows.every(row=>numericTableCell(row[column]?.text.text??'')):numericTableCell(cell.text.text);
  return numeric?'End':table.alignments[column]??'Start';
}
/** Same min/max intrinsic columns and proportional expansion as MarkdownTableBlock. */
export function tableColumnWidths(intrinsic:number[],available:number):number[] {
  const widths=intrinsic.map(n=>Math.max(EtaMarkdownDefaults.TableMinColumnWidth,Math.min(EtaMarkdownDefaults.TableMaxColumnWidth,n)));
  const natural=widths.reduce((a,b)=>a+b,0);
  if(natural>0&&natural<available){const extra=available-natural;let assigned=0;return widths.map((n,i)=>{const share=i===widths.length-1?extra-assigned:Math.floor(extra*n/natural);assigned+=share;return n+share;});}
  return widths;
}
export class MarkdownRenderSession {
  readonly state=new StreamingMarkdownState();
  private cancellation=new MarkdownParseCancellation();
  private listeners=new Set<()=>void>();
  private target='';
  private finished=false;
  private disposed=false;
  private everStreaming=false;
  private manualThinking:boolean|null=null;
  constructor(parse?: (target:StreamingMarkdownTarget)=>Promise<StreamingGfmSnapshot>){
    const safeParse=parse?async (target:StreamingMarkdownTarget):Promise<StreamingGfmSnapshot>=>{
      try{return await parse(target);}catch(_){
        // A rejected platform task must not erase a received reply or kill the consumer.
        return new StreamingGfmSnapshot(target.content,target.content,!target.isStreaming,{blocks:[{kind:'paragraph',offset:0,text:plainText(target.content)}],revealKeys:new Set([0]),inlineStyle:target.style});
      }
    }:undefined;
    void this.state.parseUpdates(this.cancellation,safeParse,()=>this.listeners.forEach(l=>l()));}
  get document():MarkdownDocument {return this.state.snapshot?.document??{blocks:[],revealKeys:new Set(),inlineStyle:defaultInlineStyle};}
  // Ask the existing parser worker for the completed tail before the list
  // mounts. An attached stream owns its own target. Never replace it here.
  primeCompleted(content:string):boolean {
    if(this.state.snapshot?.completedDocumentFor(content))return true;
    if(!this.state.isAttachedToContent)this.update(content,false);
    return false;
  }
  update(content:string,streaming:boolean):void {
    if(this.disposed||(content===this.target&&!streaming===this.finished))return;
    if(streaming&&!this.everStreaming){this.everStreaming=true;if(this.state.isAttachedToContent)this.state.revealCoordinator.resumeAnimationsAfterCatchUp();}
    this.target=content;this.finished=!streaming;
    this.state.parseTargets.send(markdownTarget(content,streaming));
  }
  subscribe(listener:()=>void):()=>void {this.listeners.add(listener);return()=>this.listeners.delete(listener);}
  attach():void {this.state.attachContent();if(this.everStreaming)this.state.revealCoordinator.resumeAnimationsAfterCatchUp();}
  detach():void {this.state.detachContent();if(!this.state.isAttachedToContent)this.state.revealCoordinator.pauseAnimationsAndCatchUp();}
  thinkingExpanded(streaming:boolean):boolean {return this.manualThinking??streaming;}
  thinkingAutomatic():boolean {return this.manualThinking===null;}
  toggleThinking(streaming:boolean):void {const expanded=this.thinkingExpanded(streaming);this.manualThinking=(this.manualThinking===null&&expanded)||!expanded;}
  toggleWork(active:boolean):void {this.manualThinking=!this.thinkingExpanded(active);}
  dispose():void {this.disposed=true;this.cancellation.cancel();this.state.parseTargets.close();this.listeners.clear();}
}
/** Retained by the list owner, so virtualization does not replay a completed reveal. */
export class MarkdownRenderStore {
  private sessions=new Map<string,MarkdownRenderSession>();
  private parse?: (target:StreamingMarkdownTarget)=>Promise<StreamingGfmSnapshot>;
  private onBlocks?: (id:string,blocks:MarkdownBlock[])=>void;
  constructor(parse?: (target:StreamingMarkdownTarget)=>Promise<StreamingGfmSnapshot>,
    onBlocks?: (id:string,blocks:MarkdownBlock[])=>void){
    this.parse=parse;
    this.onBlocks=onBlocks;
  }
  get(id:string):MarkdownRenderSession {
    const existing=this.sessions.get(id);
    if(existing)return existing;
    const session=new MarkdownRenderSession(this.parse);
    if(this.onBlocks)session.subscribe(()=>this.onBlocks?.(id,session.document.blocks));
    this.sessions.set(id,session);
    return session;
  }
  retain(ids:Set<string>):void {for(const [id,s]of this.sessions)if(!ids.has(id)){s.dispose();this.sessions.delete(id);}}
  clear():void {this.retain(new Set());}
}
