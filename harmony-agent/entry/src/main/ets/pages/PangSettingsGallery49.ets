// SettingsCategoryScreensTest.homeUnfolded @ bc970716. Preview-only.
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangSettingsGallery49 {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  // The drawer needs history. Android's settings-home reference has no
  // activity today. Seed historical rows in order, then use the real clock.
  private historicalTime:number=new Date().setHours(-12,0,0,0);
  private controller=previewController(true,'zh-Hans',{settingsGallery:true,
    chatClock:()=>this.historicalTime?++this.historicalTime:Date.now()});
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.controller.subscribe(()=>{this.snapshot();});
    void this.prepare();
  }
  // MainHubScreensTest.barEditor uses the same project as the project hub test.
  private snapshot():void{
    const next=this.controller.shellProperties();
    for(const group of next.paneGroups){
      for(const item of group.items){
        if(item.title==='查一下明天的天气')item.isActiveRun=true;
      }
    }
    this.state=next;
  }
  private async seed(title:string,response:string,pinned:boolean=false):Promise<void>{
    const repo=this.controller.ports.chats;
    const id=await repo.create();
    const turn=await repo.begin(id,title,'local synthetic','','chat');
    await repo.finish(id,turn.turnId,'completed',response);
    if(pinned)await repo.setListFlag(id,'pinned',true);
  }
  private async prepare():Promise<void>{
    await this.controller.initialize();
    const repo=this.controller.ports.chats;
    await this.seed('旅行行程规划','第三天建议早点出发…');
    await this.seed('把会议纪要改成待办清单','已整理成 7 条待办');
    await this.seed('查一下明天的天气','明天多云转晴，最高 18 度');
    await this.seed('整理本周工作进展','好的，本周三个项目的进展如下…',true);
    const project=await repo.createLocalProject('工作');
    const chat=await repo.create();
    const turn=await repo.begin(chat,'季度复盘提纲','local synthetic','','chat');
    await repo.finish(chat,turn.turnId,'completed','synthetic fixture response');
    await repo.moveLocalConversation(chat,project);
    await repo.create('preview');
    this.historicalTime=0;
    this.controller.changed();
  }
  aboutToDisappear():void{this.unsubscribe();}
  build(){Column(){PangShellWorkspace({controller:this.controller,preview:true,gallerySettings:true})}.width('100%').height('100%')}
}
