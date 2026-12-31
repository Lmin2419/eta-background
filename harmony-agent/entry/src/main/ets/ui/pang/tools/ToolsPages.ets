import { McpHostSettings } from './McpHostSettings';
import { WorkspaceScreen } from './WorkspaceScreen';
import { SubagentSettings } from './SubagentSettings';
import { ToolPreferences } from './ToolPreferences';
import { ActionSafetyPage } from '../phone/ActionSafetyPage';
import { ActionTimelinePage } from '../phone/ActionTimelinePage';
// 工具线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { BundledSkillCatalogScreen } from './BundledSkillCatalogScreen';
import { McpServersScreen } from '../../eta/screens/McpServersScreen';
@Component
export struct ToolsPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/tools.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  build(){
    Column(){
      if(this.name==='Tools'||this.name==='WebToolsSettings'){ToolPreferences({web:this.name==='WebToolsSettings',controller:this.controller})}
      if(this.name==='McpServers'||this.name==='McpServerDetail'){
        McpServersScreen({state:this.state,controller:this.controller,isDetail:this.name==='McpServerDetail'})
      }
      if(this.name==='McpServerHost'||this.name==='McpServerCalls'){
        McpHostSettings({controller:this.controller,showCalls:this.name==='McpServerCalls'})
      }
      if(this.name==='ActionSafety'){ActionSafetyPage({controller:this.controller})}
      if(this.name==='ActionTimeline'){ActionTimelinePage({controller:this.controller,file:this.argument})}
      if(this.name==='Subagents'){SubagentSettings({controller:this.controller})}
      if(this.name==='Workspace'){WorkspaceScreen({controller:this.controller})}
      if(this.name==='Skills'){BundledSkillCatalogScreen({userStore:this.controller?.ports.userSkills,store:this.controller?.ports.activeSkills,
        registerBack:(handler:()=>boolean)=>this.controller?.navigation.linePages.attachBack(handler)??(()=>{}),onBack:()=>{this.controller?.back();}})}
    }.width('100%').height('100%')
  }
}
