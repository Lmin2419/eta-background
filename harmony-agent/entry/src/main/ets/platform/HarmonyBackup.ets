// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/EtaBackupEncryption.kt,
// EtaBackupRepository.kt @ bc97071. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { picker, fileIo as fs } from '@kit.CoreFileKit';
import { storageFailure } from '../core/pang/data/backupFailure';
import { backupFileName, backupFileSuffixes } from '../core/pang/data/backupFile';
import { ChildSettings } from '../core/pang/tools/subagents';
import { ConversationDocument } from '../core/conversations';
import { ProfileDocument } from '../core/profiles';
import { PrivateBackupJournal, PrivateBackupMedia, PrivateBackupExport, appendBytes, readBackupSpan } from './BackupStage';
import { readAndroidBackup, RestoreInput } from '../core/pang/data/streamingRestore';
import { BackupCrypto, BackupSource, writeBackup, encryptedBackupSize, MAX_BACKUP_BYTES, isEncryptedBackup } from '../core/pang/data/backupEncryption';
import { BackupPlan, BackupPort, installAndroidBackup, streamAndroidBackup } from '../core/pang/data/androidBackup';
import { createPangLocalRoleRepository } from './PangLocalRoles';
import { RuntimeDatabase } from './RuntimeStorage';
import { AssetSecretStorage } from './ProfileStore';

class HarmonyBackupCrypto implements BackupCrypto {
  async random(length:number):Promise<Uint8Array>{
    try{return (await cryptoFramework.createRandom().generateRandom(length)).data;}
    catch(_){throw Error('BACKUP_CRYPTO_UNAVAILABLE');}
  }
  async derive(password:string,salt:Uint8Array,streamSalt:Uint8Array,info:Uint8Array):Promise<Uint8Array>{
    const source:cryptoFramework.PBKDF2Spec={algName:'PBKDF2',password:password,salt:salt,iterations:600000,keySize:32};
    let material:cryptoFramework.DataBlob|undefined;
    try{
      material=await cryptoFramework.createKdf('PBKDF2|SHA256').generateSecret(source);
      const stream:cryptoFramework.HKDFSpec={algName:'HKDF',key:material.data,salt:streamSalt,info:info,keySize:32};
      return (await cryptoFramework.createKdf('HKDF|SHA256').generateSecret(stream)).data;
    }catch(_){throw Error('BACKUP_CRYPTO_UNAVAILABLE');}
    finally{material?.data.fill(0);}
  }
  async segment(bytes:Uint8Array,iv:Uint8Array,input:Uint8Array,encrypt:boolean):Promise<Uint8Array>{
    let key:cryptoFramework.SymKey|undefined;
    let verifying=false;
    try{
      key=await cryptoFramework.createSymKeyGenerator('AES256').convertKey({data:bytes});
      const cipher=cryptoFramework.createCipher('AES256|GCM|NoPadding');
      const params:cryptoFramework.GcmParamsSpec={algName:'GcmParamsSpec',iv:{data:iv},aad:{data:new Uint8Array(0)},
        authTag:{data:encrypt?new Uint8Array(16):input.slice(input.length-16)}};
      await cipher.init(encrypt?cryptoFramework.CryptoMode.ENCRYPT_MODE:cryptoFramework.CryptoMode.DECRYPT_MODE,key,params);
      // A service setup failure says nothing about the supplied password.
      // Once verification starts, keep the same single authentication failure.
      verifying=!encrypt;
      return (await cipher.doFinal({data:encrypt?input:input.slice(0,input.length-16)})).data;
    }catch(_){throw Error(verifying?'BACKUP_UNLOCK':'BACKUP_CRYPTO_UNAVAILABLE');}
    finally{key?.clearMem();}
  }
}

function selectedDocument(uris:string[]):boolean{
  return uris.length===1&&typeof uris[0]==='string'&&/^file:\/\/docs\/\S/.test(uris[0])&&uris[0].trim()===uris[0];
}

