// Ported from ui/screens/safety/{ActionTimelineScreen,ReviewOverview38,ReviewPhaseBreakdown39}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// 「AI 操作记录」和点开一次任务的逐步复盘。复盘是同一页带上记录名再开一层，返回时列表还在原来的位置。
import { FoundationController } from '../../../core/foundation/controller';
import { TimelineEntry, TIMELINE_MAX } from '../../../core/pang/phone/actionSafety';
import { PhoneWork } from '../../../core/pang/phone/phoneWork';
import { byDay, daysAgo, DayGroup, exportReview, finalStatus, MapBox, phaseValues, RECORDING_LIMIT, ReviewFile, ReviewFrame, ReviewStep, ReviewTask,
  StepMap, stepMap, stepReason, stepWhy } from '../../../core/pang/phone/screenReview';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { saveReview } from '../../../platform/PhoneReviewExport';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { ListEmptyState } from '../../eta/components/EtaSmallComponents';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { settingText } from '../shell/SettingText';

function clock(at: number): string {
  const date = new Date(at);
  return String(date.getHours()).padStart(2, '0') + ':' + String(date.getMinutes()).padStart(2, '0');
}

@Component
export struct ActionTimelinePage {
  controller: FoundationController | undefined = undefined;
  file: string = '';
  build() {
    Column() {
      if (this.file === '') { TimelineList({ controller: this.controller }) }
      else { ReviewPlayer({ controller: this.controller, file: this.file }) }
    }.width('100%').height('100%')
  }
}

