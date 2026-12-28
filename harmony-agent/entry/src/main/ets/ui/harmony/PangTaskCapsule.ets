// 随身助手原创代码：PANG 40 D6 本应用运行提示，不是系统悬浮窗。
import { CapsuleAction,LocalTaskView, unavailableLocalTaskView } from '../../core/tasks/localTaskView';
import { EtaComponentSizes as S, EtaControlDefaults as C, MiuixFontSizes as F } from '../../core/eta/tokens';

@Component
export struct PangTaskCapsule {
  @Prop view: LocalTaskView = unavailableLocalTaskView();
  @Prop action:CapsuleAction={kind:'idle',id:'',conversationId:'',queued:0};
  onAct:(action:CapsuleAction)=>void=()=>{};
  onOpen: () => void = () => {};

  build() {
    if(this.action.kind!=='idle'){
      Row({space:S.Dp8}){
        Circle().width(S.Dp8).height(S.Dp8).fill(this.action.kind==='retry'||this.action.kind==='failed'?$r('app.color.pang_danger'):$r('app.color.miuix_primary'))
        Column(){
          Text(this.action.kind==='queued'?$r('app.string.chat_queue_status'):
            this.action.kind==='stopping'?$r('app.string.pang_tasks_stopping'):
            this.action.kind==='stop'?$r('app.string.pang_tasks_replying'):$r('app.string.system_notice_runtime_failed'))
            .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
          if(this.action.queued>0){Row({space:S.Dp6}){
            Text($r('app.string.chat_queue_status')).fontSize(F.Body2)
            Text(String(this.action.queued)).fontSize(F.Body2)
          }}
        }.layoutWeight(1).alignItems(HorizontalAlign.Start).onClick(()=>this.onOpen())
        if(this.action.kind==='stop'||this.action.kind==='retry'||this.action.kind==='queued'){
          Button(this.action.kind==='stop'?$r('app.string.pang_tasks_stop'):
            this.action.kind==='retry'?$r('app.string.action_retry'):$r('app.string.chat_queue_steer_now'))
            .id('pang-capsule-'+this.action.kind).fontSize(F.Body2)
            .onClick(()=>this.onAct(this.action))
        }
      }.width('100%').id('pang-local-task-capsule').padding(S.Dp8).borderRadius(C.ButtonCornerRadius)
        .backgroundColor($r('app.color.miuix_surface_container_high'))
    }else if (this.view.availability === 'active' || this.view.availability === 'unmapped') {
      Button({ type: ButtonType.Normal }) {
        Row({ space: S.Dp8 }) {
          Circle().width(S.Dp8).height(S.Dp8).fill($r('app.color.miuix_primary'))
          Text(this.view.availability === 'unmapped' ? $r('app.string.pang_tasks_unmapped_short') :
            $r('app.string.pang_tasks_known_count', this.view.rows.length))
            .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
          Text($r('app.string.pang_tasks_view')).fontSize(F.Body2)
            .fontColor($r('app.color.eta_settings_primary'))
        }.width('100%').alignItems(VerticalAlign.Center)
      }.id('pang-local-task-capsule').width('100%').constraintSize({ minHeight: C.ButtonMinHeight })
        .padding({ left: C.ButtonPadding.horizontal, right: C.ButtonPadding.horizontal,
          top: C.ButtonPadding.vertical, bottom: C.ButtonPadding.vertical })
        .borderRadius(C.ButtonCornerRadius)
        .backgroundColor($r('app.color.miuix_surface_container_high'))
        .enabled(!this.view.busy)
        .accessibilityText($r('app.string.pang_tasks_title'))
        .onClick(() => { if (!this.view.busy) this.onOpen(); })
    }
  }
}
