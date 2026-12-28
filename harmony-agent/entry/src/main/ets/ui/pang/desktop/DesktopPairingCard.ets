// Ported from ui/screens/desktop/DesktopBridgeSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { pasteboard } from '@kit.BasicServicesKit';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { desktopPair } from '../../../core/pang/desktop/desktopSocket';
import { manualPair } from '../../../core/pang/desktop/manualPair';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct DesktopPairingCard {
  @Prop loading:boolean=false;
  submit:(code:string)=>Promise<boolean>=async()=>false;
  @State private code:string='';
  @State private manual:boolean=false;
  @State private address:string='';
  @State private pin:string='';
  @State private token:string='';
  @State private error:ResourceStr='';
  private version:number=0;
  private clear():void{
    this.version++;this.code='';this.address='';this.pin='';this.token='';this.error='';
  }
  aboutToDisappear():void{this.clear();}
  private edited():void{this.version++;this.error='';}
  private toggleManual():void{hideKeyboard(this.getUIContext());this.clear();this.manual=!this.manual;}
  private ready():boolean{
    return !this.loading&&(this.manual?!!(this.address.trim()&&this.pin.trim()&&this.token.trim()):!!this.code.trim());
  }
  private async pair(code:string):Promise<void>{
    if(this.loading)return;
    // An empty code must never invoke the client's unpair operation.
    if(!desktopPair(code)){this.error=$r('app.string.desktop_pairing_invalid');return;}
    const version=++this.version;
    if(await this.submit(code)&&version===this.version){this.clear();this.manual=false;}
  }
  private enter():void{
    hideKeyboard(this.getUIContext());
    if(!this.manual){void this.pair(this.code);return;}
    const result=manualPair(this.address,this.pin,this.token);
    if(result.error==='address')this.error=$r('app.string.desktop_address_invalid');
    else if(result.error==='pin')this.error=$r('app.string.pang_desktop_pin_hint');
    else if(result.error==='token')this.error=$r('app.string.pang_desktop_token_hint');
    else void this.pair(result.code);
  }
  private async paste(result:PasteButtonOnClickResult):Promise<void>{
    if(this.loading)return;
    if(result!==PasteButtonOnClickResult.SUCCESS){this.error=$r('app.string.pang_desktop_paste_failed');return;}
    hideKeyboard(this.getUIContext());
    const version=++this.version;
    try{
      const text=(await pasteboard.getSystemPasteboard().getData()).getPrimaryText();
      if(version!==this.version||this.loading)return;
      const pair=text?desktopPair(text):null;
      if(!pair){this.error=$r('app.string.desktop_pairing_invalid');return;}
      // Do not put clipboard data in the UI tree, logs or storage. Confirm
      // the parsed host before passing it to the same pinned client.
      this.error='';
      this.getUIContext().showAlertDialog({title:$r('app.string.pang_desktop_pair_prompt'),message:pair.address.authority,
        primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
        secondaryButton:{value:$r('app.string.desktop_pair'),fontColor:$r('app.color.miuix_primary'),action:()=>{
          if(version===this.version)void this.pair(text);
        }}});
    }catch(_){if(version===this.version)this.error=$r('app.string.pang_desktop_paste_failed');}
  }
  @Builder private manualFields(){
    Column({space:S.Sm}){
      TextInput({text:this.address,placeholder:$r('app.string.desktop_address')})
        .id('desktop-address').accessibilityText($r('app.string.desktop_address')).type(InputType.URL).enableAutoFill(false).constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .onChange((text:string)=>{this.address=text;this.edited();})
      TextInput({text:this.pin,placeholder:$r('app.string.pang_desktop_pin')})
        .id('desktop-pin').accessibilityText($r('app.string.pang_desktop_pin')).enableAutoFill(false).constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .onChange((text:string)=>{this.pin=text;this.edited();})
      TextInput({text:this.token,placeholder:$r('app.string.desktop_token')})
        .id('desktop-token').accessibilityText($r('app.string.desktop_token')).type(InputType.Password).showPasswordIcon(false).enableAutoFill(false).constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .onChange((text:string)=>{this.token=text;this.edited();})
    }.width('100%')
  }
  build(){
    Column({space:S.Md}){
      Text(this.manual?$r('app.string.desktop_manual_title'):$r('app.string.desktop_pairing_code'))
        .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding({left:S.Lg,right:S.Lg})
      Column({space:S.Md}){
        if(this.manual){this.manualFields()}
        else{
          TextInput({text:this.code,placeholder:'pxp://…'}).id('desktop-code').accessibilityText($r('app.string.desktop_pairing_code'))
            .type(InputType.Password).showPasswordIcon(false).enableAutoFill(false).constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
            .onChange((text:string)=>{this.code=text;this.edited();})
        }
        Row({space:S.Sm}){
          Button($r('app.string.desktop_pair')).id('desktop-pair').layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor(this.ready()?$r('app.color.pang_primary_button'):$r('app.color.miuix_secondary'))
            .fontColor(this.ready()?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_secondary'))
            .enabled(this.ready()).onClick(()=>this.enter())
          if(!this.manual){
            Column(){
              PasteButton({text:PasteDescription.PASTE,buttonType:ButtonType.Capsule})
                .id('desktop-paste')
                .width('100%').constraintSize({minHeight:S.MinTouchTarget})
                .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
                .enabled(!this.loading).onClick((_:ClickEvent,result:PasteButtonOnClickResult)=>{void this.paste(result);})
            }.layoutWeight(1).accessibilityDescription($r('app.string.desktop_paste_pair'))
          }
        }.width('100%')
      }.width('100%').padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      Stack({alignContent:Alignment.Start}){
        Text(this.manual?$r('app.string.pang_desktop_pin_hint'):$r('app.string.desktop_pairing_hint'))
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .visibility(this.error===''?Visibility.Visible:Visibility.Hidden)
        if(this.error!==''){
          Text(this.error).fontSize(T.Footnote).fontColor($r('app.color.miuix_error')).id('desktop-pair-message')
        }
      }.width('100%').padding({left:S.Lg,right:S.Lg})
      Button(this.manual?$r('app.string.desktop_pairing_code'):$r('app.string.desktop_manual_title'))
        .width('100%').id('desktop-manual').constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary')).enabled(!this.loading)
        .onClick(()=>this.toggleManual())
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
