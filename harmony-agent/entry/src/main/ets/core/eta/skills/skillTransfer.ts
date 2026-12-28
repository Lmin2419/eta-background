// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/skill/SkillTransfer.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// This is an offline file format, not a URL to open. Android uses unpadded base64url.
const prefix='etax://skill/v1#';
const alphabet='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_';
export const SKILL_LINK_BYTES=12*1024;
export const SKILL_LINK_LENGTH=prefix.length+SKILL_LINK_BYTES/3*4;

export function skillLink(bytes:Uint8Array):string|null{
  if(!bytes.length||bytes.length>SKILL_LINK_BYTES)return null;
  let encoded=prefix;
  for(let i=0;i<bytes.length;i+=3){
    const a=bytes[i],b=bytes[i+1]||0,c=bytes[i+2]||0;
    encoded+=alphabet[a>>2]+alphabet[((a&3)<<4)|(b>>4)];
    if(i+1<bytes.length)encoded+=alphabet[((b&15)<<2)|(c>>6)];
    if(i+2<bytes.length)encoded+=alphabet[c&63];
  }
  return encoded;
}

export function readSkillLink(text:string):Uint8Array|null{
  if(typeof text!=='string'||!text.startsWith(prefix)||text.length>SKILL_LINK_LENGTH)return null;
  const raw=text.slice(prefix.length);
  if(!raw||raw.length%4===1)return null;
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
  return skillLink(bytes)===text?bytes:null;
}
