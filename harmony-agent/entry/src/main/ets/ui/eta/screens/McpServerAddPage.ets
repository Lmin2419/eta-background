// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/mcp/{McpServersScreen,McpOAuthControls}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Keep the same drafts and cancellation generation as the list.
import { FoundationController } from '../../../core/foundation/controller';
import { McpUiState, emptyMcpState } from '../../../core/eta/mcp/mcpUiStore';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../components/EtaControls';
import { EtaArrowPreference } from '../components/EtaPreferenceRow';
import { MiuixBackButton } from '../components/MiuixBackButton';
import { mcpNotice } from './McpDialogs';

type McpAddAuth = 'none' | 'bearer' | 'oauth';
type McpAddField = 'name' | 'url' | 'token';

@Component
export struct McpServerAddPage {
  @Provide('etaPreferenceTheme') preferenceTheme: boolean = true;
  @Prop @Watch('detected') view: McpUiState = emptyMcpState();
  owner: FoundationController | undefined = undefined;
  @State private mode: McpAddAuth = 'none';
  @State private expanded: boolean = false;
  @State private clientId: string = '';
  @State private scope: string = '';

  // Publishing the entire navigation state on each onChange can replace
  // the focused native field between key events. Commit one draft on submit.
  @State private name: string = '';
  @State private url: string = '';
  @State private token: string = '';
  @State private edited: boolean = false;
  aboutToAppear(): void {
    this.name = this.view.draft.name;
    this.url = this.view.draft.url;
    this.token = this.view.draft.token;
  }

  private detected():void{
    if(this.view.notice==='oauth_detected'&&!this.edited&&this.mode==='none')this.mode='oauth';
  }

  private update(kind: McpAddField, value: string): void {
    if (kind === 'name') this.name = value;
    else if (kind === 'url') this.url = value;
    else this.token = value;
    this.edited = true;
  }

  private confirm(): void {
    if (this.view.working) return;
    this.edited = false;
    this.owner?.mcp?.stageAdd({ name: this.name, url: this.url, token: this.mode === 'bearer' ? this.token : '' });
    if (this.mode === 'oauth') {
      void this.owner?.mcp?.login(this.clientId,this.scope);
    } else {
      void this.owner?.mcp?.add(this.mode);
    }
  }

  private actionTitle(): Resource {
    if (this.view.working) return $r('app.string.mcp_connecting');
    return this.mode === 'oauth' ? $r('app.string.mcp_oauth_authorize_and_add') : $r('app.string.mcp_add_server');
  }

  private value(kind: McpAddField): string {
    if (kind === 'name') return this.name;
    return kind === 'url' ? this.url : this.token;
  }

  @Builder
  private field(label: Resource, kind: McpAddField) {
    Stack({ alignContent: Alignment.Start }) {
      TextInput({ text: this.value(kind) }).id('mcp-add-' + kind).width('100%')
        .constraintSize({ minHeight: S.Dp56 }).padding({ left: S.Dp16, right: S.Dp16 })
        .backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(S.Dp16)
        .fontColor($r('app.color.miuix_on_surface')).fontSize(F.Body1)
        .type(kind === 'token' ? InputType.Password : kind === 'url' ? InputType.URL : InputType.Normal)
        .enabled(!this.view.working).enableAutoFill(false).showPasswordIcon(false)
        .accessibilityText(label).onChange((text: string) => { this.update(kind, text); })
      Text(label).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .visibility(this.value(kind) ? Visibility.Hidden : Visibility.Visible)
        .padding({ left: S.Dp16, right: S.Dp16 }).hitTestBehavior(HitTestMode.None).accessibilityLevel('no')
    }.width('100%')
  }

  @Builder
  private segment(label: Resource, mode: McpAddAuth) {
    Button({ type: ButtonType.Capsule }) {
      Text(label).textAlign(TextAlign.Center).fontSize(F.Body2).fontColor(this.mode === mode ?
        $r('app.color.miuix_on_surface') : $r('app.color.miuix_on_surface_variant_summary'))
    }.layoutWeight(1).constraintSize({ minHeight: S.Dp48 }).padding(S.Dp4).id('mcp-auth-' + mode)
      .backgroundColor(this.mode === mode ? $r('app.color.miuix_background') : $r('app.color.eta_transparent'))
      .enabled(!this.view.working).accessibilityText(label).accessibilitySelected(this.mode === mode)
      .onClick(() => {
        this.mode = mode;
        this.edited = true;
      })
  }

