// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{Artifact,ArtifactWebActivity}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface WebArtifact {kind:string;body:string;title:string}
export const CARD_LIMIT=320000; // Android Artifact.read and CardPolicy.LIMIT, in UTF-16 units.

/** Only completed, explicitly labelled HTML and SVG fences. No URL or clipboard input. */
export function webArtifact(language:string|null,source:string):WebArtifact|null{
  if(!source||source.length>CARD_LIMIT)return null;
  const label=(language||'').trim().toLowerCase();
  const body=source.trim();
  if(label==='html'||label==='htm'){
    if(!/^(?:<!doctype\s+html\s*>\s*)?<html(?:\s|>)/i.test(body)||!/<\/html>$/i.test(body))return null;
  }else if(label==='svg'){
    if(!/^<svg[ >\n\t]/i.test(body)||!/<\/svg>$/i.test(body))return null;
  }else return null;
  const title=/<title\b[^>]*>([^<]{1,180})<\/title\s*>/i.exec(body)?.[1].trim().slice(0,64)||'';
  return {kind:label==='svg'?'svg':'html',body,title};
}

/** Only inline scripts and inline styles from this one document are allowed.
 * The data: document has an opaque origin. Native checks also apply if content ignores or replaces the meta tag. */
export const CARD_POLICY="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; "+
  "img-src data:; media-src 'none'; connect-src 'none'; object-src 'none'; frame-src 'none'; "+
  "form-action 'none'; base-uri 'none'; worker-src 'none'; font-src 'none'; manifest-src 'none'";
export function cardPage(language:string,body:string):string{
  const item=webArtifact(language,body);
  if(!item)throw Error('Invalid preview document');
  return '<!doctype html><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="'+CARD_POLICY+'">'+
    '<meta name="referrer" content="no-referrer"><meta name="viewport" content="width=device-width, initial-scale=1">'+item.body;
}

/** A host lacking the isolation callbacks may display only the literal source.
 * Keep the content out of all URL, tag, attribute and script contexts. */
export function readOnlyCardPage(language:string,body:string):string{
  const item=webArtifact(language,body);
  if(!item)throw Error('Invalid preview document');
  const source=item.body.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
  return '<!doctype html><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" '+
    'content="default-src \'none\'; base-uri \'none\'; form-action \'none\'">'+
    '<meta name="viewport" content="width=device-width, initial-scale=1"><pre wrap>'+source+'</pre>';
}

/** ArkWeb can report the first document through both navigation and resource callbacks.
 * Track each independently. Neither callback can authorize a different data: payload. */
export class LocalCardDocument {
  private navigation=true;
  private resource=true;
  private initial:string;
  constructor(encoded:string){this.initial='data:text/html;base64,'+encoded;}
  get url():string{return this.initial;}
  close():void{this.navigation=false;this.resource=false;this.initial='';}
  consume(url:string,main:boolean,method:string,gesture:boolean,redirect:boolean,resource:boolean):boolean{
    if(!main||method!=='GET'||gesture||redirect||url!==this.initial)return false;
    if(resource){
      if(!this.resource)return false;
      this.resource=false;
    }else{
      if(!this.navigation)return false;
      this.navigation=false;
    }
    return true;
  }
}

/** Display a confirmation only for a deliberate main-frame HTTP(S) link. */
export function externalCardLink(url:string,main:boolean,gesture:boolean,redirect:boolean):boolean{
  if(!main||!gesture||redirect||url.length>2048||/[\s\\\u0000-\u001f\u007f-\u009f]/.test(url))return false;
  const match=/^https?:\/\/([a-zA-Z0-9.-]+)(?::([0-9]{1,5}))?(?:[/?#][^\s]*)?$/.exec(url);
  if(!match)return false;
  const port=Number(match[2]||'443');
  return port>0&&port<=65535&&match[1].split('.').every(label=>/^[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?$/.test(label));
}

// Use the same UTF-8 byte stream on every host. Some ArkWeb embedders expose
// TextEncoder and Base64Helper but do not implement their conversions.
// Chunk boundaries carry incomplete base64 triples, never split surrogate pairs.
const base64Alphabet='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
export async function encodeCardPage(page:string,active:()=>boolean):Promise<string>{
  if(!page)throw Error('EMPTY_DOCUMENT');
  const chunks:string[]=[];
  let part='',pending=0,count=0;
  const append=(byte:number):void=>{
    pending=(pending<<8)|byte;
    if(++count<3)return;
    part+=base64Alphabet[pending>>>18]+base64Alphabet[(pending>>>12)&63]+
      base64Alphabet[(pending>>>6)&63]+base64Alphabet[pending&63];
    pending=0;count=0;
  };
  for(let i=0;i<page.length;){
    if(i)await new Promise<void>(resolve=>setTimeout(resolve,0));
    if(!active())return '';
    const end=Math.min(page.length,i+8192);
    while(i<end){
      let cp=page.codePointAt(i++)!;
      if(cp>0xffff)i++;
      else if(cp>=0xd800&&cp<=0xdfff)cp=0xfffd;
      if(cp<128)append(cp);
      else if(cp<2048){append(192|(cp>>6));append(128|(cp&63));}
      else if(cp<65536){append(224|(cp>>12));append(128|((cp>>6)&63));append(128|(cp&63));}
      else{
        append(240|(cp>>18));append(128|((cp>>12)&63));
        append(128|((cp>>6)&63));append(128|(cp&63));
      }
    }
    chunks.push(part);part='';
  }
  if(count===1)chunks.push(base64Alphabet[pending>>2]+base64Alphabet[(pending&3)<<4]+'==');
  if(count===2)chunks.push(base64Alphabet[pending>>10]+base64Alphabet[(pending>>4)&63]+base64Alphabet[(pending&15)<<2]+'=');
  return chunks.join('');
}
