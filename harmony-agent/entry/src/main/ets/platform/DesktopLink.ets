// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/remote/{DesktopBridgeTls,DesktopBridgeConfig}.kt @ bc97071
import { utf8Bytes } from './Utf8';
import { asset } from '@kit.AssetStoreKit';
import { util } from '@kit.ArkTS';
import { BusinessError } from '@kit.BasicServicesKit';
import { cert } from '@kit.DeviceCertificateKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { http,socket } from '@kit.NetworkKit';
import { DesktopAddress,DesktopCodec,DesktopTls } from '../core/pang/desktop/desktopSocket';
import { DesktopRegistryPort } from '../core/pang/desktop/desktopRegistry';
import { DesktopNoticePort } from '../core/pang/desktop/desktopReminders';
import { DesktopClient,DesktopPorts } from '../core/pang/desktop/desktopClient';

class DesktopEncoding implements DesktopCodec {
  random(size:number):Uint8Array{
    try{return cryptoFramework.createRandom().generateRandomSync(size).data;}
    catch(_){throw new Error('desktop-codec');}
  }
  encode(text:string):Uint8Array{return utf8Bytes(text);}
  decode(data:Uint8Array):string{return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(data);}
  base64(bytes:Uint8Array):string{return new util.Base64Helper().encodeToStringSync(bytes);}
  async sha1(bytes:Uint8Array):Promise<Uint8Array>{
    try{
      const hash=cryptoFramework.createMd('SHA1'); // RFC 6455 handshake challenge
      await hash.update({data:bytes});
      return (await hash.digest()).data;
    }catch(_){throw new Error('desktop-codec');}
  }
}
async function fingerprint(leaf:cert.X509Cert):Promise<string>{
  const now=new Date().toISOString().slice(0,19).replace(/[-T:]/g,'')+'Z';
  try{
    leaf.checkValidityWithDate(now);
    const hash=cryptoFramework.createMd('SHA256');
    await hash.update(leaf.getPublicKey().getEncoded());
    return new util.Base64Helper().encodeToStringSync((await hash.digest()).data)
      .replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
  }catch(_){throw new Error('certificate');}
}

/** API 26 validates the pairing SPKI before accepting a self-signed leaf as a TLS trust anchor.
 * The health probe has no authorization header. The WebSocket connection also checks its own peer. */
class DesktopNetwork implements DesktopTls {
  private tls:socket.TLSSocket|undefined;
  private probe:http.HttpRequest|undefined;
  private closed=false;
  private async trust(address:DesktopAddress):Promise<string>{
    const request=http.createHttp();
    this.probe=request;
    let pem='',invalid=false;
    try{
      await request.request('https://'+address.authority+'/v1/health',{
        method:http.RequestMethod.GET,usingCache:false,maxRedirects:0,connectTimeout:6000,readTimeout:6000,
        maxLimit:65536,reuseConnections:false,
        remoteValidation:async(context:http.ValidationContext):Promise<boolean>=>{
          invalid=true;
          if(!context.x509Certs.length||!context.pemCerts.length)return false;
          try{
            if(await fingerprint(context.x509Certs[0])!==address.pin)return false;
            pem=context.pemCerts[0];invalid=false;return true;
          }catch(_){return false;}
        }
      });
    }catch(e){
      if(invalid)throw new Error('certificate');
      throw new Error('network');
    }finally{
      if(this.probe===request){this.probe=undefined;request.destroy();}
    }
    if(!pem||invalid)throw new Error('certificate');
    return pem;
  }
  async open(address:DesktopAddress,receive:(data:Uint8Array)=>void,closed:()=>void):Promise<string>{
    const authority=await this.trust(address);
    if(this.closed)throw new Error('network');
    const tls:socket.TLSSocket=socket.constructTLSSocketInstance();
    this.tls=tls;
    tls.on('message',(msg:socket.SocketMessageInfo)=>receive(new Uint8Array(msg.message)));
    tls.on('close',()=>closed());
    tls.on('error',()=>closed());
    await tls.bind({address:'0.0.0.0',port:0});
    await tls.connect({address:{address:address.host,port:address.port},ALPNProtocols:['http/1.1'],
      timeout:8000,secureOptions:{ca:authority,protocols:[socket.Protocol.TLSv12,socket.Protocol.TLSv13]}});
    try{return await fingerprint(await cert.createX509Cert(await tls.getRemoteCertificate()));}
    catch(_){throw new Error('certificate');}
  }
  async write(data:Uint8Array):Promise<void>{
    if(!this.tls||this.closed)throw new Error('network');
    await this.tls.send(data.slice().buffer as ArrayBuffer);
  }
  close():void{
    this.closed=true;
    this.probe?.destroy();this.probe=undefined;
    const tls:socket.TLSSocket|undefined=this.tls;
    this.tls=undefined;
    if(tls){
      tls.off('message');tls.off('close');tls.off('error');
      void tls.close().catch(()=>{console.warn('Desktop TLS close failed');});
    }
  }
}

class DesktopPlatform implements DesktopPorts {
  notices:DesktopNoticePort;
  registry?:DesktopRegistryPort;
  constructor(notices:DesktopNoticePort,registry?:DesktopRegistryPort){this.notices=notices;this.registry=registry;}
  codec:DesktopCodec=new DesktopEncoding();
  uuid():string{return util.generateRandomUUID();}
  tls():DesktopTls{return new DesktopNetwork();}
  private query():asset.AssetMap{
    const values:asset.AssetMap=new Map();
    values.set(asset.Tag.ALIAS,this.codec.encode('pang-desktop-pair-v1'));return values;
  }
  private async completed(operation:Promise<void>):Promise<void>{
    // AssetStoreKit acknowledges changes via a Promise<void>. A missing
    // operation is not the same as an operation that resolved to undefined.
    if(!operation||typeof operation.then!=='function')throw new Error('storage');
    await operation;
  }
  async save(value:string):Promise<void>{
    const record=this.query(),data=this.codec.encode(value);
    try{
      record.set(asset.Tag.SECRET,data);
      record.set(asset.Tag.ACCESSIBILITY,asset.Accessibility.DEVICE_FIRST_UNLOCKED);
      record.set(asset.Tag.SYNC_TYPE,asset.SyncType.NEVER);
      record.set(asset.Tag.CONFLICT_RESOLUTION,asset.ConflictResolution.OVERWRITE);
      await this.completed(asset.add(record));
    }catch(_){throw new Error('storage');}
    finally{data.fill(0);}
  }
  async read():Promise<string>{
    const query=this.query();
    query.set(asset.Tag.RETURN_TYPE,asset.ReturnType.ALL);
    try{
      const records=await asset.query(query);
      if(!Array.isArray(records))throw Error('storage');
      if(!records.length)return '';
      // An incomplete record is not a new installation. Preserve it for retry.
      const data=records[0]?.get(asset.Tag.SECRET) as Uint8Array;
      if(!(data instanceof Uint8Array)||!data.length)throw Error('storage');
      try{return this.codec.decode(data);}finally{data.fill(0);}
    }catch(e){if((e as BusinessError)?.code===24000002)return '';throw new Error('storage');}
  }
  async clear():Promise<void>{
    try{await this.completed(asset.remove(this.query()));}
    catch(e){if((e as BusinessError)?.code!==24000002)throw new Error('storage');}
  }
}

export function createDesktopClient(notices:DesktopNoticePort,registry?:DesktopRegistryPort):DesktopClient{
  return new DesktopClient(new DesktopPlatform(notices,registry));
}
