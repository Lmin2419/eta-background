// SettingsSearchTest.globalResultsOpenTheMatchingConversationAndDraftAndKeepSettingsInteractive @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { previewController } from '../core/foundation/previewFixture';
import { ConversationSummary } from '../core/conversations';
import { PangLocalSearch } from '../ui/pang/shell/PangLocalSearch';
import { GlobalRow,GlobalMatches,emptyMatches,matchingCommands,globalKey } from '../core/pang/shell/globalSearch';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangSearchGallery49 {
  private controller=previewController();
  @State private chosen:string='';
  @State private ready:boolean=false;
  @State private hapticOn:boolean=true;
  private stop:()=>void=()=>{};
  private rows:ConversationSummary[]=['触感体验','触感设置讨论','触感记录','触感测试笔记'].map((title:string,index:number):ConversationSummary=>
    ({id:'chat'+String(index),title,preview:'',updatedAt:100-index,count:1}));
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.stop=this.controller.subscribe(()=>{
      const state=this.controller.shellProperties();
      this.hapticOn=state.appearance.hapticsEnabled!==false;this.ready=state.ready;
    });
    void this.controller.initialize();
  }
  private matches(query:string):GlobalMatches{
    const result=emptyMatches();
    result.tasks=matchingCommands([{kind:'task',name:'触感检查',id:'t',revision:1}],query);
    result.skills=matchingCommands([{kind:'skill',name:'触感笔记',id:'s',revision:1}],query);
    return result;
  }
  aboutToDisappear():void{this.stop();}
  build(){
    Stack(){
      if(this.ready){
        PangLocalSearch({controller:this.controller,initialQuery:'触感',ready:true,conversations:this.rows,
          hapticEnabled:this.hapticOn,availableSettingRows:['settings_haptics_title'],
          onSelectConversation:(id:string)=>{this.chosen=id;},onOpenSetting:()=>{},
          readMatches:(term:string)=>this.matches(term),onOpenResult:(row:GlobalRow)=>{this.chosen=globalKey(row);}})
      }
      if(this.chosen){
        Text(this.chosen).id('chosen').backgroundColor($r('app.color.pang_grouped_canvas'))
          .padding(20).onClick(()=>{this.chosen='';})
      }
    }.width('100%').height('100%')
  }
}
