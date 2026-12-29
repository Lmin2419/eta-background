// CharacterQrPreference.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';
import { LocalRole } from '../../../core/role/localRoleLibrary';
import { shareCharacterLink } from '../../../core/pang/library/characterCodec';
import { OfflineQr,offlineQr } from '../../../core/eta/offlineQr';
import { NativeCardEncoding } from '../../../platform/CharacterFiles';
import { exportName } from '../../../platform/CharacterExport';
import { saveBinary } from '../../../platform/DataFiles';
import { qrPixelMap,qrPng,shareQrPng } from '../../../platform/OfflineQrImage';
import { OfflineQrCanvas } from '../../eta/components/OfflineQrCanvas';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { PangSpacing as G,PangTypography as T } from '../../../core/eta/pangTokens';
import { sendCharacterLink } from './CharacterSharePreference';

@Component
export struct CharacterQrPreference {
  @Require @Prop role:LocalRole;
  @Prop isEnabled:boolean=true;
  controller?:FoundationController;
  exportFile:()=>void=()=>{};
  onFailure:()=>void=()=>{};
  private link:string='';
  private symbol:OfflineQr|undefined=undefined;
  private symbolSide:number=260;
  @State private showing:boolean=false;
  @State private sharing:boolean=false;
  @State private failed:boolean=false;
  @State private saved:boolean=false;

  private fit(symbol:OfflineQr):number{
    const ui=this.getUIContext(),modules=symbol.side+8;
    let limit=ui.vp2px(260);
    try{
      const name=ui.getWindowName();
      if(name){
        const bounds=window.findWindow(name).getWindowProperties().windowRect;
        const available=Math.min(bounds.height*.34,bounds.width-ui.vp2px(G.Xl*2));
        if(Number.isFinite(available)&&available>0)limit=Math.min(limit,available);
      }
    }catch(_){}
    // Render full pixels per module. A miniature viewport must not silently
    // offer a blank or unreadable image. The link remains available.
    return ui.px2vp(Math.floor(Math.round(limit)/modules)*modules);
  }
  private open():void{
    if(!this.isEnabled||this.showing||this.sharing)return;
    this.failed=false;this.saved=false;
    try{
      this.link=shareCharacterLink(this.role,this.controller?.ports.characterEncoding||new NativeCardEncoding())||'';
      const symbol=offlineQr(this.link);
      this.symbolSide=symbol?this.fit(symbol):0;
      this.symbol=symbol&&this.symbolSide>0?symbol:undefined;
      this.showing=true;
    }catch(_){
      this.controller?.log('app','character.qr.encode');
      this.onFailure();
    }
  }
  private async send(save:boolean):Promise<void>{
    if(this.sharing||!this.showing||!this.controller)return;
    const symbol=this.symbol,link=this.link;
    this.sharing=true;this.failed=false;this.saved=false;
    let stage='character.qr.prepare';
    try{
      const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
      if(!symbol){
        if(link){
          stage='character.qr.share.link';
          await sendCharacterLink(context,this.controller,link);
        }else{
          this.showing=false;
          this.exportFile();
        }
        return;
      }
      stage='character.qr.bitmap';
      const bitmap=await qrPixelMap(symbol);
      try{
        if(save){
          stage='character.qr.save';
          const name=exportName(context,this.role.name,'png').replace(/\.png$/,'-QR.png');
          this.saved=await saveBinary(context,name,await qrPng(bitmap));
        }else{
          stage='character.qr.share';
          await shareQrPng(context,bitmap);
        }
      }finally{await bitmap.release();}
    }catch(_){
      this.controller?.log('app',stage);
      this.failed=true;
    }finally{this.sharing=false;}
  }
  @Builder private sheet(){
    Column({space:G.Lg}){
      Text($r('app.string.role_qr_title')).fontSize(T.Headline).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary'))
      Text(this.symbol?$r('app.string.role_qr_hint'):this.link?$r('app.string.role_qr_use_link'):$r('app.string.role_qr_large'))
        .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%').id('character-qr-info')
      if(this.symbol){
        OfflineQrCanvas({symbol:this.symbol,controlId:'character-qr-image',label:$r('app.string.role_qr_image',this.role.name)})
          .width(this.symbolSide).height(this.symbolSide)
      }
      if(this.failed){
        Text($r('app.string.character_error_export')).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))
          .id('character-qr-failed')
      }else if(this.saved){
        Text($r('app.string.character_notice_exported')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .id('character-qr-saved')
      }
      MiuixDialogActions({confirmText:this.symbol?$r('app.string.role_qr_send'):this.link?$r('app.string.role_link_share'):
        $r('app.string.character_action_export_json'),cancelText:$r('app.string.action_close'),
        cancelEnabled:!this.sharing,confirmEnabled:!this.sharing,confirmId:'character-qr-share',cancelId:'character-qr-close',
        onCancel:()=>{this.showing=false;},onConfirm:()=>{void this.send(false);}})
      if(this.symbol){
        EtaTextButton({controlId:'character-qr-save',text:$r('app.string.action_save'),
          ghost:true,isEnabled:!this.sharing,onAction:()=>{void this.send(true);}})
      }
    }.width('100%').padding(G.Xl)
  }
  build(){
    EtaArrowPreference({controlId:'character-qr-open',title:$r('app.string.role_qr_title'),isEnabled:this.isEnabled&&!this.sharing,
      onAction:()=>this.open()})
      .bindSheet($$this.showing,this.sheet,{height:SheetSize.FIT_CONTENT,showClose:false,
        onWillDismiss:(action:DismissSheetAction)=>{if(!this.sharing){this.showing=false;action.dismiss();}},
        onDisappear:()=>{this.symbol=undefined;this.link='';},backgroundColor:$r('app.color.pang_surface')})
  }
}
