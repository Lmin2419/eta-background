// 模型线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ModelPresetsScreen } from './ModelPresetsScreen';
@Component
export struct ModelPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/model.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  build(){
    Column(){
      if(this.name==='ModelPresets'){
        ModelPresetsScreen({state:this.state,controller:this.controller,repository:this.controller?.ports.modelPresets,onBack:()=>{this.controller?.back();}})
      }
    }.width('100%').height('100%')
  }
}
