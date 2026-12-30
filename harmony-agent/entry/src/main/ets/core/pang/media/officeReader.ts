// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/OfficeReader.kt,
// OfficeLimits.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DocumentIssue} from './documentIssue';
import {visitZipMembers} from '../../eta/skills/skillZip';
import type {AttachmentPage} from './chatAttachments';
import {DocumentQuery,checkedQuery,cellWindow,cell,column,inside,Excerpt} from './tableReader';

export interface OfficeCodec {
  decode(bytes:Uint8Array):string;
  inflateRaw(bytes:Uint8Array,expected:number):Promise<Uint8Array>;
}
type Parts=Map<string,string>;
type Attributes=Map<string,string>;
type Visit=(type:'open'|'close'|'text',name:string,values:Attributes)=>void;
const invalid=():never=>{throw new DocumentIssue('invalid');};
const unsafe=():never=>{throw new DocumentIssue('unsafe');};
const local=(name:string)=>name.substring(name.lastIndexOf(':')+1);
function unescapeXml(value:string):string{
  return value.replace(/&([^;<>&]{1,12});|&/g,(_match,key:string)=>{
    switch(key){
      case 'lt':return '<';case 'gt':return '>';case 'amp':return '&';case 'quot':return '"';case 'apos':return "'";
    }
    if(!key||!/^#(x[0-9a-fA-F]+|\d+)$/.test(key))return unsafe();
    const code=key[1]==='x'?parseInt(key.slice(2),16):Number(key.slice(1));
    if(!code||code>0x10ffff||code>=0xd800&&code<=0xdfff)return unsafe();
    return String.fromCodePoint(code);
  });
}
/** Event-only parser. No external resolution, styles, macros, embedded resources or formula evaluation. */
function xml(parts:Parts,path:string,visit:Visit):void{
  const input=parts.get(path)||invalid(),stack:string[]=[],empty=new Map<string,string>();
  let i=0,root=false;
  while(i<input.length){
    const start=input.indexOf('<',i);
    if(start!==i){
      const end=start===-1?input.length:start;
      if(end-i>1048576)unsafe();
      const value=input.slice(i,end);
      if(stack.length)visit('text',unescapeXml(value),empty);else if(value.trim())invalid();
      i=end;continue;
    }
    const skip=input.startsWith('<!--',i)?'-->':input.startsWith('<?',i)?'?>':input.startsWith('<![CDATA[',i)?']]>':'';
    if(skip){
      const end=input.indexOf(skip,i+2);
      if(end<0||end-i>1048576)unsafe();
      if(skip===']]>')visit('text',input.slice(i+9,end),empty);
      i=end+skip.length;continue;
    }
    const end=input.indexOf('>',i+1);
    if(end<0||end-i>1048576)unsafe();
    const tag=input.slice(i+1,end).trim();
    i=end+1;
    if(tag.startsWith('/')){
      const name=tag.slice(1);
      if(stack.pop()!==name)invalid();
      visit('close',local(name),empty);continue;
    }
    const opened=/^([a-zA-Z_][a-zA-Z0-9_.:-]*)/.exec(tag);
    if(!opened||stack.length>=96)unsafe();
    const name=opened![1],attributes=new Map<string,string>();
    if(!stack.length){if(root)invalid();root=true;}
    const pattern=/\s+([\w:.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/y;
    let pos=name.length;
    while(pos<tag.length){
      pattern.lastIndex=pos;const match=pattern.exec(tag);
      if(!match)break;
      attributes.set(local(match[1]),unescapeXml(match[2]??match[3]));
      pos=pattern.lastIndex;
    }
    const ending=tag.slice(pos).trim();
    if(ending!==''&&ending!=='/')invalid();
    visit('open',local(name),attributes);
    if(ending==='/')visit('close',local(name),empty);else stack.push(name);
  }
  if(!root||stack.length)invalid();
}
function relationships(parts:Parts,dir:string,name:string,folder:string):Attributes{
  const path=dir+'/_rels/'+name+'.xml.rels',links=new Map<string,string>();
  if(parts.has(path))xml(parts,path,(event,tag,attr)=>{
    if(event!=='open'||tag!=='Relationship'||attr.get('TargetMode')==='External')return;
    const raw=attr.get('Target')||'',id=attr.get('Id'),target=raw.startsWith('/'+dir+'/')?raw.slice(dir.length+2):raw;
    if(!target.startsWith(folder+'/')||!id)return;
    if(target.split('/').includes('..')||target.includes('\\')||links.size>=5000)unsafe();
    links.set(id,dir+'/'+target);
  });
  return links;
}
function word(parts:Parts,q:DocumentQuery,out:Excerpt):AttachmentPage{
  const first=q.page!,last=first===q.through?first+19:q.through!,outline:string[]=[];
  let paragraph=0,inside=false,title:string|null=null;
  const emit=(text:string)=>{
    if(paragraph>=first&&paragraph<=last)out.append(text);
    if(title!==null&&title.length<96)title+=text.slice(0,96-title.length);
  };
  xml(parts,'word/document.xml',(e,tag,attr)=>{
    if(e==='open'){
      if(tag==='p'){paragraph++;if(paragraph>first)emit('\n');emit('¶'+paragraph+' ');}
      else if(tag==='pStyle'&&/^heading/i.test(attr.get('val')||''))title='';
      else if(tag==='t')inside=true;
      else if(tag==='br'||tag==='cr')emit('\n');
      else if(tag==='tab')emit('\t');
    }else if(e==='close'){
      if(tag==='p'){if(title&&outline.length<24)outline.push(paragraph+' '+title);title=null;}
      if(tag==='t')inside=false;
    }else if(inside)emit(tag);
  });
  if(!paragraph)invalid();
  return {...out.result('Paragraph',paragraph,first,last),outline};
}
function slides(parts:Parts,q:DocumentQuery,out:Excerpt):AttachmentPage{
  const order=relationships(parts,'ppt','presentation','slides'),paths:string[]=[],outline:string[]=[];
  if(order.size&&parts.has('ppt/presentation.xml')){
    xml(parts,'ppt/presentation.xml',(e,tag,attr)=>{
      if(e==='open'&&tag==='sldId'){
        const path=order.get(attr.get('id')||'');if(path)paths.push(path);
        if(paths.length>5000)unsafe();
      }
    });
  }else{
    const number=(v:string)=>Number(v.slice('ppt/slides/slide'.length,-4));
    paths.push(...[...parts.keys()].filter(path=>/^ppt\/slides\/slide\d+\.xml$/.test(path)).sort((a,b)=>number(a)-number(b)));
  }
  if(!paths.length)invalid();
  paths.forEach((path,index)=>{
    const page=index+1,show=page>=q.page!&&page<=q.through!;
    if(!show&&index>=16)return;
    if(show)out.append('P'+page+'\n');
    let active=false,first='',done=false;
    xml(parts,path,(e,tag)=>{
      if(e==='open'&&tag==='t')active=true;
      if(e==='close'&&tag==='t')active=false;
      if(e==='close'&&tag==='p'){if(show)out.append('\n');if(first.trim())done=true;}
      if(e==='text'&&active){
        if(show)out.append(tag);
        if(!done&&first.length<80)first+=tag.slice(0,80-first.length);
      }
    });
    if(first.trim())outline.push(page+' '+first);
  });
  return {...out.result('Slide',paths.length,q.page!,q.through!),outline};
}
interface Cell {id:string;type:string;text:string;formula:boolean;}
function spreadsheet(parts:Parts,q:DocumentQuery,out:Excerpt):AttachmentPage{
  const links=relationships(parts,'xl','workbook','worksheets'),sheets=new Map<string,string>();
  xml(parts,'xl/workbook.xml',(e,tag,attr)=>{
    if(e!=='open'||tag!=='sheet')return;
    const name=attr.get('name')||invalid();
    if(sheets.has(name))unsafe();
    if(name.length>128||sheets.size>=5000)throw new DocumentIssue('large');
    sheets.set(name,links.get(attr.get('id')||'')||'xl/worksheets/sheet'+(sheets.size+1)+'.xml');
  });
  if(q.sheet&&!sheets.has(q.sheet))throw new DocumentIssue('range');
  const sheet=q.sheet||[...sheets.keys()][0],path=sheets.get(sheet)||invalid();
  const w=cellWindow(q),cells:Cell[]=[],merged:string[]=[];
  let row=0,col=0,rows=0,columns=0,active:Cell|undefined,insideValue=false,chars=0,limited=false;
  xml(parts,path,(e,tag,attr)=>{
    if(e==='open'){
      if(tag==='row'){
        row=Number(attr.get('r')||row+1);col=0;if(!Number.isSafeInteger(row)||row<1||row>1048576)invalid();rows=Math.max(rows,row);
      }else if(tag==='c'){
        const id=attr.get('r')||column(col+1)+row,[x,y]=cell(id);
        col=x;rows=Math.max(rows,y);columns=Math.max(columns,x);
        if(inside(w,x,y)){
          // Android keeps the captured cells while parsing the rest of the worksheet.
          if(cells.length>=2048||chars>128000){limited=true;active=undefined;}
          else {active={id,type:attr.get('t')||'',text:'',formula:false};cells.push(active);}
        }
      }else if(tag==='v'||tag==='t')insideValue=true;
      else if(tag==='f'&&active)active.formula=true;
      else if(tag==='mergeCell'&&merged.length<64){
        const ref=attr.get('ref')||invalid(),area=cellWindow({range:ref});
        if(area.left<=w.right&&area.right>=w.left&&area.top<=w.bottom&&area.bottom>=w.top)merged.push(ref);
      }
    }else if(e==='close'){
      if(tag==='v'||tag==='t')insideValue=false;
      if(tag==='c')active=undefined;
    }else if(insideValue&&active){
      if(active.text.length+tag.length>65536)throw new DocumentIssue('large');
      chars+=tag.length;active.text+=tag;
    }
  });
  const shared=new Map<number,string>();
  for(const item of cells)if(item.type==='s'){
    if(!/^\d+$/.test(item.text))invalid();shared.set(Number(item.text),'');
  }
  if(shared.size){
    let index=-1,insideText=false;
    xml(parts,'xl/sharedStrings.xml',(e,tag)=>{
      if(e==='open'&&tag==='si')index++;
      if(e==='open'&&tag==='t')insideText=true;
      if(e==='close'&&tag==='t')insideText=false;
      if(e==='text'&&insideText&&shared.has(index)){
        chars+=tag.length;if(chars>512000)throw new DocumentIssue('large');
        shared.set(index,shared.get(index)+tag);
      }
    });
    if([...shared.keys()].some(key=>key>index))invalid();
  }
  for(const item of cells){
    const value=item.type==='s'?shared.get(Number(item.text)):item.type==='b'?(item.text==='1'?'TRUE':'FALSE'):item.text;
    const [x,y]=cell(item.id);
    out.startCell(item.id,x,y);
    out.append(item.formula&&!value?'[no cached value]':value||'');
    out.finishCell();
  }
  return {...out.result('Row',rows,w.top,w.bottom),sheet,outline:[...sheets.keys()].slice(0,64),columns,merged,cells:out.cells,
    more:limited||out.truncated||rows>w.bottom||columns>w.right};
}

export async function readOffice(bytes:Uint8Array,ext:string,query:DocumentQuery,offset:number,budget:number,codec:OfficeCodec):Promise<AttachmentPage>{
  if(bytes[0]===0xd0&&bytes[1]===0xcf)throw new DocumentIssue('encrypted');
  if(!['docx','pptx','xlsx'].includes(ext))invalid();
  const q=checkedQuery(query),out=new Excerpt(offset,budget),parts:Parts=new Map<string,string>();
  await visitZipMembers(bytes,b=>codec.decode(b),(input,size)=>codec.inflateRaw(input,size),
    {maxEntries:5000,maxArchiveBytes:50*1024*1024,maxExtractedBytes:200*1024*1024,maxSingleFileBytes:200*1024*1024,maxPathDepth:96,maxSkillFileBytes:0},
    ()=>false,async()=>{},async(path,directory,data)=>{
      if(path.length>1024||path.includes(':'))unsafe();
      if(directory||!(/\.(?:xml|rels)$/i.test(path)))return;
      const text=codec.decode(data);
      if(/<!DOCTYPE|<!ENTITY|\0/i.test(text))unsafe();
      if(/^(word\/document\.xml|ppt\/(?:presentation\.xml|_rels\/presentation\.xml\.rels|slides\/[^/]+\.xml)|xl\/(?:workbook\.xml|_rels\/workbook\.xml\.rels|sharedStrings\.xml|worksheets\/[^/]+\.xml))$/.test(path))parts.set(path,text);
    });
  return ext==='docx'?word(parts,q,out):ext==='pptx'?slides(parts,q,out):spreadsheet(parts,q,out);
}
