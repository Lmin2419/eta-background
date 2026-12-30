// Ported from ui/screens/skills/{AgentSkillsScreen,SkillShareDialog}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). No clipboard read or network access.
import { common } from '@kit.AbilityKit';
import { image } from '@kit.ImageKit';
import { OfflineQrCanvas } from '../../eta/components/OfflineQrCanvas';
import { OfflineQr, offlineQr } from '../../../core/eta/offlineQr';
import { qrPixelMap, qrPng, shareQrPng } from '../../../platform/OfflineQrImage';
import { saveBinary } from '../../../platform/DataFiles';
import { LengthMetrics } from '@kit.ArkUI';
import { pasteboard } from '@kit.BasicServicesKit';
import { skillLink, SKILL_LINK_LENGTH } from '../../../core/eta/skills/skillTransfer';
import { ImportedSkill, reviewSkillLink, skillShareZip } from '../../../core/pang/tools/userSkills';
import { SkillCodec } from '../../../platform/ImportSkill';
import { EtaDialogContent } from '../../eta/components/EtaDialogs';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@CustomDialog
export struct SkillTransferDialog {
  controller?: CustomDialogController;
  source?: ImportedSkill;
  packaged?:()=>Uint8Array;
  onReview: (item: ImportedSkill) => void = () => {};
  @State private input: string = '';
  @State private busy: boolean = false;
  @State private error: boolean = false;
  @State private copied: boolean = false;
  private closed: boolean = false;
  record:(stage:string)=>void=()=>{};
  isCurrent:()=>boolean=()=>true;
  @State private preparing:boolean=false;
  private bitmap:image.PixelMap|undefined=undefined;
  @State private ready:boolean=false;
  @State private qrSave:boolean=false;
  @State private symbol:OfflineQr|undefined=undefined;
  private archive:Uint8Array|undefined=undefined;
  aboutToAppear():void{if(this.source)void this.prepare();}
  aboutToDisappear():void{
    this.closed=true;
    this.archive=undefined;
    if(!this.busy)this.release();
  }
  private release():void{
    const bitmap=this.bitmap;
    this.bitmap=undefined;
    if(!bitmap)return;
    try{
      const released=bitmap.release();
      if(released)void released.catch(()=>{this.record('skill QR release');});
      else this.record('skill QR release');
    }catch(_){this.record('skill QR release');}
  }
  private async prepare():Promise<void>{
    if(!this.source||this.preparing||this.closed)return;
    this.preparing=true;this.error=false;
    let stage='skill ZIP review';
    try{
      const bytes=this.packaged?this.packaged():await skillShareZip(this.source,new SkillCodec());
      if(this.closed)return;
      if(!this.isCurrent())throw Error('SKILL_CHANGED');
      if(!bytes?.byteLength)throw Error('INVALID_ARCHIVE');
      this.archive=bytes;this.ready=true;
      if(this.source.transferLink){
        stage='skill QR create';
        const symbol=offlineQr(this.source.transferLink);
        if(symbol){
          this.symbol=symbol;
        }
      }
    }catch(_){
      this.record(stage);
      if(!this.closed)this.error=true;
    }finally{if(!this.closed)this.preparing=false;}
  }
  private async exportFile(mode:string):Promise<void>{
    if(this.busy||this.closed||!this.source||!this.archive)return;
    this.busy=true;this.error=false;
    let stage='skill share snapshot';
    try{
      if(!this.isCurrent())throw Error('SKILL_CHANGED');
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      if(mode==='link'){
        stage='skill share link';
        if(!this.source.transferLink)throw Error('NO_LINK');
        await context.startAbility({action:'ohos.want.action.sendData',type:'text/plain',
          parameters:{'ohos.extra.param.key.content':this.source.transferLink}});
      }else if(mode==='zip'){
        stage='skill ZIP save';
        if(await saveBinary(context,this.source.id+'.zip',this.archive)&&!this.closed)this.controller?.close();
      }else if(this.symbol){
        stage='skill QR render';
        if(!this.bitmap)this.bitmap=await qrPixelMap(this.symbol);
        if(this.closed)return;
        if(!this.bitmap)throw Error('QR empty');
        if(!this.isCurrent())throw Error('SKILL_CHANGED');
        if(mode==='image'){
          stage='skill QR share';
          await shareQrPng(context,this.bitmap);
        }else{
          stage='skill PNG encode';
          const bytes=await qrPng(this.bitmap);
          if(this.closed)return;
          if(!bytes?.byteLength)throw Error('QR empty');
          if(!this.isCurrent())throw Error('SKILL_CHANGED');
          stage='skill PNG save';
          if(await saveBinary(context,this.source.id+'.png',bytes)&&!this.closed)this.controller?.close();
        }
      }
    }catch(_){
      this.record(stage);
      if(!this.closed){this.error=true;if(mode==='image')this.qrSave=true;}
    }finally{
      if(this.closed)this.release();else this.busy=false;
    }
  }

