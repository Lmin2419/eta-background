// SkillTransfer.kt and CharacterShareLink.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Format-specific callers enforce Android's byte budgets before decoding.
const alphabet='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
export function base64Url(bytes:Uint8Array):string{
  let encoded='';
  for(let i=0;i<bytes.length;i+=3){
    const a=bytes[i],b=bytes[i+1]||0,c=bytes[i+2]||0;
    encoded+=alphabet[a>>2]+alphabet[((a&3)<<4)|(b>>4)];
    if(i+1<bytes.length)encoded+=alphabet[((b&15)<<2)|(c>>6)];
    if(i+2<bytes.length)encoded+=alphabet[c&63];
  }
  return encoded;
}

export function readBase64Url(raw:string):Uint8Array|null{
  if(typeof raw!=='string'||raw.length%4===1)return null;
  const bytes=new Uint8Array(Math.floor(raw.length*3/4));
  let bits=0,pending=0,pos=0;
  for(const char of raw){
    const n=alphabet.indexOf(char);
    if(n<0)return null;
    pending=(pending<<6)|n;
    bits+=6;
    if(bits>=8){
      bits-=8;
      bytes[pos++]=pending>>bits;
      pending&=(1<<bits)-1;
    }
  }
  return base64Url(bytes)===raw?bytes:null;
}
