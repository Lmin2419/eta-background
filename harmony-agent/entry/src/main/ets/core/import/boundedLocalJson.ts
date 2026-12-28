// Bounded selected local JSON parsing for previews; no I/O, side effects, or input in errors.
const MAX_DEPTH=48;
function invalid():never{throw Error('Invalid local JSON preview');}

/** Count UTF-8 bytes without allocating a second document. Unpaired surrogates
 * use the same replacement length as UTF-8 encoders. */
export function exceedsLocalJsonByteLimit(raw:string,max:number):boolean {
  if(raw.length>max)return true;
  let bytes=0;
  for(let i=0;i<raw.length;i++){
    const code=raw.charCodeAt(i);
    if(code<128)bytes++;
    else if(code<2048)bytes+=2;
    else if(code>=0xd800&&code<=0xdbff&&i+1<raw.length){
      const next=raw.charCodeAt(i+1);
      if(next>=0xdc00&&next<=0xdfff){i++;bytes+=4;}else bytes+=3;
    }else bytes+=3;
    if(bytes>max)return true;
  }
  return false;
}

/** JSON.parse silently accepts duplicate keys. The bounded scanner checks nesting,
 * token count, normalized keys (including escaped aliases), and grammar first. */
export function parseBoundedLocalJson(raw:string,maxValues:number,maxDepth=MAX_DEPTH):unknown {
  let i=raw.charCodeAt(0)===0xfeff?1:0;const start=i;let nodes=0;
  function ws():void{while(i<raw.length&&/[ \r\n\t]/.test(raw[i]))i++;}
  function stringToken():string {
    if(raw[i]!=='"')return invalid();const begin=i++;
    while(i<raw.length){
      const code=raw.charCodeAt(i++);
      if(code===34)return raw.slice(begin,i);
      if(code<32)return invalid();
      if(code===92){if(i>=raw.length)return invalid();i++;}
    }
    return invalid();
  }
  function value(depth:number):void{
    ws();if(++nodes>maxValues||depth>maxDepth||i>=raw.length)return invalid();
    const c=raw[i];
    if(c==='{'){
      i++;ws();if(raw[i]==='}'){i++;return;}
      const keys=new Set<string>();
      while(i<raw.length){
        ws();const key:unknown=JSON.parse(stringToken());
        if(typeof key!=='string'||keys.has(key))return invalid();keys.add(key);
        ws();if(raw[i++]!==':')return invalid();value(depth+1);ws();
        if(raw[i]==='}'){i++;return;}if(raw[i++]!==',')return invalid();
      }
      return invalid();
    }
    if(c==='['){
      i++;ws();if(raw[i]===']'){i++;return;}
      while(i<raw.length){value(depth+1);ws();if(raw[i]===']'){i++;return;}if(raw[i++]!==',')return invalid();}
      return invalid();
    }
    if(c==='"'){stringToken();return;}
    for(const literal of ['true','false','null'])if(raw.startsWith(literal,i)){i+=literal.length;return;}
    const begin=i;while(i<raw.length&&/[0-9eE+.\-]/.test(raw[i]))i++;
    if(i===begin)return invalid();
  }
  value(0);ws();if(i!==raw.length)return invalid();
  return JSON.parse(raw.slice(start));
}