  private async submit(): Promise<void> {
    if (this.busy || this.closed) return;
    this.busy = true;
    this.error = false;
    try {
      if (this.source) {
        if(!this.isCurrent())throw Error('SKILL_CHANGED');
        // Do not export a stale link if a stored document changed independently.
        const link = this.source.transferLink || '';
        if(this.packaged){
          // Packaged skills are read-only and may never enter the user installer.
          if(skillLink(this.packaged())!==link)throw Error('SKILL_CHANGED');
        }else{
          const preview = await reviewSkillLink(link, new SkillCodec());
          if (preview.id !== this.source.id || preview.instructions !== this.source.instructions ||
            preview.description !== this.source.description ||
            JSON.stringify(preview.references) !== JSON.stringify(this.source.references) ||
            JSON.stringify(preview.assetPaths) !== JSON.stringify(this.source.assetPaths)) throw Error('SKILL_CHANGED');
        }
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
      this.record(this.source?'skill clipboard':'skill link review');
      if (!this.closed) this.error = true;
    } finally {
      if (!this.closed) this.busy = false;else this.release();
    }
  }

  @Builder
  private body() {
    Column({ space: S.Dp12 }) {
      if (this.source) {
        Text(this.source.name).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'))
        Text(this.source.description).fontSize(F.Body2).maxLines(4).textOverflow({ overflow: TextOverflow.Ellipsis })
          .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        if(this.preparing){
          Text($r('app.string.skills_checking_package')).fontSize(F.Body2)
        }else if(!this.ready){
          EtaTextButton({controlId:'skill-export-retry',text:$r('app.string.skill_transfer_share'),onAction:()=>{void this.prepare();}})
        }else{
          if(this.symbol){
            OfflineQrCanvas({symbol:this.symbol,controlId:'skill-qr-preview',label:$r('app.string.skill_transfer_qr')})
              .width(180).height(180).constraintSize({maxWidth:'100%'})
          }
          EtaTextButton({controlId:'skill-save-zip',fill:true,isEnabled:!this.busy,
            text:$r('app.string.skill_transfer_zip'),onAction:()=>{void this.exportFile('zip');}})
          if(this.source.transferLink){
            EtaTextButton({controlId:'skill-share-link',fill:true,isEnabled:!this.busy,
              text:$r('app.string.skill_transfer_link'),onAction:()=>{void this.exportFile('link');}})
          }
          if(this.symbol){
            EtaTextButton({controlId:'skill-share-qr',fill:true,isEnabled:!this.busy,
              text:$r('app.string.skill_transfer_qr'),onAction:()=>{void this.exportFile('image');}})
            if(this.qrSave){
              EtaTextButton({controlId:'skill-save-qr',fill:true,isEnabled:!this.busy,
                text:$r('app.string.skill49_save_png'),onAction:()=>{void this.exportFile('save');}})
            }
          }
        }
      } else {
        TextArea({ text: this.input, placeholder: $r('app.string.skill_transfer_paste') })
          .id('skill-link-input').width('100%').height(112).maxLength(SKILL_LINK_LENGTH + 1)
          .backgroundColor($r('app.color.miuix_surface_container_high')).fontColor($r('app.color.miuix_on_surface'))
          .enabled(!this.busy).onChange((value: string) => { this.input = value; this.error = false; })
      }
      // Reserve the actual translated error height before validation. The field
      // and buttons must stay under the user's fingers as the message appears.
      Column() {
        Text(this.source ? $r('app.string.skill_transfer_failed') : $r('app.string.state_unable_to_read_skill_pack_a53563'))
          .id('skill-link-error').fontSize(F.Body2).fontColor($r('app.color.miuix_error')).textAlign(TextAlign.Center)
      }.width('100%').visibility(this.error ? Visibility.Visible : Visibility.Hidden)
      Flex({ wrap: FlexWrap.Wrap, space: { main: LengthMetrics.vp(S.Dp8), cross: LengthMetrics.vp(S.Dp8) } }) {
        Column() {
          EtaTextButton({ controlId: 'skill-link-dismiss', fill: true,
            text: this.source ? $r('app.string.action_close') : $r('app.string.action_cancel'),
            onAction: (): void => { this.closed = true; this.controller?.close(); } })
        }.flexBasis('112fp').flexGrow(1)
        if(!this.source||this.source.transferLink&&this.ready){
        Column() {
          EtaTextButton({ controlId: 'skill-link-submit', primary: true, fill: true,
            text: this.source ? (this.copied ? $r('app.string.copy_copied') : $r('app.string.ui_copy_4edd1d')) :
              $r('app.string.skill_package_preview'),
            isEnabled: !this.busy && (this.source !== undefined || this.input.trim().length > 0),
            onAction: (): void => { void this.submit(); } })
        }.flexBasis('112fp').flexGrow(1)
        }
      }.width('100%')
    }.width('100%')
  }

  build() {
    EtaDialogContent({ title: this.source ? $r('app.string.skill_transfer_share') : $r('app.string.skill_transfer_paste'),
      content: () => { this.body(); } }).margin(S.Dp16)
  }
}
