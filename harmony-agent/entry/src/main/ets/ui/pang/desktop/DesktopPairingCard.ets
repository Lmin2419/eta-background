// Ported from ui/screens/desktop/DesktopBridgeSettingsScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaButtonPair } from '../../eta/components/EtaButtonPair';
import { pasteboard } from '@kit.BasicServicesKit';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { desktopPair } from '../../../core/pang/desktop/desktopSocket';
import { manualPair } from '../../../core/pang/desktop/manualPair';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct DesktopPairingCard {
  @Prop loading:boolean=false;
  @Prop authority:string='';
  loadFingerprint:(authority:string)=>Promise<string>=async()=>'';
  useSaved:(authority:string,pin:string)=>Promise<boolean>=async()=>false;
  @State private savedPin:string='';
  @State private pendingPin:boolean=false;
  private readonly relay:string='8.163.249.159:8443';
  submit:(code:string)=>Promise<boolean>=async()=>false;
  @State private code:string='';
  @State private manual:boolean=false;
  @State private address:string='';
  @State private pin:string='';
  @State private token:string='';
  @State private error:ResourceStr='';
  private version:number=0;
  private clear():void{
    this.savedPin='';this.pendingPin=false;this.version++;this.code='';this.address='';this.pin='';this.token='';this.error='';
  }
  aboutToDisappear():void{this.clear();}
  private edited():void{this.pendingPin=false;this.version++;this.error='';}
  private toggleManual():void{
    hideKeyboard(this.getUIContext());this.clear();this.manual=!this.manual;
    if(this.manual&&this.authority){
      this.address='https://'+this.authority;this.pendingPin=true;
      void this.restorePin(this.version,this.authority);
    }
  }
  private async restorePin(version:number,authority:string):Promise<void>{
    const pin=await this.loadFingerprint(authority);
    if(version===this.version&&this.manual&&authority===this.authority){
      this.pendingPin=false;this.savedPin=pin;this.pin=pin;
    }
  }
  private sameEndpoint():boolean{
    return !!this.savedPin&&this.address.trim()==='https://'+this.authority&&this.pin.trim()===this.savedPin;
  }
  private async restoreSaved():Promise<void>{
    const version=++this.version;
    const ok=await this.useSaved(this.authority,this.savedPin);
    if(this.version!==version)return;
    if(ok){this.clear();this.manual=false;}else this.error=$r('app.string.desktop_token_required');
  }
  private ready():boolean{
    return !this.loading&&!this.pendingPin&&(this.manual?!!(this.address.trim()&&this.pin.trim()&&(this.token.trim()||this.sameEndpoint())):!!this.code.trim());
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
    if(!this.token.trim()&&this.sameEndpoint()){void this.restoreSaved();return;}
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
        .id('desktop-address').accessibilityText($r('app.string.desktop_address')).type(InputType.URL).enableAutoFill(false).enterKeyType(EnterKeyType.Done)
          .onSubmit(()=>hideKeyboard(this.getUIContext())).constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .onChange((text:string)=>{this.address=text;this.edited();})
      TextInput({text:this.pin,placeholder:$r('app.string.pang_desktop_pin')})
        .id('desktop-pin').accessibilityText($r('app.string.pang_desktop_pin')).enableAutoFill(false).enterKeyType(EnterKeyType.Done)
          .onSubmit(()=>hideKeyboard(this.getUIContext())).constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .onChange((text:string)=>{this.pin=text;this.edited();})
      TextInput({text:this.token,placeholder:this.sameEndpoint()?$r('app.string.desktop_token_saved_hint'):$r('app.string.desktop_token')})
        .id('desktop-token').accessibilityText($r('app.string.desktop_token')).type(InputType.Password).showPasswordIcon(true).enableAutoFill(false).enterKeyType(EnterKeyType.Done)
          .onSubmit(()=>hideKeyboard(this.getUIContext())).constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .onChange((text:string)=>{this.token=text;this.edited();})
      if(this.savedPin){
        Text($r('app.string.desktop_cert_pin',this.savedPin)).fontSize(T.Footnote).width('100%')
          .fontColor($r('app.color.pang_text_secondary')).wordBreak(WordBreak.BREAK_ALL)
      }
      if(this.address.trim()&&this.pin.trim()&&!this.sameEndpoint()&&!this.token.trim()){
        Text($r('app.string.desktop_token_required')).fontSize(T.Footnote).width('100%').fontColor($r('app.color.pang_text_secondary'))
      }
    }.width('100%')
  }
  @Builder private pairAction(){
    Button(this.manual?$r('app.string.desktop_save_connect'):$r('app.string.desktop_pair')).id('desktop-pair')
      .width('100%').constraintSize({minHeight:44}).fontSize(T.Callout)
      .backgroundColor(this.ready()?$r('app.color.pang_primary_button'):$r('app.color.miuix_secondary'))
      .fontColor(this.ready()?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_secondary'))
      .enabled(this.ready()).onClick(()=>this.enter())
  }
  @Builder private pasteAction(){
    Column(){
      PasteButton({text:PasteDescription.PASTE,buttonType:ButtonType.Capsule})
        .id('desktop-paste')
        .width('100%').constraintSize({minHeight:44})
        .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
        .enabled(!this.loading).onClick((_:ClickEvent,result:PasteButtonOnClickResult)=>{void this.paste(result);})
    }.width('100%').accessibilityDescription($r('app.string.desktop_paste_pair'))
  }
  build(){
    Column({space:S.Xs+S.Xxs}){
      Text(this.manual?$r('app.string.desktop_manual_title'):$r('app.string.desktop_pairing_code'))
        .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding({left:S.Lg,right:S.Lg})
      Column({space:S.Md}){
        if(this.manual){this.manualFields()}
        else{
          TextInput({text:this.code,placeholder:'pxp://…'}).id('desktop-code').accessibilityText($r('app.string.desktop_pairing_code'))
            .type(InputType.Password).showPasswordIcon(false).enableAutoFill(false).enterKeyType(EnterKeyType.Done)
          .onSubmit(()=>hideKeyboard(this.getUIContext())).constraintSize({minHeight:S.MinTouchTarget+S.Xs})
            .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
            .onChange((text:string)=>{this.code=text;this.edited();})
        }
        EtaButtonPair({firstLabel:$r('app.string.desktop_pair'),secondLabel:$r('app.string.desktop_paste_pair'),
          single:this.manual,first:()=>{this.pairAction();},second:()=>{this.pasteAction();}})
      }.width('100%').padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      Stack({alignContent:Alignment.Start}){
        Text(this.manual?$r('app.string.pang_desktop_pin_hint'):$r('app.string.pang53_desktop_pairing_hint')).id('desktop-pairing-hint')
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .visibility(this.error===''?Visibility.Visible:Visibility.Hidden)
        if(this.error!==''){
          Text(this.error).fontSize(T.Footnote).fontColor($r('app.color.miuix_error')).id('desktop-pair-message')
        }
      }.width('100%').padding({left:S.Lg,right:S.Lg,top:S.Lg,bottom:S.Xs})
      Button(this.manual?$r('app.string.desktop_pairing_code'):$r('app.string.desktop_manual_title'))
        .width('100%').id('desktop-manual').constraintSize({minHeight:S.MinTouchTarget})
        .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary')).enabled(!this.loading)
        .onClick(()=>this.toggleManual())
      if(this.manual){
        Column({space:S.Sm}){
          Text($r('app.string.desktop_token_hint')).fontSize(T.Footnote).width('100%').fontColor($r('app.color.pang_text_secondary'))
          Text($r('app.string.desktop_setup_note')).fontSize(T.Footnote).width('100%').fontColor($r('app.color.pang_text_secondary'))
          Button($r('app.string.desktop_builtin_server',this.relay)).id('desktop-builtin-server')
            .constraintSize({minHeight:S.MinTouchTarget}).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary'))
            .backgroundColor($r('app.color.pang_surface_sunken')).enabled(!this.loading).onClick(()=>{
              this.address='https://'+this.relay;this.token='';this.pin='';this.edited();
            })
        }.width('100%').padding({left:S.Lg,right:S.Lg})
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