@Component
struct TimelineList {
  controller: FoundationController | undefined = undefined;
  @State private days: DayGroup<TimelineEntry>[] = [];
  @State private runs: ReviewFile[] = [];
  @State private keep: boolean = false;
  @State private loaded: boolean = false;
  private names: Map<string, string> = new Map<string, string>();
  private unwatch?: () => void;
  private mounted: boolean = false;
  aboutToAppear(): void {
    this.mounted = true;
    this.unwatch = this.work()?.subscribe((): void => { if (this.loaded) void this.refresh(); });
    void this.open();
  }
  aboutToDisappear(): void { this.mounted = false; this.unwatch?.(); }
  private work(): PhoneWork | undefined { return this.controller?.ports.phone; }
  private async open(): Promise<void> {
    await this.work()?.load();
    for (const app of await this.work()?.installed() ?? []) this.names.set(app.bundle, app.label);
    for (const app of this.work()?.settings.apps ?? []) if (!this.names.has(app.bundle)) this.names.set(app.bundle, app.label);
    await this.refresh();
  }
  private async refresh(): Promise<void> {
    let runs: ReviewFile[] = [];
    try { runs = await this.work()?.reviews?.recent() ?? []; } catch (_) { runs = []; }
    if (!this.mounted) return;
    this.runs = runs;
    this.days = byDay(this.work()?.timeline ?? []);
    this.keep = this.work()?.keepFrames === true;
    this.loaded = true;
  }
  private day(at: number): string {
    const ago = daysAgo(at, Date.now());
    if (ago === 0) return settingText(this.getUIContext(), 'timeline_today');
    if (ago === 1) return settingText(this.getUIContext(), 'timeline_yesterday');
    const locale = settingText(this.getUIContext(), 'pang_local_diag_locale') || 'zh-CN';
    const week: Intl.DateTimeFormatOptions = { weekday: 'short' };
    const full: Intl.DateTimeFormatOptions = { year: 'numeric', month: 'short', day: 'numeric' };
    return new Intl.DateTimeFormat(locale, ago > 1 && ago < 7 ? week : full).format(new Date(at));
  }
  private action(entry: TimelineEntry): Resource {
    switch (entry.tool) {
      case 'launch_app': return $r('app.string.timeline_launch', entry.detail);
      case 'open_uri': return $r('app.string.timeline_open_uri', entry.detail);
      case 'tap': case 'tap_area': case 'tap_element': return entry.detail === '' ? $r('app.string.timeline_tap_blank') : $r('app.string.timeline_tap', entry.detail);
      case 'long_press': case 'long_press_element': return entry.detail === '' ? $r('app.string.timeline_long_press_blank') : $r('app.string.timeline_long_press', entry.detail);
      case 'type_text': return $r('app.string.timeline_type', Number(entry.detail) || 0);
      case 'press_key': return $r('app.string.timeline_key', entry.detail);
      default: return $r('app.string.timeline_swipe');
    }
  }
  private outcome(entry: TimelineEntry): Resource | undefined {
    switch (entry.outcome) {
      case 'protected': return $r('app.string.timeline_outcome_protected');
      case 'confirm': return $r('app.string.timeline_outcome_confirm');
      case 'failed': return $r('app.string.timeline_outcome_failed');
      default: return undefined;
    }
  }
  private async clear(): Promise<void> {
    try {
      const answer = await this.getUIContext().getPromptAction().showDialog({ title: $r('app.string.timeline_clear_title'),
        buttons: [{ text: $r('app.string.action_cancel'), color: $r('app.color.pang_text_primary') }, { text: $r('app.string.timeline_clear_confirm'), color: $r('app.color.pang_danger') }] });
      if (answer.index === 1) await this.work()?.clearTimeline();
    } catch (_) { /* 关掉对话框就是不清 */ }
  }
  @Builder private setting() {
    EtaSwitchPreference({ controlId: 'review-keep', title: $r('app.string.review_keep'), summary: $r('app.string.review_limits'), checked: this.keep,
      onCheckedChange: (on: boolean): void => { this.work()?.setKeepFrames(on).catch((): void => { void this.refresh(); }); } })
  }
  @Builder private reviews() {
    ForEach(this.runs, (run: ReviewFile) => {
      EtaArrowPreference({ controlId: 'review-' + run.name, title: this.day(run.at) + ' ' + clock(run.at), onAction: (): void => { this.controller?.openLinePage('ActionTimeline', run.name); } })
    }, (run: ReviewFile) => run.name)
  }
  @Builder private row(entry: TimelineEntry) {
    Row({ space: S.Md }) {
      Text(clock(entry.at)).fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary')).margin({ top: 3 })
      Column({ space: S.Xxs }) {
        Text(this.action(entry)).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight + 'fp').fontColor($r('app.color.pang_text_primary')).width('100%')
          .maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis })
        if (entry.bundle !== '') {
          Text(this.names.get(entry.bundle) ?? entry.bundle).fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary')).width('100%')
            .maxLines(1).textOverflow({ overflow: TextOverflow.Ellipsis })
        }
      }.layoutWeight(1)
      if (this.outcome(entry) !== undefined) {
        Text(this.outcome(entry)).fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').padding({ left: S.Sm, right: S.Sm, top: 3, bottom: 3 }).borderRadius(R.Sm)
          .backgroundColor($r('app.color.pang_surface_sunken')).fontColor(entry.outcome === 'failed' ? $r('app.color.pang_danger') : $r('app.color.pang_text_secondary'))
      }
    }.width('100%').padding({ left: S.Lg, right: S.Lg, top: 10, bottom: 10 }).alignItems(VerticalAlign.Top).accessibilityGroup(true)
  }
  @Builder private entries(items: TimelineEntry[]) {
    ForEach(items, (entry: TimelineEntry) => { this.row(entry) }, (entry: TimelineEntry, index: number) => String(entry.at) + '-' + entry.tool + '-' + String(items.length - index))
  }
  @Builder private wipeIcon() { EtaPreferenceIcon({ icon: $r('app.media.ic_rounded_delete') }) }
  @Builder private wipe() {
    EtaArrowPreference({ controlId: 'timeline-clear', title: $r('app.string.timeline_clear'), hasLeading: true,
      startAction: () => { this.wipeIcon() }, onAction: (): void => { void this.clear(); } })
  }
  @Builder private emptyIcon() { Image($r('app.media.ic_rounded_history')).width(24).height(24).fillColor($r('app.color.pang_text_secondary')) }
  @Builder private content() {
    Column() {
      EtaPreferenceGroup({ content: () => { this.setting() } })
      Text($r('app.string.timeline_intro', TIMELINE_MAX)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary'))
        .width('100%').padding({ left: S.Xxxl, right: S.Xxxl, bottom: S.Lg })
      if (this.runs.length > 0) {
        EtaPreferenceGroupTitle({ title: $r('app.string.review_title') })
        EtaPreferenceGroup({ content: () => { this.reviews() } })
      }
      // 还没读完时什么都不说，不先闪一下「没有记录」。
      if (this.loaded && this.days.length === 0 && this.runs.length === 0) {
        ListEmptyState({ title: $r('app.string.timeline_empty'), hasIcon: true, icon: () => { this.emptyIcon() } }).id('timeline-empty')
      }
      ForEach(this.days, (group: DayGroup<TimelineEntry>) => {
        EtaPreferenceGroupTitle({ title: this.day(group.at) })
        EtaPreferenceGroup({ content: () => { this.entries(group.items) } })
      }, (group: DayGroup<TimelineEntry>) => group.key + '-' + String(group.items.length) + '-' + String(group.at))
      if (this.days.length > 0 || this.runs.length > 0) { EtaPreferenceGroup({ content: () => { this.wipe() } }) }
    }.width('100%')
  }
  build() {
    MiuixScaffoldPage({ settingsInsets: true, title: $r('app.string.timeline_title'), content: () => { this.content() }, onBack: (): void => { this.controller?.back(); } })
  }
}

