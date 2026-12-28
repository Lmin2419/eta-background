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
export const MAX_BACKUP_BYTES=512*1024*1024; // EtaBackupJsonStreams.MAX_BACKUP_BYTES, after decryption
export interface BackupSource {
  length:number;
  read(offset:number,count:number):Promise<Uint8Array>;
}
export function encryptedBackupSize(plain:number):number{
  return plain+HEADER+STREAM+Math.ceil((plain+STREAM)/(SEGMENT-TAG))*TAG;
}
async function exact(source:BackupSource,offset:number,size:number):Promise<Uint8Array>{
  const bytes=await source.read(offset,size);
  if(bytes.length!==size)throw Error('BACKUP_READ');
  return bytes;
}

/** A chunk may be used only for private staging. The caller must discard its
 * stage on any error, including a missing or invalid final authentication tag. */
export async function readBackup(source:BackupSource,password:string,crypto:BackupCrypto,
    consume:(chunk:Uint8Array)=>Promise<void>):Promise<void>{
  const size=source.length;
  if(!Number.isSafeInteger(size)||size<=0||size>encryptedBackupSize(MAX_BACKUP_BYTES))throw Error('BACKUP_SIZE');
  const header=await exact(source,0,Math.min(size,HEADER+STREAM));
  if(!isEncryptedBackup(header)){
    if(size>MAX_BACKUP_BYTES)throw Error('BACKUP_SIZE');
    if(password)throw Error('BACKUP_CHANGED');
    for(let offset=0;offset<size;offset+=SEGMENT){
      const chunk=await exact(source,offset,Math.min(size-offset,SEGMENT));
      try{await consume(chunk);}finally{chunk.fill(0);}
    }
    return;
  }
  if(!password||size<=HEADER+STREAM+TAG||header[8]!==1||header[HEADER]!==STREAM)throw Error('INVALID_BACKUP');
  const count=Math.ceil((size-HEADER)/SEGMENT);
  const key=await crypto.derive(password,header.slice(9,HEADER),header.slice(HEADER+1,HEADER+33),header.slice(0,HEADER));
  try{
    let start=HEADER+STREAM;
    for(let index=0;index<count;index++){
      const end=Math.min(size,HEADER+(index+1)*SEGMENT);
      if(end-start<=TAG)throw Error('INVALID_BACKUP');
      const raw=await exact(source,start,end-start);
      // Keep filesystem and staging errors distinct from authentication errors.
      let opened:Uint8Array;
      try{opened=await crypto.segment(key,nonce(header,index,index===count-1),raw,false);}
      catch(error){
        if(error instanceof Error&&error.message==='BACKUP_CRYPTO_UNAVAILABLE')throw error;
        throw Error('BACKUP_UNLOCK');
      }
      try{
        if(opened.length!==end-start-TAG)throw Error('INVALID_BACKUP');
        await consume(opened);
      }finally{opened.fill(0);}
      start=end;
    }
  }finally{key.fill(0);}
}

export async function decryptBackup(data:Uint8Array,password:string,crypto:BackupCrypto):Promise<Uint8Array>{
  if(!isEncryptedBackup(data)||data.length<=HEADER+STREAM+TAG||data.length>encryptedBackupSize(MAX_BACKUP_BYTES))throw Error('INVALID_BACKUP');
  const plain=new Uint8Array(data.length-HEADER-STREAM-Math.ceil((data.length-HEADER)/SEGMENT)*TAG);
  let offset=0;
  try{
    await readBackup({length:data.length,read:async(at,n)=>data.slice(at,at+n)},password,crypto,async bytes=>{
      plain.set(bytes,offset);offset+=bytes.length;
    });
    return plain;
  }catch(error){plain.fill(0);throw error;}
}

/** The input is an already staged JSON file. Determine the authenticated last
 * segment from its exact size, including the smaller first Tink segment. */
export async function writeBackup(source:BackupSource,password:string,crypto:BackupCrypto,
    emit:(bytes:Uint8Array)=>Promise<void>):Promise<void>{
  const size=source.length;
  if(!Number.isSafeInteger(size)||size<=0||size>MAX_BACKUP_BYTES)throw Error('BACKUP_SIZE');
  if(!password){
    for(let offset=0;offset<size;offset+=SEGMENT){
      const chunk=await exact(source,offset,Math.min(size-offset,SEGMENT));
      try{await emit(chunk);}finally{chunk.fill(0);}
    }
    return;
  }
  const header=new Uint8Array(HEADER+STREAM);
  header.set(SIGNATURE);header[8]=1;header.set(await crypto.random(16),9);
  header[HEADER]=STREAM;header.set(await crypto.random(STREAM-1),HEADER+1);
  const key=await crypto.derive(password,header.slice(9,HEADER),header.slice(HEADER+1,HEADER+33),header.slice(0,HEADER));
  try{
    await emit(header);
    let offset=0;
    for(let index=0;offset<size;index++){
      const length=Math.min(size-offset,SEGMENT-TAG-(index===0?STREAM:0));
      const plain=await exact(source,offset,length);
      try{
        const sealed=await crypto.segment(key,nonce(header,index,offset+length===size),plain,true);
        if(sealed.length!==length+TAG)throw Error('INVALID_BACKUP');
        await emit(sealed);
      }finally{plain.fill(0);}
      offset+=length;
    }
  }finally{key.fill(0);}
}

export async function encryptBackup(plain:Uint8Array,password:string,crypto:BackupCrypto):Promise<Uint8Array>{
  if(!password||!plain.length||plain.length>MAX_BACKUP_BYTES)throw Error('INVALID_BACKUP');
  const out=new Uint8Array(encryptedBackupSize(plain.length));
  let offset=0;
  await writeBackup({length:plain.length,read:async(at,n)=>plain.slice(at,at+n)},password,crypto,async chunk=>{
    out.set(chunk,offset);offset+=chunk.length;
  });
  return out;
}
