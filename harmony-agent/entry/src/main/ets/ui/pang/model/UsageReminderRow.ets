// Ported from ui/screens/usage/UsageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSpacing as P,PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { DAILY_USAGE_CHOICES } from '../../../core/pang/model/usageLedger';
import { compactUsageCount } from '../../../core/pang/model/usagePresentation';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';

@Component
export struct UsageReminderRow {
  @Prop empty:boolean=false;
  @Prop language:string='zh-Hans';
  readLimit:()=>Promise<number>=async()=>0;
  changeLimit:(value:number)=>Promise<void>=async()=>{};
  @State private limit:number=0;
  @State private open:boolean=false;
  @State private saving:boolean=false;
  @State private loadFailed:boolean=false;
  @State private loaded:boolean=false;
  @State private saveFailed:boolean=false;
  private generation:number=0;
  aboutToAppear():void{void this.load();}
  aboutToDisappear():void{this.generation++;}
  private async load():Promise<void>{
    const token=++this.generation;
    try{
      const value=await this.readLimit();
      if(token!==this.generation)return;
      this.limit=value;this.loadFailed=false;
    }catch(_){if(token===this.generation)this.loadFailed=true;}
    finally{if(token===this.generation)this.loaded=true;}
  }
  private toggle():void{
    if(this.loadFailed){void this.load();return;}
    this.saveFailed=false;this.open=true;
  }
  private async choose(tokens:number):Promise<void>{
    if(this.saving)return;
    const token=this.generation;
    this.saving=true;this.saveFailed=false;
    try{
      await this.changeLimit(tokens);
      if(token!==this.generation)return;
      this.limit=tokens;this.open=false;
    }catch(_){if(token===this.generation)this.saveFailed=true;}
    finally{if(token===this.generation)this.saving=false;}
  }
  private amount(n:number):string{return compactUsageCount(n,this.language)??String(n);}
  private label():ResourceStr{
    if(!this.loaded)return '';
    if(this.loadFailed)return $r('app.string.usage_limit_retry');
    return this.limit>0?$r('app.string.usage_limit_value',this.amount(this.limit)):$r('app.string.usage_limit_off');
  }
  @Builder private picker(){
    Column({space:P.Md}){
      Row({space:P.Sm}){
        Text($r('app.string.action_cancel')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          .constraintSize({minHeight:P.MinTouchTarget}).enabled(!this.saving).id('usage-cancel').onClick(()=>{this.open=false;})
        Text($r('app.string.usage_limit_title')).fontSize(T.Headline).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).layoutWeight(1).textAlign(TextAlign.Center)
        Blank().width(48)
      }.width('100%')
      Text($r('app.string.usage_limit_message')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
      if(this.saveFailed){Text($r('app.string.usage_limit_failed')).id('usage-failed').fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))}
      Scroll(){
        Column(){
          ForEach(DAILY_USAGE_CHOICES,(tokens:number)=>{
            Row({space:P.Sm}){
              Text(tokens===0?$r('app.string.usage_limit_off'):this.amount(tokens))
                .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
              if(tokens===this.limit){
                Image($r('app.media.ic_rounded_check')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
                  .accessibilityLevel('no').id('usage-checked-'+tokens)
              }
            }.width('100%').padding({top:P.Md,bottom:P.Md,left:P.Lg,right:P.Lg}).constraintSize({minHeight:P.MinTouchTarget})
              .id('usage-choice-'+tokens).enabled(!this.saving).accessibilitySelected(tokens===this.limit)
              .onClick(()=>{void this.choose(tokens);})
          },(tokens:number)=>String(tokens))
        }.width('100%')
      }.width('100%').flexShrink(1)
    }.width('100%').padding({left:P.Lg,right:P.Lg,bottom:P.Xl})
  }
  @Builder private bell(){
    Image($r('app.media.ic_rounded_notifications_active')).width(24).height(24)
      .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
  }
  build(){
    Column(){
      if(this.empty&&!this.loadFailed){
        Button($r('app.string.usage_limit_title')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          .constraintSize({minHeight:P.MinTouchTarget}).backgroundColor($r('app.color.pang_surface_raised'))
          .enabled(this.loaded&&!this.saving).id('usage-reminder').onClick(()=>this.toggle())
        if(this.limit>0){Text(this.label()).fontSize(T.Footnote).margin({top:P.Sm}).fontColor($r('app.color.pang_text_secondary'))}
      }else{
        Column(){
          EtaArrowPreference({title:$r('app.string.usage_limit_title'),controlId:'usage-reminder',summary:this.label(),
            isEnabled:this.loaded&&!this.saving,hasLeading:true,startAction:()=>{this.bell();},onAction:()=>this.toggle()})
        }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      }
    }.width('100%').padding({left:P.Lg,right:P.Lg})
      .bindSheet($$this.open,this.picker,{height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.pang_surface')})
  }
}