@Component
struct ReviewPlayer {
  controller: FoundationController | undefined = undefined;
  file: string = '';
  @State private task: ReviewTask | undefined = undefined;
  @State private at: number = 0;
  @State private playing: boolean = false;
  @State private include: boolean = false;
  @State private notice: string = '';
  @State private saving: boolean = false;
  private swiper: SwiperController = new SwiperController();
  private timer: number = -1;
  private mounted: boolean = false;
  aboutToAppear(): void { this.mounted = true; void this.load(); }
  aboutToDisappear(): void { this.mounted = false; this.halt(); }
  private async load(): Promise<void> {
    const task = await this.controller?.ports.phone?.reviews?.open(this.file);
    if (!this.mounted) return;
    if (task === undefined) { this.controller?.back(); return; }
    this.at = task.stop === 'DONE' ? 0 : Math.max(0, task.steps.length - 1);
    this.task = task;
  }
  private steps(): ReviewStep[] { return this.task?.steps ?? []; }
  private halt(): void { if (this.timer >= 0) clearInterval(this.timer); this.timer = -1; this.playing = false; }
  private toggle(): void {
    if (this.playing) { this.halt(); return; }
    if (this.at >= this.steps().length - 1) this.swiper.changeIndex(0, false);
    this.playing = true;
    this.timer = setInterval((): void => {
      if (this.at >= this.steps().length - 1) { this.halt(); return; }
      this.swiper.showNext();
    }, 1600);
  }
  private frame(index: number): ReviewFrame | undefined { return this.task?.detail?.frames[String(index)]; }
  private map(index: number): StepMap { return stepMap(this.steps()[index], this.frame(index)); }
  private words(key: string): string { return settingText(this.getUIContext(), key); }
  private final(): ResourceStr {
    const status = finalStatus(this.task?.stop ?? '');
    return status.code === '' ? $r('app.string.review_final_status', this.words(status.key)) : $r('app.string.review_final_status_code', this.words(status.key), status.code);
  }
  private detail(step: ReviewStep): string {
    return [step.decision, step.calls.join(' → '), step.result, String(step.ms) + ' ms'].filter((part: string): boolean => part !== '').join(' · ');
  }
  private phaseColor(index: number): ResourceColor {
    return [$r('app.color.pang_outline_strong'), $r('app.color.pang_text_tertiary'), $r('app.color.pang_text_primary'), $r('app.color.pang_accent'), $r('app.color.pang_text_secondary')][index];
  }
  private phaseName(index: number): string { return this.words(['review39_observe', 'review39_model', 'review39_action', 'review39_wait', 'review39_recheck'][index]); }
  private async export(): Promise<void> {
    if (this.task === undefined || this.saving) return;
    const text = exportReview(this.task, this.include);
    this.saving = true;
    this.notice = '';
    try {
      const saved = await saveReview(this.getUIContext().getHostContext(), text);
      if (this.mounted && saved) this.notice = 'review_saved';
    } catch (_) { if (this.mounted) this.notice = 'review_failed'; }
    if (this.mounted) this.saving = false;
  }
  @Builder private small(text: ResourceStr, color: ResourceColor) {
    Text(text).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight + 'fp').fontColor(color).width('100%')
  }
  @Builder private overview() {
    Column({ space: S.Sm }) {
      Text(this.final()).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight + 'fp').fontColor($r('app.color.pang_text_primary')).width('100%').id('review-final')
      if (this.steps().length >= RECORDING_LIMIT) { this.small($r('app.string.review_recording_limit', RECORDING_LIMIT), $r('app.color.pang_text_secondary')) }
      else if (this.steps().length === 0) { this.small($r('app.string.review_no_recorded_steps'), $r('app.color.pang_text_secondary')) }
    }.width('100%').padding({ left: S.Xxl, right: S.Xxl, top: S.Md, bottom: S.Md })
  }
  @Builder private phases(values: number[]) {
    Column({ space: 6 }) {
      Text($r('app.string.review39_phase_title')).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight + 'fp').fontColor($r('app.color.pang_text_primary')).width('100%')
      this.small($r('app.string.review39_elapsed', this.task?.elapsed ?? 0), $r('app.color.pang_text_secondary'))
      Row() {
        ForEach(values, (value: number, index: number) => {
          if (value > 0) { Row().layoutWeight(value).height(6).backgroundColor(this.phaseColor(index)) }
        }, (value: number, index: number) => String(index) + '-' + String(value))
      }.width('100%').height(6).accessibilityLevel('no')
      ForEach(values, (value: number, index: number) => {
        this.small($r('app.string.review39_phase_value', this.phaseName(index), value), $r('app.color.pang_text_primary'))
      }, (value: number, index: number) => String(index) + ':' + String(value))
      this.small($r('app.string.review39_action_note'), $r('app.color.pang_text_secondary'))
    }.width('100%').padding({ left: S.Xxl, right: S.Xxl, top: S.Sm, bottom: S.Sm })
  }
  @Builder private player() {
    Swiper(this.swiper) {
      ForEach(this.steps(), (_step: ReviewStep, index: number) => {
        ScreenMap({ map: this.map(index), jpeg: this.frame(index)?.jpeg ?? '' })
      }, (_step: ReviewStep, index: number) => String(index))
    }.index(this.at).onChange((index: number): void => { this.at = index; }).loop(false).indicator(false).cachedCount(1).width('100%').height(242)
      .onGestureSwipe((): void => { if (this.playing) this.halt(); })
    Row() {
      Text(String(this.at + 1) + ' / ' + String(this.steps().length)).fontSize(T.Callout).fontColor($r('app.color.pang_text_secondary')).id('review-position')
      Blank()
      EtaTextButton({ controlId: 'review-play', small: true, minHeight: 34, text: this.playing ? $r('app.string.review_pause') : $r('app.string.review_play'), onAction: (): void => this.toggle() })
    }.width('100%').padding({ left: S.Xxl, right: S.Xxl })
  }
  @Builder private share() {
    Column({ space: S.Md }) {
      this.small($r('app.string.review_safe'), $r('app.color.pang_text_secondary'))
      if (this.task?.detail !== undefined) {
        EtaSwitchPreference({ controlId: 'review-include', title: $r('app.string.review_sensitive'), checked: this.include, onCheckedChange: (on: boolean): void => { this.include = on; } })
        if (this.include) { this.small($r('app.string.review_warning'), $r('app.color.pang_danger')) }
      }
      EtaTextButton({ controlId: 'review-export', text: $r('app.string.review_export'), isEnabled: !this.saving, onAction: (): void => { void this.export(); } })
      if (this.notice !== '') { this.small(this.words(this.notice), $r('app.color.pang_text_secondary')) }
    }.width('100%').padding(S.Xxl).alignItems(HorizontalAlign.Start)
  }
  @Builder private step(step: ReviewStep, index: number) {
    Column({ space: S.Xxs }) {
      Text(String(index + 1) + '   ' + this.words(stepReason(step.result))).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight + 'fp').width('100%')
        .fontColor(index === this.at ? $r('app.color.pang_text_primary') : $r('app.color.pang_text_secondary'))
      this.small(this.words(stepWhy(step.why)), $r('app.color.pang_text_secondary'))
      if (index === this.at) {
        Text(this.detail(step)).fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary')).width('100%')
      }
    }.width('100%').padding({ left: S.Xxl, right: S.Xxl, top: S.Md, bottom: S.Md }).accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON)
      .onClick((): void => { this.halt(); this.swiper.changeIndex(index, true); })
  }
  @Builder private content() {
    Column() {
      if (this.task !== undefined) {
        this.overview()
        if (phaseValues(this.task.phase_ms) !== undefined) { this.phases(phaseValues(this.task.phase_ms) as number[]) }
        if (this.steps().length > 0) {
          this.player()
          this.share()
          ForEach(this.steps(), (step: ReviewStep, index: number) => { this.step(step, index) }, (_step: ReviewStep, index: number) => String(index))
        }
      }
    }.width('100%')
  }
  build() {
    MiuixScaffoldPage({ settingsInsets: true, title: $r('app.string.review_title'), content: () => { this.content() }, onBack: (): void => { this.controller?.back(); } })
  }
}