  @Builder
  private auth() {
    Column({ space: S.Dp4 }) {
      Text($r('app.string.mcp_auth_method')).width('100%').fontSize(F.Footnote1)
        .fontColor($r('app.color.miuix_on_surface_variant_summary'))
      Row() {
        this.segment($r('app.string.mcp_auth_mode_none'), 'none')
        this.segment($r('app.string.mcp_auth_mode_bearer'), 'bearer')
        this.segment($r('app.string.mcp_auth_mode_oauth'), 'oauth')
      }.padding(S.Dp4).width('100%').backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(S.Dp24)
    }.width('100%')
    if (this.mode === 'bearer') {
      this.field($r('app.string.mcp_bearer_token'), 'token')
    } else if (this.mode === 'oauth') {
      Text(this.view.working ? (this.view.waitingBrowser ? $r('app.string.mcp_oauth_waiting_browser') : $r('app.string.mcp_oauth_discovering')) : $r('app.string.mcp_oauth_add_hint'))
        .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      EtaArrowPreference({ controlId: 'mcp-add-advanced', title: $r('app.string.mcp_oauth_advanced_options'),
        summary: $r('app.string.mcp_oauth_advanced_summary'), isEnabled: !this.view.working, holding: this.expanded,
        onAction: () => { this.expanded = !this.expanded; } })
      if (this.expanded) {
        TextInput({ placeholder: $r('app.string.mcp_oauth_client_id_optional'), text: this.clientId })
          .id('mcp-add-client').width('100%').constraintSize({ minHeight: S.Dp56 }).borderRadius(S.Dp16)
          .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary_variant'))
          .enabled(!this.view.working).enableAutoFill(false).onChange((value: string) => { this.clientId = value; })
        TextInput({ placeholder: $r('app.string.mcp_oauth_scope_optional'), text: this.scope })
          .id('mcp-add-scope').width('100%').fontSize(F.Body1).borderRadius(S.Dp16)
          .fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary_variant'))
          .enabled(!this.view.working).enableAutoFill(false).onChange((value:string)=>{this.scope=value;})
      }
    }
  }

  build() {
    Column() {
      Row({ space: S.Dp4 }) {
        MiuixBackButton({ onAction: () => { this.owner?.mcp?.dismiss(); } })
        Text($r('app.string.mcp_add_server')).layoutWeight(1).fontSize(F.Title4)
          .fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_background'))
      }.width('100%').constraintSize({ minHeight: S.Dp56 })
      Scroll() {
        Column({ space: S.Dp12 }) {
          this.field($r('app.string.mcp_server_name'), 'name')
          this.field($r('app.string.mcp_server_url'), 'url')
          this.auth()
        }.width('100%').padding({ left: S.Dp16, right: S.Dp16 })
      }.width('100%').flexShrink(1).scrollBar(BarState.Auto)
      Row({ space: S.Dp8 }) {
        EtaTextButton({
          controlId: 'mcp-add-cancel', text: $r('app.string.action_cancel'), fill: true,
          onAction: () => { this.owner?.mcp?.dismiss(); }
        }).layoutWeight(1)
        EtaTextButton({
          controlId: 'mcp-add-confirm', text: this.actionTitle(), fill: true, primary: true,
          isEnabled: !this.view.working && (this.mode !== 'oauth' || this.owner?.mcp?.supportsOAuth === true),
          onAction: () => this.confirm()
        }).layoutWeight(1)
      }.width('100%').padding(S.Dp16)
      // Keep the action row at the same position when validation or the
      // connection fails. A longer translated notice scrolls independently.
      Scroll() {
        Column() {
          if (this.view.notice && !this.edited) {
            Text(mcpNotice(this.view.notice, this.view.noticeCount)).id('mcp-add-error').width('100%')
              .fontSize(F.Body2).fontColor($r('app.color.miuix_error'))
          }
        }.width('100%')
      }.width('100%').height('48fp').align(Alignment.Top).scrollBar(BarState.Auto)
        .padding({ left: S.Dp16, right: S.Dp16 })
    }.width('100%').height('100%').backgroundColor($r('app.color.miuix_background'))
  }
}
