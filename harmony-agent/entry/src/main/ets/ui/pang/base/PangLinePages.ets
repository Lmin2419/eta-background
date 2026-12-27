// 按线分派，加页面不用改这里。
import { PangLinePage, linePageDeclaration } from '../../../core/pang/base/linePages';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ShellPages } from '../shell/ShellPages';
import { ChatPages } from '../chat/ChatPages';
import { ModelPages } from '../model/ModelPages';
import { LibraryPages } from '../library/LibraryPages';
import { DataPages } from '../data/DataPages';
import { MediaPages } from '../media/MediaPages';
import { TasksPages } from '../tasks/TasksPages';
import { ToolsPages } from '../tools/ToolsPages';
import { DesktopPages } from '../desktop/DesktopPages';
@Component
export struct PangLinePages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  page:PangLinePage|null=null;
  private line():string{return this.page?linePageDeclaration(this.page.name)?.line||'':'';}
  build(){
    Column(){
      if(this.line()==='shell'){ShellPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='chat'){ChatPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='model'){ModelPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='library'){LibraryPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='data'){DataPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='media'){MediaPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='tasks'){TasksPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='tools'){ToolsPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
      else if(this.line()==='desktop'){DesktopPages({state:this.state,controller:this.controller,name:this.page?.name||'',argument:this.page?.argument||''})}
    }.width('100%').height('100%')
  }
}
