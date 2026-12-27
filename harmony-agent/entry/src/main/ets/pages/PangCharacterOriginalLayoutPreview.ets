// Previewer only; real local repository on isolated synthetic memory. Never production main_pages.
import {PangLocalRoleRepository} from '../core/role/localRoleLibrary';
import {PangCharacterScreen} from '../ui/pang/library/PangCharacterScreen';
import {registerEtaFonts} from '../platform/EtaFonts';
import {previewController} from '../core/foundation/previewFixture';
import {FoundationController,ShellState,emptyShellState} from '../core/foundation/controller';
import {AgentAppShell} from '../ui/eta/navigation/AgentAppShell';
class CharacterPreviewStorage{private raw:string='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;}}
@Entry
@Component
struct PangCharacterOriginalLayoutPreview {
 @State private ready:boolean=false;
 @State private shown:boolean=true;
 @State private showApp:boolean=false;
 @State private appState:ShellState=emptyShellState();
 private appController:FoundationController|undefined=undefined;
 private appUnsubscribe:(()=>void)|undefined=undefined;
 private sequence:number=0;
 private storage:CharacterPreviewStorage=new CharacterPreviewStorage();
 private repository:PangLocalRoleRepository=new PangLocalRoleRepository(this.storage,():string=>'fixture-character-'+String(++this.sequence));
 aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.prepare();}
 aboutToDisappear():void{this.appUnsubscribe?.();}
 private openApp():void{
  if(this.showApp)return;const controller=previewController(true,'zh-Hans');this.appController=controller;
  this.appUnsubscribe=controller.subscribe(()=>{this.appState=controller.snapshot();});this.showApp=true;void controller.initialize();
 }
 onBackPress():boolean{return this.showApp?(this.appController?.back()??false):false;}
 private async prepare():Promise<void>{await this.repository.save({name:'观测员',description:'synthetic role reference'},null);this.ready=true;}
 build(){Column(){if(this.ready){if(this.showApp){AgentAppShell({state:this.appState,keyboardVisible:false,preview:true,controller:this.appController})}else if(this.shown){PangCharacterScreen({repository:this.repository,language:'zh-Hans',onBack:()=>{this.shown=false;}})}else{Button($r('app.string.character_library_title')).id('character-fixture-reopen').onClick(()=>{this.shown=true;});Button($r('app.string.eta_characters')).id('character-fixture-open-app').onClick(()=>{this.openApp();})}}}.width('100%').height('100%')}
}
