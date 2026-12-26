// 随身助手原创代码：PANG 40 D6 本应用运行提示，不是系统悬浮窗。
import { LocalTaskView, unavailableLocalTaskView } from '../../core/tasks/localTaskView';
import { EtaComponentSizes as S, EtaControlDefaults as C, MiuixFontSizes as F } from '../../core/eta/tokens';

@Component
export struct PangTaskCapsule {
  @Prop view: LocalTaskView = unavailableLocalTaskView();
  onOpen: () => void = () => {};

  build() {
    if (this.view.availability === 'active' || this.view.availability === 'unmapped') {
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
