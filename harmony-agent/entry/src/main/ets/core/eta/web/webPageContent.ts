// Ported from agent/web/{WebPageContent,HtmlPageContent,WebPageLinks,WebReadQuality}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// This reader never loads a link, executes a page script or installs a WebView.
export interface WebPageLink {id:number;text:string;url:string}
export interface WebPageDocument {
  url:string;title:string|null;content:string;contentType:string;format:string;links:WebPageLink[];
  truncated:boolean;truncationReasons:string[];linksTruncated:boolean;titleTruncated:boolean;
}
export interface WebPage {
  offsetChars:number;nextOffsetChars:number;totalChars:number;content:string;hasMore:boolean;sourceTruncated:boolean;
}
const MAX_INPUT=512000,MAX_CONTENT=200000,MAX_LINKS=200,MAX_LINK_SIZE=24000;
function splitPair(text:string,end:number):boolean{
  return end>0&&end<text.length&&/[\ud800-\udbff]/.test(text[end-1])&&/[\udc00-\udfff]/.test(text[end]);
}
export function prefix(text:string,size:number):string{return text.slice(0,splitPair(text,size)?size-1:size);}
function collapsed(text:string):string{return text.replace(/\s+/g,' ').trim();}
function decode(text:string):string{
  const entities:Record<string,string>={amp:'&',lt:'<',gt:'>',quot:'"',apos:"'",nbsp:' ',ndash:'–',mdash:'—',hellip:'…',copy:'©'};
  return text.replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi,(raw:string,name:string)=>{
    if(name[0]!=='#')return entities[name.toLowerCase()]??raw;
    const code=name[1].toLowerCase()==='x'?parseInt(name.slice(2),16):Number(name.slice(1));
    return code>0&&code<=0x10ffff&&(code<0xd800||code>0xdfff)?String.fromCodePoint(code):'�';
  });
}
export function resolveLink(base:string,value:string):string{
  if(!value||/[\s\x00-\x1f\x7f-\x9f\\]/.test(value))return '';
  if(/^[a-z][\w+.-]*:/i.test(value))return /^https?:\/\/[^/?#]+/i.test(value)?value:'';
  const root=/^(https?:)\/\/([^/?#]+)([^?#]*)/i.exec(base);
  if(!root)return '';
  if(value.startsWith('//'))return root[1]+value;
  if(value.startsWith('#'))return base.split('#')[0]+value;
  if(value.startsWith('?'))return root[0]+value;
  const path=value.split(/[?#]/)[0],suffix=value.slice(path.length);
  const segments=(path.startsWith('/')?'':root[3].replace(/[^/]*$/,'')).split('/').filter(Boolean);
  for(const part of path.split('/')){
    if(part==='..')segments.pop();
    else if(part&&part!=='.')segments.push(part);
  }
  return root[1]+'//'+root[2]+'/'+segments.join('/')+(segments.length&&path.endsWith('/')?'/':'')+suffix;
}
class Links {
  items:WebPageLink[]=[];
  truncated=false;
  private chars=0;
  private found=new Map<string,WebPageLink>();
  add(url:string,label:string):number{
    if(!/^https?:\/\/[^/?#]+/i.test(url)||/[\s\x00-\x1f\x7f-\x9f\\]/.test(url))return 0;
    const previous=this.found.get(url);
    if(previous)return previous.id;
    const text=prefix(collapsed(label)||url,200);
    if(url.length>4096||this.items.length>=MAX_LINKS||this.chars+url.length+text.length>MAX_LINK_SIZE){
      this.truncated=true;return 0;
    }
    const row={id:this.items.length+1,text,url};
    this.items.push(row);this.found.set(url,row);this.chars+=text.length+url.length;
    return row.id;
  }
  plain(value:string,check:()=>void):void{
    const pattern=/https?:\/\/[^\s<>"，。；！、\x00-\x1f]+/gi;
    for(let found=pattern.exec(value);found&&!this.truncated;found=pattern.exec(value)){
      check();
      let url=found[0].replace(/[.,;!。；，！]+$/,'');
      for(const pair of ['()','[]','{}']){
        let extra=url.split(pair[1]).length-url.split(pair[0]).length;
        while(extra-->0&&url.endsWith(pair[1]))url=url.slice(0,-1);
      }
      this.add(url,url);
    }
  }
}
const blocks=new Set('p div section article main h1 h2 h3 h4 h5 h6 blockquote pre figure table'.split(' '));
const lines=new Set('li ul ol tr dl dt dd figcaption hr br'.split(' '));
const noise=new Set('script style noscript template iframe object embed svg canvas nav aside form button input select textarea head title'.split(' '));
const single=new Set('area base br col embed hr img input link meta param source track wbr'.split(' '));
interface Mark {name:string;attrs:Map<string,string>;end:boolean;text:string}
interface ElementFrame {name:string;hidden:boolean;node:Mark;start:number}
function attributes(source:string):Map<string,string>{
  const values=new Map<string,string>(),pattern=/([^\s=/>]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+)))?/g;
  for(let m=pattern.exec(source);m;m=pattern.exec(source))values.set(m[1].toLowerCase(),decode(m[2]??m[3]??m[4]??''));
  return values;
}
function html(text:string,url:string,links:Links,check:()=>void):{title:string;content:string;cut:boolean}{
  const marks:Mark[]=[],stack:ElementFrame[]=[];
  let base=url,title='',meta='',heading='',main=-1,article=-1,mainEnd=-1,articleEnd=-1;
  const html=text.replace(/<!--[\s\S]*?(?:-->|$)/g,'').replace(/<(script|style)\b[^>]*>[\s\S]*?(?:<\/\1\s*>|$)/gi,'');
  const tokens=/<\/?[a-zA-Z][^<>]*>|<![^<>]*>|[^<]+|</g;
  function pop():void{
    const frame=stack.pop()!;
    if(frame.hidden)return;
    marks.push({...frame.node,end:true});
    if(frame.start===main)mainEnd=marks.length;
    if(frame.start===article)articleEnd=marks.length;
  }
  for(let m=tokens.exec(html);m;m=tokens.exec(html)){
    check();
    const raw=m[0],tag=/^<(\/?)([\w:-]+)/.exec(raw);
    if(raw.startsWith('<!'))continue;
    const parent=stack[stack.length-1];
    if(!tag){
      if(parent?.name==='title')title+=decode(raw);
      if(!parent?.hidden)marks.push({name:'',attrs:new Map(),end:false,text:decode(raw)});
      continue;
    }
    const name=tag[2].toLowerCase();
    if(tag[1]){
      let pos=stack.length-1;
      while(pos>=0&&stack[pos].name!==name)pos--;
      if(pos>=0)while(stack.length>pos)pop();
      continue;
    }
    const attrs=attributes(raw.slice(tag[0].length));
    if(name==='base')base=resolveLink(url,attrs.get('href')||'')||base;
    if(name==='meta'&&attrs.get('property')==='og:title')meta=attrs.get('content')||'';
    const role=attrs.get('role')||'';
    const hidden=parent?.hidden===true||noise.has(name)||attrs.has('hidden')||attrs.get('aria-hidden')==='true'||
      ['navigation','banner','complementary'].includes(role)||(!parent||parent.name==='body')&&['header','footer'].includes(name);
    const node={name,attrs,end:false,text:''};
    const start=marks.length;
    if(!hidden){
      if((name==='main'||role==='main')&&main===-1)main=start;
      if(name==='article'&&article===-1)article=start;
      marks.push(node);
    }
    if(!single.has(name)&&!raw.endsWith('/>'))stack.push({name,hidden,node,start});
  }
  while(stack.length)pop();
  const visible=(first:number,last:number):boolean=>first>=0&&marks.slice(first,last).some(node=>node.text.trim());
  const selected=visible(main,mainEnd)?marks.slice(main,mainEnd):visible(article,articleEnd)?marks.slice(article,articleEnd):marks;
  let body='',pre=0,space=false,cut=false,anchor=-1,inHeading=false;
  function append(s:string):void{
    if(cut)return;
    const part=prefix(s,MAX_CONTENT-body.length);
    body+=part;cut=part.length<s.length;
  }
  for(const node of selected){
    check();
    const tag=node.name,attrs=node.attrs;
    if(!tag){
      if(inHeading)heading+=node.text;
      if(pre)append(node.text);
      else if(!cut){
        const value=collapsed(node.text);
        if(value){
          if((space||/^\s/.test(node.text))&&body&&!/\s$/.test(body))append(' ');
          append(value);
        }
        space=/\s$/.test(node.text);
      }
      continue;
    }
    if(tag==='h1')inHeading=!node.end&&!heading;
    if(tag==='a'){
      if(!node.end)anchor=body.length;
      else if(anchor>=0){
        const label=body.slice(anchor).trim()||attrs.get('aria-label')||attrs.get('title')||'';
        const id=links.add(resolveLink(base,attrs.get('href')||''),label);
        if(id)append(' ['+id+']');
        anchor=-1;
      }
    }
    if(tag==='pre')pre+=node.end?-1:1;
    if(node.end&&(tag==='td'||tag==='th'))append(' | ');
    if(!cut&&(blocks.has(tag)||lines.has(tag))){
      space=false;
      if(/[ \t]$/.test(body))body=body.replace(/[ \t]+$/,'');
      if(body&&!body.endsWith('\n')&&body.length<MAX_CONTENT)body+='\n';
      if(body&&blocks.has(tag)&&!body.endsWith('\n\n')&&body.length<MAX_CONTENT)body+='\n';
    }
    if(tag==='li'&&!node.end)append('- ');
    if(tag==='img'&&attrs.get('alt'))append('[图片：'+attrs.get('alt')+']');
  }
  return {title:collapsed(title)||collapsed(meta)||collapsed(heading),content:body.replace(/^[\r\n]+|[\r\n]+$/g,''),cut};
}
export function extractWebPage(text:string,type:string,url:string,sourceTruncated=false,check:()=>void=()=>{}):WebPageDocument{
  check();
  const contentType=type.split(';')[0].trim().toLowerCase();
  const format=['text/html','application/xhtml+xml'].includes(contentType)?'html':
    ['text/markdown','text/x-markdown'].includes(contentType)?'markdown':
    contentType==='application/json'||/^application\/.+\+json$/.test(contentType)?'json':contentType.startsWith('text/')?'text':'';
  if(!format)throw Error('UNSUPPORTED_CONTENT_TYPE');
  const input=prefix(text,MAX_INPUT),links=new Links();
  const reasons:string[]=[];
  if(sourceTruncated)reasons.push('source_limit');
  if(input.length<text.length)reasons.push('input_limit');
  let title='',content=prefix(input,MAX_CONTENT),truncated=content.length<input.length;
  if(format==='html'){
    const page=html(input,url,links,check);
    title=page.title;content=page.content;truncated=page.cut;
  }else links.plain(content,check);
  check();
  if(truncated)reasons.push('content_limit');
  return {url,title:prefix(title,512)||null,content,contentType,format,links:links.items,truncated:reasons.length>0,
    truncationReasons:reasons,linksTruncated:links.truncated,titleTruncated:title.length>512};
}
export function webPage(doc:WebPageDocument,offset=0,max=16000):WebPage{
  const total=doc.content.length;
  if(!Number.isSafeInteger(offset)||!Number.isSafeInteger(max)||offset<0||offset>total||max<1)throw Error('INVALID_CONTENT_RANGE');
  if(splitPair(doc.content,offset))throw Error('INVALID_CONTENT_OFFSET');
  const limit=Math.min(offset+Math.min(max,16000),total);
  const end=splitPair(doc.content,limit)?limit-1:limit;
  if(offset===end&&offset<total)throw Error('CONTENT_PAGE_TOO_SMALL');
  return {offsetChars:offset,nextOffsetChars:end,totalChars:total,content:doc.content.slice(offset,end),hasMore:end<total,sourceTruncated:doc.truncated};
}
