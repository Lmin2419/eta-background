// 模型线的页面都从这里挂出来，只有这条线改它。
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ModelPresetsScreen } from './ModelPresetsScreen';
import { CommunityCatalogScreen, CommunityCatalogProviderScreen } from '../../eta/pages/providers/CommunityCatalogScreens';
import { UsageScreen } from './UsageScreen';
import { ModelProviderListScreen } from './ModelProviderListScreen';
import { ModelProviderDetailScreen } from './ModelProviderDetailScreen';
import { ConversationDocument } from '../../../core/conversations';
@Component
export struct ModelPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  /** 页面名是 routes/model.ts 里登记的那个；同一层不会变。 */
  name:string='';
  argument:string='';
  private usageSnapshot():ConversationDocument|null{
    const controller=this.controller;
    return this.state.ready&&controller?controller.ports.chats.snapshot():null;
  }
  build(){
    Column(){
      if(this.name==='ModelProviders'){
        ModelProviderListScreen({state:this.state,controller:this.controller,onBack:()=>{this.controller?.back();}})
      }else if(this.name==='ModelProviderDetail'||this.name==='ModelProviderNew'){
        ModelProviderDetailScreen({state:this.state,controller:this.controller})
      }else if(this.name==='CommunityCatalog'){
        CommunityCatalogScreen({state:this.state,controller:this.controller})
      }else if(this.name==='CommunityCatalogProvider'){
        CommunityCatalogProviderScreen({state:this.state,controller:this.controller})
      }else if(this.name==='ModelPresets'){
        ModelPresetsScreen({state:this.state,controller:this.controller,repository:this.controller?.ports.modelPresets,onBack:()=>{this.controller?.back();}})
      }else if(this.name==='Usage'){
        UsageScreen({readSnapshot:()=>this.usageSnapshot(),onBack:()=>{this.controller?.back();},
          readSummary:this.controller?.ports.usageLedger?(document:ConversationDocument,now:number)=>this.controller!.ports.usageLedger!.summary(document,now):undefined,
          readLimit:this.controller?.ports.usageLedger?()=>this.controller!.ports.usageLedger!.limit():undefined,
          changeLimit:this.controller?.ports.usageLedger?(tokens:number)=>this.controller!.ports.usageLedger!.setLimit(tokens):undefined,
          onUpdate:this.controller?.ports.usageLedger?(notify:()=>void)=>this.controller!.ports.usageLedger!.subscribe(notify):undefined})
      }
    }.width('100%').height('100%')
  }
}