/** 一步的示意图：有打码画面就用它，没有就画控件的框；圆圈是按下去的位置。 */
@Component
struct ScreenMap {
  map: StepMap = { width: 1, height: 1, boxes: [] };
  jpeg: string = '';
  @State private wide: number = 0;
  private readonly tall: number = 194;
  private k(): number { return this.wide > 0 ? Math.min(this.wide / this.map.width, this.tall / this.map.height) : 0; }
  build() {
    Stack() {
      Column() {
        if (this.k() > 0) {
          Stack({ alignContent: Alignment.TopStart }) {
            if (this.jpeg !== '') { Image(this.jpeg).width('100%').height('100%').objectFit(ImageFit.Fill) }
            else {
              ForEach(this.map.boxes, (box: MapBox) => {
                Row().width(Math.max(1, box.width * this.k())).height(Math.max(1, box.height * this.k())).position({ x: box.left * this.k(), y: box.top * this.k() })
                  .border({ width: 1, color: box.click ? $r('app.color.pang_text_secondary') : $r('app.color.pang_outline_strong') })
              }, (_box: MapBox, index: number) => String(index))
            }
            if (this.map.point !== undefined) {
              Row().width(16).height(16).borderRadius(8).border({ width: 2, color: $r('app.color.pang_accent') })
                .position({ x: this.map.point.x * this.k() - 8, y: this.map.point.y * this.k() - 8 })
            }
          }.width(this.map.width * this.k()).height(this.map.height * this.k()).accessibilityLevel('no')
        }
      }.width('100%').height(210).padding(S.Sm).justifyContent(FlexAlign.Center).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
        .onAreaChange((_old: Area, area: Area): void => { const width = Number(area.width) - 2 * S.Sm; if (width > 0 && width !== this.wide) this.wide = width; })
    }.width('100%').padding(S.Lg)
  }
}
