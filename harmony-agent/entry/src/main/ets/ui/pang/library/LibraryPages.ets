// 项目、记忆、角色线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { CharacterNotes } from './CharacterNotes';
import { PangCharacterScreen } from './PangCharacterScreen';
@Component
export struct LibraryPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/library.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  build(){
    Column(){
      if(this.name==='CharacterMemory'||this.name==='CharacterPersona'){
        CharacterNotes({repository:this.controller?.ports.localRoles??null,characterId:this.argument,onBack:()=>{this.controller?.back();},
          registerBack:(handler:()=>boolean)=>this.controller?.navigation.linePages.attachBack(handler)??(()=>{})})
      }else if(this.name==='Characters'||this.name==='CharacterDetail'||this.name==='CharacterEditor'){
        PangCharacterScreen({controller:this.controller,route:this.name,roleId:this.argument,
          activeRoute:this.state.linePages.length>0&&this.state.linePages[this.state.linePages.length-1].name===this.name,repository:this.controller?.ports.localRoles??null,language:this.state.language,onBack:()=>{this.controller?.back();},registerBack:(handler:()=>boolean)=>this.controller?.navigation.linePages.attachBack(handler)??(()=>{})})
      }
    }.width('100%').height('100%')
  }
}
