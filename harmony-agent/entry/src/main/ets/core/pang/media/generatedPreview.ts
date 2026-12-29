// Offline-only interaction fixture. No external files, credentials or network.
import type { FoundationController } from '../../foundation/controller';
import { attachmentKey } from './attachmentKeys';
import { ImageStudio,preset } from './imageGen';

// The black/white pixels are the existing image and attachment test payloads.
const fixture=['iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=',
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+s9uoAAAAASUVORK5CYII='];
export async function seedImageExample(controller:FoundationController):Promise<void>{
  let metadata='',counter=0;
  const data=new Map<string,string>(),drafts=new Map<string,string>(),keys=new Map<string,string>();
  const studio=new ImageStudio({read:async()=>metadata,write:async value=>{metadata=value;}},
    {put:async(k,v)=>{keys.set(k,v);},get:async k=>keys.get(k)||'',remove:async k=>{keys.delete(k);}},
    {request:async()=>JSON.stringify({data:fixture.map(b64_json=>({b64_json}))}),cancel(){},download:async()=>{throw Error();},
      async save(id,raw){data.set(id,'data:image/png;base64,'+raw);return {width:1,height:1};},uri:id=>data.get(id)||'',
      async remove(id){data.delete(id);},reference:async id=>data.get(id)||'',export:async()=>false},()=>String(++counter));
  const shelf=controller.ports.attachments!;
  shelf.receive=async(owner,items)=>{
    const uri=items[0]?.uri;
    if(!uri||![...data.values()].includes(uri))throw Error();
    const key=attachmentKey('00000000-0000-0000-0000-'+String(++counter).padStart(12,'0'),'generated.png');
    drafts.set(owner+key,uri);return [key];
  };
  shelf.thumbnail=(owner,key)=>drafts.get(owner+key)||'';
  shelf.read=async(owner,key)=>({text:'',image:drafts.get(owner+key)});
  shelf.remove=async(owner,key)=>{drafts.delete(owner+key);};
  controller.ports.images=studio;
  await controller.initialize();
  await studio.save({...preset(1),enabled:true,key:'fixture',baseUrl:'https://images.example/v1'});
  controller.draft('请画两张色卡');await controller.send();await controller.runtime.idle();await controller.flush();
  const owner=controller.ports.chats.selectedId;
  const turn=controller.ports.chats.get(owner)!.turns[0];
  await studio.generate({prompt:'黑白色卡',count:2},owner,turn.id);
}
