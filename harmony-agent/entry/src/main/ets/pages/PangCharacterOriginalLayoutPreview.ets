// Previewer only; real local repository on isolated synthetic memory. Never production main_pages.
import {PangLocalRoleRepository} from '../core/role/localRoleLibrary';
import {PangCharacterScreen} from '../ui/pang/library/PangCharacterScreen';
import {registerEtaFonts} from '../platform/EtaFonts';
class CharacterPreviewStorage{private raw:string='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;}}
@Entry
@Component
struct PangCharacterOriginalLayoutPreview {
 @State private ready:boolean=false;
 @State private shown:boolean=true;
 private sequence:number=0;
 private storage:CharacterPreviewStorage=new CharacterPreviewStorage();
 private repository:PangLocalRoleRepository=new PangLocalRoleRepository(this.storage,():string=>'fixture-character-'+String(++this.sequence));
 aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.prepare();}
 private async prepare():Promise<void>{await this.repository.save({name:'观测员',description:'synthetic role reference'},null);this.ready=true;}
 build(){Column(){if(this.ready){if(this.shown){PangCharacterScreen({repository:this.repository,onBack:()=>{this.shown=false;}})}else{Button($r('app.string.character_library_title')).id('character-fixture-reopen').onClick(()=>{this.shown=true;})}}}.width('100%').height('100%')}
}
