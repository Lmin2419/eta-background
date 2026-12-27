// Dedicated synthetic Previewer entry. Excluded from production main_pages.
import { PangLocalRoleRepository } from '../core/role/localRoleLibrary';
import { PangCharacterScreen } from '../ui/pang/library/PangCharacterScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
class PreviewRoleStorage {
  private raw:string='';
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}
@Entry
@Component
struct PangLocalRolePreview {
  @State private shown:boolean=true;
  private sequence:number=0;
  private storage:PreviewRoleStorage=new PreviewRoleStorage();
  private repository:PangLocalRoleRepository=new PangLocalRoleRepository(this.storage,():string=>'fixture-role-'+String(++this.sequence));
  aboutToAppear():void {registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);}
  build(){
    Column(){
      if(this.shown){
        PangCharacterScreen({repository:this.repository,onBack:():void=>{this.shown=false;}})
      }else{
        Button($r('app.string.pang_role_title')).id('pang-role-preview-open').onClick(()=>{this.shown=true;})
      }
    }.width('100%').height('100%')
  }
}
