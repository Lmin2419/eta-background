// 聊天线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ConversationTitleSettings } from './ConversationTitleSettings';
import { PangContextCompactionSettings } from './PangContextCompactionSettings';
@Component
export struct ChatPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/chat.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  build(){
    // 每一页写成一段 if(this.name==='页面名'){ 页面组件 }，样子照 ui/pang/model/ModelPages.ets。
    Column(){
      if(this.name==='ConversationTitleSettings'){ConversationTitleSettings({state:this.state,controller:this.controller})}
      if(this.name==='ContextCompactionSettings'){PangContextCompactionSettings({state:this.state,controller:this.controller})}}.width('100%').height('100%')
  }
}