export class HarmonyBackup implements BackupPort {
  private context:common.UIAbilityContext;
  private db:RuntimeDatabase;
  private selection:Uint8Array|null=null;
  private uri:string='';
  private size:number=0;
  private revision:string='';
  private request:number=0;
  // Keep the file's identity and timestamps in memory only. A valid ZIP header
  // and an unchanged byte count do not identify the file the user chose.
  private version(stat:fs.Stat):string{
    return [String(stat.ino),String(stat.size),String(stat.mtime),String(stat.mtimeNs),
      String(stat.ctime),String(stat.ctimeNs)].join('/');
  }
  private vault:AssetSecretStorage=new AssetSecretStorage();
  private crypto:HarmonyBackupCrypto=new HarmonyBackupCrypto();
  constructor(context:common.UIAbilityContext,db:RuntimeDatabase){this.context=context;this.db=db;}
  private async openFile(uri:string,write:boolean):Promise<fs.File>{
    const mode=write?fs.OpenMode.READ_WRITE:fs.OpenMode.READ_ONLY;
    try{return await fs.open(uri,mode|fs.OpenMode.NOFOLLOW);}
    catch(error){throw storageFailure(error,write?'write':'read','open');}
  }
  private async inputStat(fd:number,preview:boolean):Promise<fs.Stat>{
    try{
      const stat=await fs.stat(fd);
      if(!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<=0)throw Error(preview?'BACKUP_CHANGED':'INVALID_BACKUP');
      return stat;
    }catch(error){throw storageFailure(error,'read','stat');}
  }
  private async closeFile(file:fs.File):Promise<void>{
    try{await fs.close(file);}
    catch(error){throw storageFailure(error,'cleanup','close');}
  }
  async choose():Promise<Uint8Array|null>{
    this.selection=null;this.uri='';this.size=0;this.revision='';
    const ticket=++this.request;
    const options=new picker.DocumentSelectOptions();
    options.fileSuffixFilters=backupFileSuffixes();options.maxSelectNumber=1;
    let uris:string[];
    try{uris=await new picker.DocumentViewPicker(this.context).select(options);}
    catch(error){throw storageFailure(error,'read','select');}
    if(ticket!==this.request)return null;
    if(!uris.length)return null;
    if(!selectedDocument(uris))throw Error('BACKUP_URI');
    let size:number,prefix:Uint8Array,revision:string;
    const file=await this.openFile(uris[0],false);
    try{
      const stat=await this.inputStat(file.fd,false);
      if(stat.size>encryptedBackupSize(MAX_BACKUP_BYTES))throw Error('BACKUP_SIZE');
      prefix=await readBackupSpan(file.fd,0,Math.min(stat.size,9));
      if(stat.size>MAX_BACKUP_BYTES&&!isEncryptedBackup(prefix))throw Error('BACKUP_SIZE');
      size=stat.size;revision=this.version(stat);
    }finally{await this.closeFile(file);}
    if(ticket!==this.request)return null;
    this.selection=prefix;this.uri=uris[0];this.size=size;this.revision=revision;
    return prefix;
  }
  async preview(prefix:Uint8Array,password:string,uuid:()=>string):Promise<BackupPlan>{
    if(!this.uri||prefix!==this.selection)throw Error('BACKUP_CHANGED');
    const size=this.size,revision=this.revision,ticket=this.request;
    const files=new PrivateBackupMedia(this.context);
    let plan:BackupPlan|undefined;
    const file=await this.openFile(this.uri,false);
    try{
      try{
        const stat=await this.inputStat(file.fd,true);
        if(ticket!==this.request||this.version(stat)!==revision)throw Error('BACKUP_CHANGED');
        const signature=await readBackupSpan(file.fd,0,prefix.length);
        if(signature.some((n:number,i:number)=>n!==prefix[i]))throw Error('BACKUP_CHANGED');
        const source:BackupSource={length:size,read:(offset:number,count:number)=>readBackupSpan(file.fd,offset,count)};
        const decoder=util.TextDecoder.create('utf-8',{fatal:true});
        const input:RestoreInput={source,files,uuid,crypto:this.crypto,journal:await PrivateBackupJournal.create(this.context),
          decode:(bytes:Uint8Array,more:boolean):string=>decoder.decodeToString(bytes,{stream:more})};
        plan=await readAndroidBackup(input,password);
        const after=await this.inputStat(file.fd,true);
        if(this.version(after)!==revision)throw Error('BACKUP_CHANGED');
      }finally{await this.closeFile(file);}
      if(ticket!==this.request||this.selection!==prefix)throw Error('BACKUP_CHANGED');
      this.selection=null;this.uri='';this.size=0;this.revision='';
      return plan;
    }catch(error){
      plan?.secrets.clear();
      await files.discard();
      throw error as Error;
    }
  }
  apply(plan:BackupPlan):Promise<void>{
    return installAndroidBackup(plan,this.vault,rows=>this.db.applyAndroidRows(rows));
  }
  async save(chats:ConversationDocument,profiles:ProfileDocument,password:string,subagents?:ChildSettings):Promise<boolean>{
    const options=new picker.DocumentSaveOptions();
    options.newFileNames=[backupFileName(new Date(),password.length>0)];
    let uris:string[];
    try{uris=await new picker.DocumentViewPicker(this.context).save(options);}
    catch(error){throw storageFailure(error,'write','save');}
    if(!uris.length)return false;
    if(!selectedDocument(uris))throw Error('BACKUP_TARGET');
    const roles=createPangLocalRoleRepository(this.db,()=>util.generateRandomUUID());
    const staging=await PrivateBackupExport.create(this.context);
    try{
      await streamAndroidBackup(staging,chats,profiles,await this.db.read('eta_memory_md'),await roles.list(),this.vault,Date.now(),await roles.notes(),subagents);
      const source=await staging.source();
      const file=await this.openFile(uris[0],true);
      let written=0;
      try{
        const stat=await fs.stat(file.fd);
        if(!stat.isFile()||stat.size!==0)throw Error('BACKUP_TARGET');
        const expected=password?encryptedBackupSize(source.length):source.length;
        await writeBackup(source,password,this.crypto,(bytes:Uint8Array)=>appendBytes(file.fd,bytes,(count:number)=>{written+=count;}));
        await fs.fsync(file.fd);
        if((await fs.stat(file.fd)).size!==expected)throw Error('BACKUP_WRITE');
      }catch(error){
        // Only clear a partial export we wrote to an initially empty file.
        // Never unlink the user's document or truncate an outside writer.
        if(written>0){
          try{
            if((await fs.stat(file.fd)).size!==written)throw Error('BACKUP_CLEANUP_FAILED');
            await fs.truncate(file.fd,0);
          }catch(cleanup){throw storageFailure(cleanup,'cleanup','clear incomplete export');}
        }
        throw storageFailure(error,'write','export');
      }finally{await this.closeFile(file);}
    }finally{await staging.close();}
    return true;
  }
}
