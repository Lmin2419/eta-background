// Preview-only data from DeviceModeScreens.kt / HomeConversationPresentationTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { previewController } from '../core/foundation/previewFixture';
import { VoiceDevice, VoiceStatus } from '../core/speech/voiceSession';
import { agentMessage, thinkingMessage, toolActivityMessage, userMessage, AgentChatMessageUi } from '../core/eta/model/conversation';
import { pdfGalleryShelf } from '../core/pang/chat/pdfGalleryFixture';
import { modelPickerPreviewFixture } from '../core/pang/model/modelPickerPreviewFixture';
import { LocalRoleStorage, PangLocalRoleRepository } from '../core/role/localRoleLibrary';
import { registerEtaFonts } from '../platform/EtaFonts';
import { ChatReferencePanel } from '../ui/pang/chat/ChatReferencePanel';
import { ReferenceItem } from '../core/pang/chat/referenceCatalog53';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';

const firstQuestion='帮我整理本周的工作进展，按项目列出来。';
const firstReply='好的，本周三个项目的进展如下：\n\n1. **手机端改版**：设置页换上新的页面骨架，侧栏改成推开式。\n2. **电脑同步**：会话列表自动刷新，审批可以在手机上处理。\n3. **排错改进**：命令输出保留结尾，改文件找不到原文时给出最相近的一段。';
const secondQuestion='第二项再展开说说。';
const secondReply='电脑同步这周主要做了两件事：会话列表在电脑上有变化时自动推送到手机；审批和提问可以直接在手机对话里回答。';
const recheckQuestion='帮我在终端里装一下 requests。';
const recheckReply='试了两次都报错：pip 提示 externally-managed-environment，这个环境里暂时无法完成安装。';
const processQuestion='登录页输入带空格的密码总是提示格式错误，帮我修一下。';
const processReply='修好了：密码去掉首尾空格后再校验，中间的空格照常算字符。测试 12 项全部通过（第一次因为没联网失败，离线重跑通过）。';

// Historical tool labels are display data, never requests to a real command executor.
function processMessages():AgentChatMessageUi[]{
  const first=thinkingMessage('k1','先看一下登录页的报错：密码框校验把空格也算成了字符。',false);
  first.elapsedSeconds=18;
  const second=thinkingMessage('k2','确认没有别的地方依赖原来的行为。',false);
  second.elapsedSeconds=116;
  return [
    userMessage('p-user',processQuestion),
    first,
    toolActivityMessage('t1','read_file','Success','LoginValidator.kt'),
    toolActivityMessage('t2','edit_file','Success','LoginValidator.kt'),
    agentMessage('n1','改好了校验函数，接着跑一遍测试。',false),
    second,
    toolActivityMessage('t3','run_command','Failed','./gradlew test'),
    toolActivityMessage('t4','run_command','Success','./gradlew test --offline'),
    agentMessage('p-assistant',processReply,false)
  ];
}
class CommandRoleSource implements LocalRoleStorage {
  private refuse:boolean=true;
  private raw:string='{"version":1,"roles":[{"id":"command-role-51","name":"reader51","description":"Role command sample"}]}';
  async read():Promise<string>{
    if(this.refuse){this.refuse=false;throw Error('First command role read unavailable');}
    return this.raw;
  }
  async write(raw:string):Promise<void>{this.raw=raw;}
}
class ConversationVoice implements VoiceDevice {
  readonly available:boolean=true;
  foreground(_active:boolean):void{}
  async start(result:(text:string)=>void,status:VoiceStatus):Promise<void>{
    status('','started');result(secondQuestion);status('','completed');
  }
  async finish():Promise<void>{}
  cancel():void{}
  async speak():Promise<void>{throw Error('Playback is unavailable in the gallery');}
  pause():void{}
  resume():void{}
  stopSpeaking():void{}
}

