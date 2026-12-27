// 任务线的页面都从这里挂出来，只有这条线改它。
import { ScheduledPages } from './ScheduledPages';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { TasksScreen } from './TasksScreen';
import { localTasksFor } from '../../../core/tasks/localTaskView';
@Component
export struct TasksPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/tasks.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  build(){
    Column(){
      if(this.name==='Tasks'){TasksScreen({shell:this.state,view:localTasksFor(this.controller,this.state),controller:this.controller,blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',onBack:()=>{this.controller?.back();}})}
      else{ScheduledPages({name:this.name,argument:this.argument,controller:this.controller})}
    }.id('pang-tasks-screen').width('100%').height('100%')
  }
}
