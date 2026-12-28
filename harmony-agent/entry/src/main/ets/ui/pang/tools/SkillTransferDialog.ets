// Ported from ui/screens/skills/{AgentSkillsScreen,SkillShareDialog}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). No clipboard read or network access.
import { pasteboard } from '@kit.BasicServicesKit';
import { SKILL_LINK_LENGTH } from '../../../core/eta/skills/skillTransfer';
import { ImportedSkill, reviewSkillLink } from '../../../core/pang/tools/userSkills';
import { SkillCodec } from '../../../platform/ImportSkill';
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@CustomDialog
export struct SkillTransferDialog {
  controller?: CustomDialogController;
  source?: ImportedSkill;
  onReview: (item: ImportedSkill) => void = () => {};
  @State private input: string = '';
  @State private busy: boolean = false;
  @State private error: boolean = false;
  @State private copied: boolean = false;
  private closed: boolean = false;
  aboutToDisappear(): void { this.closed = true; }

  private async submit(): Promise<void> {
    if (this.busy || this.closed) return;
    this.busy = true;
    this.error = false;
    try {
      if (this.source) {
        // Do not export a stale link if a stored document changed independently.
        const link = this.source.transferLink || '';
        const preview = await reviewSkillLink(link, new SkillCodec());
        if (preview.id !== this.source.id || preview.instructions !== this.source.instructions ||
          preview.description !== this.source.description ||
          JSON.stringify(preview.references) !== JSON.stringify(this.source.references) ||
          JSON.stringify(preview.assetPaths) !== JSON.stringify(this.source.assetPaths)) throw Error('SKILL_CHANGED');
        if (this.closed) return;
        const data = pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, link);
        const property = data.getProperty();
        property.shareOption = pasteboard.ShareOption.LOCALDEVICE;
        data.setProperty(property);
        if (data.getProperty().shareOption !== pasteboard.ShareOption.LOCALDEVICE) throw Error('LOCAL_ONLY');
        await pasteboard.getSystemPasteboard().setData(data);
        if (!this.closed) this.copied = true;
      } else {
        const item = await reviewSkillLink(this.input, new SkillCodec());
        if (this.closed) return;
        this.onReview(item);
        this.controller?.close();
      }
    } catch (_) {
      if (!this.closed) this.error = true;
    } finally {
      if (!this.closed) this.busy = false;
    }
  }

  @Builder
  private body() {
    Column({ space: S.Dp12 }) {
      if (this.source) {
        Text(this.source.name).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'))
        Text(this.source.description).fontSize(F.Body2).maxLines(4).textOverflow({ overflow: TextOverflow.Ellipsis })
          .fontColor($r('app.color.miuix_on_surface_variant_summary'))
      } else {
        TextArea({ text: this.input, placeholder: $r('app.string.skill_transfer_paste') })
          .id('skill-link-input').width('100%').height(112).maxLength(SKILL_LINK_LENGTH + 1)
          .backgroundColor($r('app.color.miuix_surface_container_high')).fontColor($r('app.color.miuix_on_surface'))
          .enabled(!this.busy).onChange((value: string) => { this.input = value; this.error = false; })
      }
      if (this.error) {
        Text(this.source ? $r('app.string.skill_transfer_failed') : $r('app.string.state_unable_to_read_skill_pack_a53563'))
          .id('skill-link-error').fontSize(F.Body2).fontColor($r('app.color.miuix_error'))
      }
      MiuixDialogActions({ confirmId: 'skill-link-submit', cancelId: 'skill-link-dismiss',
        confirmText: this.source ? (this.copied ? $r('app.string.copy_copied') : $r('app.string.ui_copy_4edd1d')) :
          $r('app.string.skill_package_preview'),
        confirmEnabled: !this.busy && (this.source !== undefined || this.input.trim().length > 0),
        cancelText: this.source ? $r('app.string.action_close') : $r('app.string.action_cancel'),
        onConfirm: () => { void this.submit(); },
        onCancel: (): void => { this.closed = true; this.controller?.close(); } })
    }.width('100%')
  }

  build() {
    EtaDialogContent({ title: this.source ? $r('app.string.skill_transfer_link') : $r('app.string.skill_transfer_paste'),
      content: () => { this.body(); } }).margin(S.Dp16)
  }
}
