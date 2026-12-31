// Ported from ui/screens/safety/ActionSafetyScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { CriticalKind, DEFAULT_PROTECTED, defaultSafety, ProtectedApp, SafetySettings } from '../../../core/pang/phone/actionSafety';
import { PhoneWork } from '../../../core/pang/phone/phoneWork';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaSearchField } from '../../eta/components/EtaSearchField';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct ActionSafetyPage {
  controller: FoundationController | undefined = undefined;
  @State private settings: SafetySettings = defaultSafety();
  @State private installed: ProtectedApp[] = [];
  @State private adding: boolean = false;
  @State private query: string = '';
  private unwatch?: () => void;
  private mounted: boolean = false;
  aboutToAppear(): void {
    this.mounted = true;
    this.unwatch = this.work()?.subscribe((): void => this.refresh());
    this.refresh();
    void this.load();
  }
  aboutToDisappear(): void { this.mounted = false; this.unwatch?.(); }
  private work(): PhoneWork | undefined { return this.controller?.ports.phone; }
  private refresh(): void { this.settings = this.work()?.settings ?? defaultSafety(); }
  private async load(): Promise<void> {
    await this.work()?.load();
    const apps = await this.work()?.installed() ?? [];
    if (this.mounted) this.installed = apps;
  }
  private preset(app: ProtectedApp): boolean { return DEFAULT_PROTECTED.some((item: ProtectedApp): boolean => item.bundle === app.bundle); }
  private present(app: ProtectedApp): boolean {
    // 手机没连上时不知道装了什么，全列出来。
    return this.installed.length === 0 || this.installed.some((item: ProtectedApp): boolean => item.bundle === app.bundle || item.label === app.label);
  }
  /** 预设名单里是安卓的包名，在鸿蒙上按应用名认；显示这台手机上真正的包名，没查到就不显示。 */
  private bundleOf(app: ProtectedApp): string {
    const same = this.installed.find((item: ProtectedApp): boolean => item.bundle === app.bundle) ?? this.installed.find((item: ProtectedApp): boolean => item.label === app.label);
    return same !== undefined ? same.bundle : this.preset(app) ? '' : app.bundle;
  }
  private shown(): ProtectedApp[] { return this.settings.apps.filter((app: ProtectedApp): boolean => this.present(app) || !this.preset(app)); }
  private hidden(): number { return this.settings.apps.length - this.shown().length; }
  private candidates(): ProtectedApp[] {
    const q = this.query.trim().toLowerCase();
    return this.installed.filter((app: ProtectedApp): boolean => !this.settings.apps.some((item: ProtectedApp): boolean => item.bundle === app.bundle) &&
      (q === '' || app.label.toLowerCase().includes(q) || app.bundle.toLowerCase().includes(q)));
  }
  private save(apps: ProtectedApp[], confirm: CriticalKind[]): void {
    const next: SafetySettings = { apps: apps, confirm: confirm };
    this.work()?.saveSettings(next).catch((): void => {
      this.getUIContext().getPromptAction().showToast({ message: $r('app.string.review_failed') });
    });
  }
  private toggle(kind: CriticalKind, on: boolean): void {
    const rest = this.settings.confirm.filter((item: CriticalKind): boolean => item !== kind);
    this.save(this.settings.apps, on ? rest.concat([kind]) : rest);
  }
  private async remove(app: ProtectedApp): Promise<void> {
    try {
      const answer = await this.getUIContext().getPromptAction().showDialog({ title: $r('app.string.safety_apps_remove_title', app.label), message: $r('app.string.safety_apps_remove_message'),
        buttons: [{ text: $r('app.string.action_cancel'), color: $r('app.color.pang_text_primary') }, { text: $r('app.string.safety_apps_remove'), color: $r('app.color.pang_danger') }] });
      if (answer.index === 1 && this.mounted) this.save(this.settings.apps.filter((item: ProtectedApp): boolean => item.bundle !== app.bundle), this.settings.confirm);
    } catch (_) { /* 关掉对话框就是不移出 */ }
  }
  @Builder private icon(image: Resource) { EtaPreferenceIcon({ icon: image }) }
  @Builder private confirms() {
    EtaSwitchPreference({ controlId: 'safety-pay', title: $r('app.string.safety_confirm_pay'), summary: $r('app.string.safety_confirm_pay_summary'), hasLeading: true,
      checked: this.settings.confirm.includes('pay'), startAction: () => { this.icon($r('app.media.pang_symbol_payments')) }, onCheckedChange: (on: boolean): void => this.toggle('pay', on) })
    EtaSwitchPreference({ controlId: 'safety-send', title: $r('app.string.safety_confirm_send'), summary: $r('app.string.safety_confirm_send_summary'), hasLeading: true,
      checked: this.settings.confirm.includes('send'), startAction: () => { this.icon($r('app.media.pang_symbol_send')) }, onCheckedChange: (on: boolean): void => this.toggle('send', on) })
    EtaSwitchPreference({ controlId: 'safety-delete', title: $r('app.string.safety_confirm_delete'), summary: $r('app.string.safety_confirm_delete_summary'), hasLeading: true,
      checked: this.settings.confirm.includes('delete'), startAction: () => { this.icon($r('app.media.ic_rounded_delete')) }, onCheckedChange: (on: boolean): void => this.toggle('delete', on) })
  }
  @Builder private apps() {
    ForEach(this.shown(), (app: ProtectedApp) => {
      EtaArrowPreference({ controlId: 'safety-app-' + app.bundle, title: app.label, summary: this.bundleOf(app), hasLeading: true,
        startAction: () => { this.icon($r('app.media.ic_rounded_shield')) }, onAction: (): void => { void this.remove(app); } })
    }, (app: ProtectedApp) => app.bundle)
    EtaArrowPreference({ controlId: 'safety-add', title: $r('app.string.safety_apps_add'), summary: this.installed.length === 0 ? $r('app.string.phone_apps_need_link') : '',
      isEnabled: this.installed.length > 0, hasLeading: true, startAction: () => { this.icon($r('app.media.ic_rounded_add')) },
      onAction: (): void => { this.query = ''; this.adding = true; } })
    EtaArrowPreference({ controlId: 'safety-reset', title: $r('app.string.safety_apps_reset'), hasLeading: true, startAction: () => { this.icon($r('app.media.ic_rounded_restart_alt')) },
      onAction: (): void => this.save(defaultSafety().apps, this.settings.confirm) })
  }
  @Builder private log() {
    EtaArrowPreference({ controlId: 'safety-timeline', title: $r('app.string.timeline_title'), summary: $r('app.string.timeline_summary'), hasLeading: true,
      startAction: () => { this.icon($r('app.media.ic_rounded_history')) }, onAction: (): void => { this.controller?.openLinePage('ActionTimeline'); } })
  }
  @Builder private note(text: ResourceStr) {
    Text(text).fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary'))
      .width('100%').padding({ left: S.Xxxl, right: S.Xxxl, bottom: S.Lg })
  }
  @Builder private picker() {
    Column({ space: S.Sm }) {
      EtaSearchField({ value: this.query, label: $r('app.string.safety_apps_search'), controlId: 'safety-app-search', onValueChange: (value: string): void => { this.query = value; } })
      List() {
        ForEach(this.candidates(), (app: ProtectedApp) => {
          ListItem() {
            Column() {
              Text(app.label).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight + 'fp').fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis })
              Text(app.bundle).fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary')).maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis })
            }.width('100%').alignItems(HorizontalAlign.Start).constraintSize({ minHeight: S.RowMinHeight }).justifyContent(FlexAlign.Center).padding({ left: S.Xs, right: S.Xs })
              .accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON)
              .onClick((): void => { this.adding = false; this.save(this.settings.apps.concat([app]), this.settings.confirm); })
          }
        }, (app: ProtectedApp) => app.bundle)
      }.width('100%').layoutWeight(1).scrollBar(BarState.Off)
    }.width('100%').height('100%').padding({ left: S.Lg, right: S.Lg, bottom: S.Lg })
  }
  @Builder private content() {
    Column() {
      EtaPreferenceGroupTitle({ title: $r('app.string.safety_confirm_group') })
      EtaPreferenceGroup({ content: () => { this.confirms() } })
      this.note($r('app.string.safety_confirm_note'))
      EtaPreferenceGroupTitle({ title: $r('app.string.safety_apps_group') })
      EtaPreferenceGroup({ content: () => { this.apps() } })
      this.note($r('app.string.safety_apps_note'))
      if (this.hidden() > 0) { this.note($r('app.string.safety_apps_hidden_defaults', this.hidden())) }
      EtaPreferenceGroupTitle({ title: $r('app.string.safety_log_group') })
      EtaPreferenceGroup({ content: () => { this.log() } })
    }.width('100%').bindSheet($$this.adding, this.picker, { height: SheetSize.LARGE, title: { title: $r('app.string.safety_apps_add') }, backgroundColor: $r('app.color.pang_surface') })
  }
  build() {
    MiuixScaffoldPage({ settingsInsets: true, title: $r('app.string.safety_title'), content: () => { this.content() }, onBack: (): void => { this.controller?.back(); } })
  }
}
