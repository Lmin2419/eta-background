// PANG 原创代码（40 号工单第 1 步）：闪控球单独试验包，和 PANG 主应用互不影响。
// 系统不答应时，把系统的原话记进报告。
import { common, Want } from '@kit.AbilityKit';
import { floatingBall } from '@kit.ArkUI';
import { BusinessError, deviceInfo, pasteboard } from '@kit.BasicServicesKit';

function said(error: Object): string {
  const e = error as BusinessError;
  return (e.code ? '错误码 ' + String(e.code) + '，' : '') + String(e.message || '没有说明').slice(0, 120);
}

@Entry
@Component
struct Index {
  @StorageProp('front') @Watch('moved') private front: boolean = true;
  @State private shown: boolean = false;
  @State private busy: boolean = false;
  @State private lines: string[] = [];
  @State private copied: string = '';
  private ball: floatingBall.FloatingBallController | undefined = undefined;
  private changes: number = 0;
  private began: number = 0;

  private clicked = (): void => { this.note('✓ 收到点球'); void this.comeBack(); };
  private stateChanged = (state: floatingBall.FloatingBallState): void => {
    this.shown = state === floatingBall.FloatingBallState.STARTED;
    this.note(this.shown ? '· 系统说：球出来了' : '· 系统说：球关了');
    if (!this.shown) this.release();
  };

  private note(line: string): void {
    if (this.began === 0) this.began = Date.now();
    this.lines = this.lines.concat(line + '（' + String(Math.round((Date.now() - this.began) / 1000)) + ' 秒）').slice(-30);
  }
  private moved(): void { if (this.ball !== undefined) this.note(this.front ? '· 回到试验页' : '· 离开试验页'); }
  private params(): floatingBall.FloatingBallParams {
    const params: floatingBall.FloatingBallParams = {
      template: floatingBall.FloatingBallTemplate.NORMAL, title: 'PANG', content: this.changes === 0 ? '正在试' : '换过 ' + String(this.changes) + ' 次',
    };
    return params;
  }
  private release(): void {
    const ball = this.ball;
    this.ball = undefined;
    if (ball === undefined) return;
    try { ball.off('click', this.clicked); ball.off('stateChange', this.stateChanged); } catch (error) { this.note('· 取消监听：' + said(error as Object)); }
  }

  private async show(): Promise<void> {
    if (this.busy || this.shown) return;
    this.busy = true;
    try {
      const enabled = floatingBall.isFloatingBallEnabled();
      this.note(enabled ? '✓ 这台手机支持闪控球' : '✕ 系统说这台手机没有开放闪控球');
      if (enabled) {
        this.release();
        this.changes = 0;
        const ball = await floatingBall.create({ context: this.getUIContext().getHostContext() as common.UIAbilityContext });
        this.ball = ball;
        ball.on('click', this.clicked);
        ball.on('stateChange', this.stateChanged);
        await ball.startFloatingBall(this.params());
        this.shown = true;
        this.note('✓ 显示');
      }
    } catch (error) { this.note('✕ 显示：' + said(error as Object)); this.release(); this.shown = false; }
    this.busy = false;
  }
  private async change(): Promise<void> {
    if (this.busy || this.ball === undefined) return;
    this.busy = true; this.changes++;
    try { await this.ball.updateFloatingBall(this.params()); this.note('✓ 换文字：第 ' + String(this.changes) + ' 次'); }
    catch (error) { this.note('✕ 换文字：' + said(error as Object)); }
    this.busy = false;
  }
  private async comeBack(): Promise<void> {
    if (this.ball === undefined) return;
    const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
    const want: Want = { bundleName: context.abilityInfo.bundleName, abilityName: context.abilityInfo.name };
    try { await this.ball.restoreMainWindow(want); this.note('✓ 点球回到应用'); }
    catch (error) { this.note('✕ 点球回到应用：' + said(error as Object)); }
  }
  /** 接口答应了不等于球真没了：要等系统说「关了」才算。 */
  private async close(): Promise<void> {
    if (this.busy || this.ball === undefined) return;
    this.busy = true;
    try {
      await this.ball.stopFloatingBall();
      for (let i = 0; i < 25 && this.shown; i++) await new Promise<void>((resolve: () => void): void => { setTimeout(resolve, 200); });
      this.note(this.shown ? '✕ 关掉：接口答应了，5 秒里系统没说球关了' : '✓ 关掉');
    } catch (error) { this.note('✕ 关掉：' + said(error as Object)); }
    this.busy = false;
  }
  private async copy(): Promise<void> {
    const head = ['PANG 闪控球试验 0.9.40', '系统：' + deviceInfo.osFullName + '（API ' + String(deviceInfo.sdkApiVersion) + '）'];
    try {
      const data = pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, head.concat(this.lines.length > 0 ? this.lines : ['还没有试']).join('\n'));
      await pasteboard.getSystemPasteboard().setData(data);
      this.copied = 'ok';
    } catch (_) { this.copied = 'bad'; }
  }

  @Builder private action(item: ActionItem) {
    Button({ type: ButtonType.Capsule }) {
      Text(item.text).fontSize(17).fontColor($r('app.color.on_ink'))
    }.width('100%').height(48).backgroundColor($r('app.color.ink')).enabled(item.on).opacity(item.on ? 1 : 0.35)
      .onClick(item.tap)
  }
  build() {
    Scroll() {
      Column({ space: 14 }) {
        Text($r('app.string.title')).fontSize(28).fontWeight(FontWeight.Medium).fontColor($r('app.color.ink')).width('100%')
        Text($r('app.string.intro')).fontSize(15).fontColor($r('app.color.muted')).width('100%')
        this.action({ text: $r('app.string.show'), on: !this.busy && !this.shown, tap: (): void => { void this.show(); } })
        this.action({ text: $r('app.string.change'), on: !this.busy && this.shown, tap: (): void => { void this.change(); } })
        Text($r('app.string.tap_hint')).fontSize(17).fontColor($r('app.color.ink')).width('100%')
        this.action({ text: $r('app.string.close'), on: !this.busy && this.shown, tap: (): void => { void this.close(); } })
        if (this.lines.length > 0) {
          Text(this.lines.join('\n')).fontSize(15).lineHeight(24).fontColor($r('app.color.ink')).width('100%')
            .padding(16).backgroundColor($r('app.color.card')).borderRadius(20)
        }
        this.action({ text: $r('app.string.copy'), on: true, tap: (): void => { void this.copy(); } })
        if (this.copied !== '') {
          Text(this.copied === 'ok' ? $r('app.string.copied') : $r('app.string.copy_failed')).fontSize(15).fontColor($r('app.color.muted')).width('100%')
        }
      }.width('100%').padding({ left: 20, right: 20, top: 24, bottom: 24 }).constraintSize({ maxWidth: 560 })
    }.width('100%').height('100%').align(Alignment.Top).scrollBar(BarState.Off).backgroundColor($r('app.color.page'))
  }
}

interface ActionItem {
  text: Resource;
  on: boolean;
  tap: () => void;
}
