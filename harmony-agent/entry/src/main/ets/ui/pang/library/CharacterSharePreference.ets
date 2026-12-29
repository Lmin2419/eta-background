// CharacterSharePreference.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { FoundationController } from '../../../core/foundation/controller';
import { LocalRole } from '../../../core/role/localRoleLibrary';
import { shareCharacterLink } from '../../../core/pang/library/characterCodec';
import { NativeCardEncoding } from '../../../platform/CharacterFiles';
import { shareSelectionText } from '../../../platform/ShareDevice';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { PangTypography as T,PangSpacing as G } from '../../../core/eta/pangTokens';

export async function sendCharacterLink(context:common.UIAbilityContext,controller:FoundationController,link:string):Promise<void>{
  const share=controller.ports.shareSelectionText;
  if(share)await share(link);
  else await shareSelectionText(context,link);
}

@Component
export struct CharacterSharePreference {
  @Require @Prop role:LocalRole;
  @Prop isEnabled:boolean=true;
  @State private sharing:boolean=false;
  @State private showing:boolean=false;
  controller?:FoundationController;
  exportFile:()=>void=()=>{};
  onFailure:()=>void=()=>{};
  private async share():Promise<void>{
    if(!this.controller||!this.isEnabled||this.sharing)return;
    this.sharing=true;
    let stage='character.share.link';
    try{
      const link=shareCharacterLink(this.role,this.controller?.ports.characterEncoding||new NativeCardEncoding());
      if(!link){this.showing=true;return;}
      stage='character.share.chooser';
      await sendCharacterLink(this.getUIContext().getHostContext() as common.UIAbilityContext,this.controller,link);
    }catch(_){
      this.controller?.log('app',stage);
      this.onFailure();
    }finally{this.sharing=false;}
  }
  @Builder private offer(){
    Column({space:G.Lg}){
      Text($r('app.string.role_link_share')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        .fontWeight(FontWeight.Medium)
      Text($r('app.string.role_link_large')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
        .id('character-share-too-large')
      MiuixDialogActions({confirmText:$r('app.string.character_action_export_json'),confirmId:'character-share-save',
        cancelText:$r('app.string.action_close'),cancelId:'character-share-close',
        onCancel:()=>{this.showing=false;},onConfirm:()=>{this.showing=false;this.exportFile();}})
    }.padding(G.Xl).width('100%')
  }
  build(){
    EtaArrowPreference({controlId:'character-share-link',title:$r('app.string.role_link_share'),
      summary:$r('app.string.role_link_share_summary'),isEnabled:this.isEnabled&&!this.sharing,
      onAction:()=>{void this.share();}})
      .bindSheet($$this.showing,this.offer,{height:SheetSize.FIT_CONTENT,showClose:false,
        backgroundColor:$r('app.color.pang_surface')})
  }
}
