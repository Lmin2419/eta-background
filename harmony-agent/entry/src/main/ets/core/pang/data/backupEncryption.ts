// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/EtaBackupEncryption.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Tink AesGcmHkdfStreaming envelope. All cryptographic operations use the OS provider.
export interface BackupCrypto {
  random(length:number):Promise<Uint8Array>;
  derive(password:string,salt:Uint8Array,streamSalt:Uint8Array,info:Uint8Array):Promise<Uint8Array>;
  segment(key:Uint8Array,nonce:Uint8Array,input:Uint8Array,encrypt:boolean):Promise<Uint8Array>;
}
const HEADER=25, STREAM=40, TAG=16, SEGMENT=1024*1024;
const SIGNATURE=[69,84,65,66,65,67,75,33];
export function isEncryptedBackup(data:Uint8Array):boolean {
  return SIGNATURE.every((b,i)=>data[i]===b);
}
function nonce(header:Uint8Array,index:number,last:boolean):Uint8Array {
  const iv=new Uint8Array(12);
  iv.set(header.subarray(HEADER+33,HEADER+STREAM));
  new DataView(iv.buffer).setUint32(7,index,false);
  iv[11]=last?1:0;
  return iv;
}
export async function encryptBackup(plain:Uint8Array,password:string,crypto:BackupCrypto):Promise<Uint8Array>{
  if(!password||!plain.length)throw Error('INVALID_BACKUP');
  const count=Math.ceil((plain.length+STREAM)/(SEGMENT-TAG));
  const out=new Uint8Array(HEADER+STREAM+plain.length+count*TAG);
  out.set(SIGNATURE);out[8]=1;out.set(await crypto.random(16),9);
  out[HEADER]=STREAM;out.set(await crypto.random(39),HEADER+1);
  const key=await crypto.derive(password,out.slice(9,HEADER),out.slice(HEADER+1,HEADER+33),out.slice(0,HEADER));
  try{
    let offset=0,start=HEADER+STREAM;
    for(let index=0;index<count;index++){
      const end=Math.min(plain.length,offset+SEGMENT-TAG-(index===0?STREAM:0));
      const sealed=await crypto.segment(key,nonce(out,index,index===count-1),plain.slice(offset,end),true);
      if(sealed.length!==end-offset+TAG)throw Error('INVALID_BACKUP');
      out.set(sealed,start);offset=end;start+=sealed.length;
    }
    return out;
  }finally{key.fill(0);}
}

export async function decryptBackup(data:Uint8Array,password:string,crypto:BackupCrypto):Promise<Uint8Array>{
  if(!isEncryptedBackup(data)||!password||data.length<=HEADER+STREAM+TAG||data[8]!==1||data[HEADER]!==STREAM)throw Error('INVALID_BACKUP');
  const count=Math.ceil((data.length-HEADER)/SEGMENT);
  const plain=new Uint8Array(data.length-HEADER-STREAM-count*TAG);
  const key=await crypto.derive(password,data.slice(9,HEADER),data.slice(HEADER+1,HEADER+33),data.slice(0,HEADER));
  try{
    let offset=0,start=HEADER+STREAM;
    for(let index=0;index<count;index++){
      const end=Math.min(data.length,HEADER+(index+1)*SEGMENT);
      if(end-start<=TAG)throw Error('INVALID_BACKUP');
      const opened=await crypto.segment(key,nonce(data,index,index===count-1),data.slice(start,end),false);
      if(opened.length!==end-start-TAG)throw Error('INVALID_BACKUP');
      plain.set(opened,offset);opened.fill(0);
      offset+=opened.length;start=end;
    }
    return plain;
  }catch(error){plain.fill(0);throw error;}finally{key.fill(0);}
}
