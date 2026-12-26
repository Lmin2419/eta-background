// Isolated local capability probe, not a general overlay or remote controller.
// Official APIs: https://developer.huawei.com/consumer/cn/doc/harmonyos-references/js-apis-floatingball/
import { floatingBall } from '@kit.ArkUI';
import { common, Want } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';

@Entry
@Component
struct Index {
  @StorageLink('probeForeground') foreground: boolean = false;
  @State enabled: boolean = false;
  @State started: boolean = false;
  @State busy: boolean = false;
  @State support: string = '尚未检查';
  @State status: string = '未启动，不会自动开启';
  @State clicked: number = 0;
  @State content: string = '状态 A';
  private controller: floatingBall.FloatingBallController | undefined = undefined;
  private disposed: boolean = false;

  private describeError(operation: string, error: BusinessError): string {
    // Do not include device IDs, context, or reports from other applications.
    const code = typeof error.code === 'number' ? error.code.toString() : '未知';
    return operation + '失败（系统错误码 ' + code + '）';
  }
  private params(content: string): floatingBall.FloatingBallParams {
    return { template: floatingBall.FloatingBallTemplate.EMPHATIC, title: 'PANG', content: content };
  }
  private detach(controller: floatingBall.FloatingBallController): void {
    // Callbacks were registered on this one, private controller only.
    try { controller.off('click'); } catch (_) {}
    try { controller.off('stateChange'); } catch (_) {}
    if(this.controller===controller)this.controller=undefined;
  }
  private async show(): Promise<void> {
    if (!this.foreground || !this.enabled || this.busy || this.controller || this.disposed) return;
    this.busy=true;
    try {
      if (!canIUse('SystemCapability.Window.SessionManager') || !floatingBall.isFloatingBallEnabled()) {
        this.support='设备不支持';this.status='未启动：设备报告不支持';return;
      }
      this.support='系统报告支持；仍需实际显示';
      const controller=await floatingBall.create({context:this.getUIContext().getHostContext() as common.UIAbilityContext});
      if (this.disposed || !this.foreground || !this.enabled) return;
      this.controller=controller;
      controller.on('stateChange',(state:floatingBall.FloatingBallState):void=>{
        if(this.controller!==controller||this.disposed)return;
        if(state===floatingBall.FloatingBallState.STARTED){
          this.started=true;this.status='收到系统 STARTED；请肉眼确认是否可见';
        }else if(state===floatingBall.FloatingBallState.STOPPED){
          this.started=false;this.status='收到系统 STOPPED';this.detach(controller);
        }
      });
      controller.on('click',():void=>{
        if(this.controller!==controller||!this.enabled||!this.started||this.disposed)return;
        this.clicked++;
        this.status='收到用户点击；请求返回本实验页';
        // Only the click callback may request return. Fixed own bundle and
        // own singleton Ability, no dynamic target or external action.
        const own: Want={bundleName:'com.example.harmonyagent.floatballprobe',abilityName:'EntryAbility'};
        controller.restoreMainWindow(own).then(()=>{
          if(!this.disposed)this.status='系统返回请求成功；请确认本页实际可见';
        }).catch((error:BusinessError)=>{
          if(!this.disposed)this.status=this.describeError('返回本应用',error);
        });
      });
      try {
        await controller.startFloatingBall(this.params(this.content));
        if(this.disposed||this.controller!==controller){try{await controller.stopFloatingBall();}catch(_){}return;}
        if(!this.started)this.status='启动请求返回；等待 STARTED';
      } catch (error) {
        if(this.controller===controller){
          this.detach(controller);this.started=false;
        }
        this.status=this.describeError('显示',error as BusinessError);
      }
    } catch (error) {
      const active=this.controller;
      if(active)this.detach(active);
      this.started=false;this.status=this.describeError('检查或创建',error as BusinessError);
    } finally { this.busy=false; }
  }
  private async update(): Promise<void> {
    const controller=this.controller;
    if(!this.foreground||!this.enabled||!this.started||!controller||this.busy||this.disposed)return;
    this.busy=true;
    const next=this.content==='状态 A'?'状态 B':'状态 A';
    try{
      await controller.updateFloatingBall(this.params(next));
      if(this.controller===controller&&this.started){
        this.content=next;this.status='修改请求成功；请观察球内状态文字';
      }
    }catch(error){this.status=this.describeError('修改',error as BusinessError);}
    finally{this.busy=false;}
  }
  private async stop(): Promise<void> {
    const controller=this.controller;
    if(!controller||this.busy||this.disposed)return;
    this.busy=true;
    try{
      await controller.stopFloatingBall();
      if(this.controller===controller)this.status='关闭请求返回；等待 STOPPED';
    }catch(error){this.status=this.describeError('关闭',error as BusinessError);}
    finally{this.busy=false;}
  }
  aboutToDisappear():void{
    this.disposed=true;
    const controller=this.controller;
    if(controller){
      this.detach(controller);
      void controller.stopFloatingBall().catch(()=>{});
    }
  }
  build(){
    Scroll(){
      Column({space:16}){
        Text('PANG 闪控球实验').fontSize(24).fontWeight(FontWeight.Bold)
        Text('只显示本应用的固定文字。无网络、无其他应用读取或控制。').fontSize(16)
        Row({space:12}){
          Text('允许手动实验').layoutWeight(1)
          Toggle({type:ToggleType.Switch,isOn:this.enabled})
            .enabled(!this.busy&&!this.controller)
            .onChange((value:boolean)=>{this.enabled=value;})
        }.width('100%')
        Text('设备：'+this.support).width('100%')
        Text('前台：'+(this.foreground?'是':'否')).width('100%')
        Text('系统状态：'+this.status).width('100%')
        Text('本地固定文字：'+this.content).width('100%')
        Text('点击事件数：'+this.clicked.toString()).width('100%')
        Button('显示').enabled(this.enabled&&this.foreground&&!this.busy&&!this.controller)
          .width('100%').height(48).onClick(()=>{void this.show();})
        Button('改文字').enabled(this.enabled&&this.foreground&&this.started&&!this.busy)
          .width('100%').height(48).onClick(()=>{void this.update();})
        Button('关闭').enabled(!!this.controller&&!this.busy)
          .width('100%').height(48).onClick(()=>{void this.stop();})
        Text('显示后可手动回桌面，再手动点击球回本页。无回调或失败即如实记录，不视为成功。').fontSize(14)
      }.width('100%').padding(24).alignItems(HorizontalAlign.Start)
    }.width('100%').height('100%')
  }
}