@Entry
@Component
struct PangConversationGallery49 {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  @State private scene:string='';
  @State private ready:boolean=false;
  // ReferencePanelTest.kt @ 263f2bc56. Only this gallery provides example rows.
  @State private stageHeight:number=0;
  @State private chosen:string='';
  private examples:ReferenceItem[]=[
    {kind:'file',key:'f1',title:'春季露营清单.xlsx',more:false},
    {kind:'chat',key:'c1',title:'周末计划与出发时间',more:false},
    {kind:'memory',key:'m1',title:'习惯坐靠窗的位置',more:false},
    {kind:'mcp',key:'s1',title:'天气预报',more:false}
  ];
  @State private dark:boolean=false;
  private controller=previewController(false,undefined,{voice:new ConversationVoice()});
  private unsubscribe:()=>void=()=>{};
  private selecting:boolean=false;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    void this.controller.initialize().then(()=>{this.ready=true;});
  }
  onBackPress():boolean{return (this.scene==='commands'||this.scene==='auxiliary'||this.scene==='pdf')&&this.controller.back();}
  aboutToDisappear():void{this.unsubscribe();}
  private async seed(question:string,reply:string,turn:string):Promise<void>{
    const chats=this.controller.ports.chats,id=chats.selectedId;
    await chats.begin(id,question,'gpt-test','preview','chat',turn);
    await chats.finish(id,turn,'completed',reply);
  }
  private sync():void{
    const next=this.controller.shellProperties();
    if(this.scene==='regeneration'||this.scene==='commands'||this.scene==='auxiliary'||this.scene==='pdf'){this.state=next;return;}
    // The static Android sample has no measured transport durations.
    next.appearance.showTurnStats=false;
    next.contextUsage={contextTokens:12500,contextWindow:128000};
    if(this.scene==='process'&&next.chat.rows.length===1)next.chat.messages=processMessages();
    if(this.scene==='recheck'&&next.chat.rows.length===1){
      const reply=agentMessage('f-assistant',recheckReply,false);
      reply.recheck=true;
      next.chat.messages=[userMessage('f-user',recheckQuestion),toolActivityMessage('t1','run_command','Failed','pip install requests'),
        reply];
    }
    if(this.scene==='queued'&&next.chat.rows.length===2){
      // DeviceModeScreens.Home passes streaming to HomeConversationTopBar only.
      // AgentChatBody receives false and retains the normal composer and actions.
      next.chat.queuedModel=true;
      if(next.picker.selectedModel)next.picker.selectedModel.displayName='Small Model';
    }
    this.state=next;
    if(this.scene==='selection'&&!this.selecting&&next.chat.messageSelection.eligibleIds.includes('one-user')){
      this.selecting=true;
      const c=this.controller,id=next.chat.id;
      if(c.startMessageSelection(next.chat.messageSelection.pageToken,id,'one-user')){
        const selection=c.snapshot().chat.messageSelection;
        c.toggleMessageSelection(selection.pageToken,id,selection.session,'one-assistant');
      }
    }
  }
  private async open(kind:string):Promise<void>{
    if(!this.ready)return;
    this.ready=false;
    AppStorage.setOrCreate('darkTheme',this.dark);
    const chats=this.controller.ports.chats,doc=this.controller.ports.profiles.document;
    const profile=doc.profiles[0];
    if(kind==='pdf'){
      this.controller.ports.attachments=pdfGalleryShelf();
      this.scene=kind;
      this.subscribe();
      return;
    }
    if(kind==='auxiliary'){
      this.controller=modelPickerPreviewFixture(true).controller;
      await this.controller.initialize();
      this.scene=kind;
      this.subscribe();
      return;
    }
    if(kind==='commands'){
      this.controller.ports.localRoles=new PangLocalRoleRepository(new CommandRoleSource(),()=> 'gallery-command-role');
      this.scene=kind;
      this.subscribe();
      return;
    }
    if(kind==='regeneration'){
      const selected=doc.profiles.find(p=>p.id===doc.selectedId);
      if(!selected)throw Error('No selected preview profile');
      selected.models=['示例模型','示例推理模型','fixture-a','fixture-b','fixture-c','fixture-d','fixture-e','fixture-f','fixture-extra'];
      this.scene=kind;
      this.subscribe();
      return;
    }
    profile.name='Provider';profile.model='gpt-test';profile.models=['gpt-test','gpt-small'];
    // DeviceModeScreens supplies explicit efforts and no preset callbacks.
    this.controller.ports.modelPresets=undefined;
    profile.reasoningEffort='medium';
    profile.metadata=[{id:'gpt-test',name:'Example Model',source:'provider',contextWindow:128000,vision:true,reasoning:true,toolCall:true,
      reasoningCapabilities:{supportedEfforts:['low','medium','high'],canDisable:true,defaultEffort:'medium'}},
      {id:'gpt-small',name:'Small Model',source:'provider',contextWindow:32000}];
    const id=chats.selectedId;
    await chats.preferences(id,profile.id,'chat',profile.model);
    await chats.setReasoningOverride(id,profile.id,profile.model,'medium');
    if(kind==='process')await this.seed(processQuestion,processReply,'p');
    else if(kind==='recheck')await this.seed(recheckQuestion,recheckReply,'f');
    else{
      await this.seed(firstQuestion,firstReply,'one');
      await this.seed(secondQuestion,secondReply,'two');
    }
    await chats.rename(id,kind==='process'?'修复登录校验':kind==='recheck'?'安装 Python 依赖':'整理本周工作进展');
    this.scene=kind;
    this.subscribe();
  }
  private subscribe():void{
    this.unsubscribe=this.controller.subscribe(()=>this.sync());
    this.sync();
  }
  build(){
    Column(){
      if(this.scene==='references'){
        Stack({alignContent:Alignment.Center}){
          ChatReferencePanel({rows:this.examples,active:0,heightVp:this.stageHeight,
            choose:(item:ReferenceItem)=>{this.chosen=item.title;},dismiss:()=>{this.scene='';this.chosen='';}})
            .margin({bottom:6})
          if(this.chosen){Text(this.chosen).id('reference-picked').position({x:0,y:0})}
        }.width('100%').height('100%').padding(16).backgroundColor($r('app.color.pang_surface'))
      }else if(this.scene){
        PangShellWorkspace({controller:this.controller,preview:true}).layoutWeight(1)
      }else{
        Row({space:8}){
          Button(this.dark?'Light':'Dark').id('gallery-theme').onClick(()=>{this.dark=!this.dark;})
          Button('References').id('gallery-references').enabled(this.ready&&this.stageHeight>0).onClick(()=>{this.scene='references';})
        }
        ForEach(['chat','process','recheck','queued','selection','regeneration','commands','auxiliary','pdf'],(kind:string)=>{
          Button(kind).id('gallery-'+kind).enabled(this.ready).onClick(()=>{void this.open(kind);})
        })
      }
    }.width('100%').height('100%')
      .onAreaChange((_old,area)=>{this.stageHeight=Number(area.height);})
  }
}
