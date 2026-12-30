// Previewer only; real local repository on isolated synthetic memory. Never production main_pages.
import { defaultCharacter } from '../core/pang/library/defaultCharacter';
import { CardEncoding,previewCharacterLink } from '../core/pang/library/characterCodec';
import { base64Url,readBase64Url } from '../core/eta/portableBase64';
import { previewUtf8Bytes } from '../platform/Utf8';
import {PangLocalRoleRepository} from '../core/role/localRoleLibrary';
import {PangCharacterScreen} from '../ui/pang/library/PangCharacterScreen';
import {registerEtaFonts} from '../platform/EtaFonts';
import {previewController} from '../core/foundation/previewFixture';
import {FoundationController,ShellState,emptyShellState} from '../core/foundation/controller';
import {AgentAppShell} from '../ui/eta/navigation/AgentAppShell';
// The Linux SDK mocks util.TextEncoder, util.TextDecoder and Base64Helper.
// Keep the actual card serialization and strict round-trip checks in production code.
class PreviewCardEncoding implements CardEncoding {
  utf8(text:string):Uint8Array{return previewUtf8Bytes(text);}
  text(bytes:Uint8Array):string{
    let escaped='';
    for(const value of bytes)escaped+='%'+value.toString(16).padStart(2,'0');
    return decodeURIComponent(escaped);
  }
  base64(bytes:Uint8Array):string{
    const raw=base64Url(bytes).replace(/-/g,'+').replace(/_/g,'/');
    return raw+'='.repeat((4-raw.length%4)%4);
  }
  decode64(value:string):Uint8Array{
    const bytes=readBase64Url(value.replace(/=+$/,'').replace(/\+/g,'-').replace(/\//g,'_'));
    if(!bytes)throw Error('invalid payload');
    return bytes;
  }
}
interface PreviewCardContent { name:string; creator:string; description:string; first_mes:string; }
interface PreviewCharacterCard { spec:string; spec_version:string; data:PreviewCardContent; }
// Test only: storage refusals are attached to a route, not a specific read
// counter. Retry always passes through the same production repository.
class InterruptedRoleDocument {
 private refused=new Set<string>();
 private refusedPersonaWrite:boolean=false;
 private raw:string='';
 private route:()=>string;
 constructor(route:()=>string){this.route=route;}
 async read():Promise<string>{
   const page=this.route();
   if(['Characters','CharacterEditor','CharacterDetail','CharacterPersona'].includes(page)&&!this.refused.has(page)){
     this.refused.add(page);
     throw Error('READ_FAILED');
   }
   return this.raw;
 }
 async write(raw:string):Promise<void>{
   if(this.route()==='CharacterPersona'&&!this.refusedPersonaWrite){
     this.refusedPersonaWrite=true;throw Error('WRITE_FAILED');
   }
   this.raw=raw;
 }
}
class CharacterPreviewStorage{private raw:string='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;}}
@Entry
@Component
struct PangCharacterOriginalLayoutPreview {
 @State private ready:boolean=false;
 @State private shown:boolean=true;
 @State private shared:string='';
 @State private showApp:boolean=false;
 @State private appState:ShellState=emptyShellState();
 private appController:FoundationController|undefined=undefined;
 private appUnsubscribe:(()=>void)|undefined=undefined;
 private sequence:number=0;
 private storage:CharacterPreviewStorage=new CharacterPreviewStorage();
 private repository:PangLocalRoleRepository=new PangLocalRoleRepository(this.storage,():string=>'fixture-character-'+String(++this.sequence));
 aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.prepare();}
 aboutToDisappear():void{this.appUnsubscribe?.();}
 private recovery(controller:FoundationController):void{
   const storage=new InterruptedRoleDocument(()=>{
     const pages=controller.navigation.linePages.snapshot();
     return pages.length?pages[pages.length-1].name:'';
   });
   controller.ports.localRoles=new PangLocalRoleRepository(storage,()=> 'character-retry-'+String(++this.sequence),defaultCharacter);
   const card:PreviewCharacterCard={spec:'chara_card_v3',spec_version:'3.0',
     data:{name:'Night watch',creator:'Field Notes',description:'star '.repeat(96)+'last observation',first_mes:'Welcome.'}};
   controller.ports.pickCharacterFile=async():Promise<string>=>JSON.stringify(card);
   const shelf=controller.ports.attachments;
   if(shelf){
     let refused=false;
     controller.ports.attachments={
       select:(owner,kind,directory)=>shelf.select(owner,kind,directory),
       read:(owner,key,offset,budget,imageLimit,query)=>shelf.read(owner,key,offset,budget,imageLimit,query),
       thumbnail:(owner,key)=>shelf.thumbnail(owner,key),
       remove:(owner,key)=>shelf.remove(owner,key),
       portrait:async(owner:string):Promise<string>=>{
         if(!refused){refused=true;throw Error('PICKER_DENIED');}
         return (await shelf.select(owner,'image'))[0]||'';
       }
     };
   }
 }
 private openApp(retry:boolean=false):void{
  if(this.showApp)return;const controller=previewController(true,'zh-Hans');this.appController=controller;
  if(retry)this.recovery(controller);
  const encoding=new PreviewCardEncoding();
  controller.ports.characterEncoding=encoding;
  controller.ports.shareSelectionText=async(text:string):Promise<void>=>{
   if(!/^etax:\/\/character\/v1#[a-zA-Z0-9_-]+$/.test(text))throw Error('unexpected link format');
   const decoded=previewCharacterLink(text,encoding);
   if(!decoded.name||!decoded.cardJson)throw Error('missing card fields');
   this.shared=text;
  };
  this.appUnsubscribe=controller.subscribe(()=>{this.appState=controller.snapshot();});this.showApp=true;void controller.initialize();
 }
 onBackPress():boolean{return this.showApp?(this.appController?.back()??false):false;}
 private async prepare():Promise<void>{await this.repository.save({name:'观测员',description:'synthetic role reference'},null);this.ready=true;}
 build(){Column(){if(this.ready){if(this.showApp){Stack({alignContent:Alignment.Bottom}){
  AgentAppShell({state:this.appState,keyboardVisible:false,preview:true,controller:this.appController})
  if(this.shared){
   Text(this.shared).maxLines(1).id('character-fixture-shared-link')
    .backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary'))
    .width('100%').height(48).onClick(()=>{this.shared='';})
  }
 }.width('100%').height('100%')}else if(this.shown){PangCharacterScreen({repository:this.repository,language:'zh-Hans',onBack:()=>{this.shown=false;}})}else{Button($r('app.string.character_library_title')).id('character-fixture-reopen').onClick(()=>{this.shown=true;});Button($r('app.string.eta_characters')).id('character-fixture-open-app').onClick(()=>{this.openApp();})
 Button($r('app.string.action_retry')).id('character-fixture-open-recovery').onClick(()=>{this.openApp(true);})}}}.width('100%').height('100%')}
}
