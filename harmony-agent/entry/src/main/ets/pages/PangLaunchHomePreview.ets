// Previewer cannot deliver OS Wants. Keep the event sources outside the
// application shell and route each event to the normal cold/warm handlers.
import { preparePreviewNotices } from '../core/foundation/previewNotices';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangLaunchHomePreview {
  @State private state: ShellState = emptyShellState();
  private controller = previewController();
  private unsubscribe: (() => void) | undefined;

  aboutToAppear(): void {
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme', false);
    this.unsubscribe = this.controller.subscribe((): void => { this.state = this.controller.snapshot(); });
    void preparePreviewNotices(this.controller).then(() => this.controller.initialize());
  }
  aboutToDisappear(): void { this.unsubscribe?.(); }
  onBackPress(): boolean { return this.controller.back(); }

  @Builder
  private source(name: string) {
    Button(name).id('preview-want-' + name)
      .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary'))
      .height(48).layoutWeight(1)
      .onClick(() => {
        if (name === 'tasks' || name === 'new_chat') {
          void this.controller.launchFromDesktop(name, '');
        } else {
          void this.controller.receiveShare(name === 'share' ? [{ text: 'incoming48' }] : [], 'fixture.pang');
        }
      })
  }
  build() {
    Column() {
      Column() {
        AgentAppShell({ state: this.state, keyboardVisible: false, preview: true, controller: this.controller })
      }.layoutWeight(1).width('100%')
      Row() {
        this.source('tasks')
        this.source('new_chat')
        this.source('share')
        this.source('empty')
      }.width('100%')
    }.width('100%').height('100%')
  }
}
