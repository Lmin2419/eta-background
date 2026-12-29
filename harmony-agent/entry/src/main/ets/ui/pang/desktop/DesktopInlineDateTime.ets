// Ported from ui/components/EtaInlineDateTime.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { hours, minutes, localDate, monthRows, monthOf } from '../../../core/pang/desktop/desktopSchedulePicker';
import { scheduleLocale } from './DesktopScheduleText';
import { hideKeyboard } from '../../../platform/EtaKeyboard';

@Component
export struct DesktopInlineDateTime {
  @Prop clock:string='09:00';
  @Prop date:string='';
  onClock:(value:string)=>void=()=>{};
  onDate:(value:string)=>void=()=>{};
  @State private panel:string='';
  @State private delta:number=0;
  private locale:string='zh-Hans';
  private first:number=1;
  private week:number[]=[0,1,2,3,4,5,6];
  aboutToAppear():void{
    this.locale=scheduleLocale(this.getUIContext());
    this.first=this.locale.startsWith('en')||this.locale.includes('Hant')?0:1;
  }
  private open(name:string):void{
    hideKeyboard(this.getUIContext());this.delta=0;
    this.panel=this.panel===name?'':name;
  }
  private label(offset:number):string{
    return new Intl.DateTimeFormat(this.locale,{year:'numeric',month:'long'}).format(monthOf(this.date,this.delta+offset));
  }
  private dayNumber(n:number):string{return localDate(monthOf(this.date,this.delta),n);}
  private dayText(day:string,long:boolean):string{
    const date=new Date(day+'T12:00:00');
    if(!Number.isFinite(date.getTime()))return day;
    if(long)return new Intl.DateTimeFormat(this.locale,{year:'numeric',month:'long',day:'numeric',weekday:'long'}).format(date);
    return new Intl.DateTimeFormat(this.locale,{year:'numeric',month:'short',day:'numeric'}).format(date);
  }
  private dayName(n:number):string{
    return new Intl.DateTimeFormat(this.locale,{weekday:'narrow'}).format(new Date(2024,0,7+this.first+n));
  }
  @Builder private calendar(){
    Row(){
      Button('‹').accessibilityText(this.label(-1)).width(S.MinTouchTarget).height(S.MinTouchTarget).id('desktop-previous-month')
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent).onClick(()=>{this.delta--;})
      Text(this.label(0)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).layoutWeight(1)
      Button('›').accessibilityText(this.label(1)).width(S.MinTouchTarget).height(S.MinTouchTarget).id('desktop-next-month')
        .fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent).onClick(()=>{this.delta++;})
    }.width('100%')
    Row(){
      ForEach(this.week,(n:number)=>{
        Text(this.dayName(n)).layoutWeight(1).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
          .textAlign(TextAlign.Center)
      },(n:number)=>String(n))
    }.width('100%')
    ForEach(monthRows(monthOf(this.date,this.delta),this.first),(days:number[])=>{
      Row(){
        ForEach(days,(n:number,i:number)=>{
          if(n){
            Stack(){
              Text(String(n)).width(38).height(38).borderRadius(19).textAlign(TextAlign.Center)
                .fontSize(this.dayNumber(n)===this.date?T.Headline:T.Body)
                .fontColor(this.dayNumber(n)===this.date?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))
                .backgroundColor(this.dayNumber(n)===this.date?$r('app.color.pang_primary_button'):Color.Transparent)
            }.layoutWeight(1).height(S.MinTouchTarget).accessibilityRole(AccessibilityRoleType.RADIO)
              .accessibilityChecked(this.dayNumber(n)===this.date).accessibilityText(this.dayText(this.dayNumber(n),true))
              .id('desktop-calendar-day-'+n).onClick(()=>{const day=this.dayNumber(n);this.delta=0;this.onDate(day);})
          }else{Blank().layoutWeight(1)}
        },(n:number,i:number)=>String(i))
      }.width('100%')
    },(days:number[])=>this.label(0)+'-'+days.join('/'))
  }
  @Builder private wheel(){
    Row(){
      TextPicker({range:hours(),selected:Number(this.clock.slice(0,2))}).width(80).height(144).canLoop(true)
        .id('desktop-schedule-hour').onChange((value:string|string[])=>{
          if(typeof value==='string')this.onClock(value+this.clock.slice(2));
        })
      TextPicker({range:minutes(this.clock),selected:minutes(this.clock).indexOf(this.clock.slice(3))})
        .width(80).height(144).canLoop(true).id('desktop-schedule-minute').onChange((value:string|string[])=>{
          if(typeof value==='string')this.onClock(this.clock.slice(0,3)+value);
        })
    }.width('100%').justifyContent(FlexAlign.Center)
  }
  build(){
    Column(){
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.SpaceBetween,alignItems:ItemAlign.Center}){
        Text($r('app.string.scheduled_editor_trigger_time')).fontSize(T.RowTitle)
          .fontColor($r('app.color.pang_text_primary')).padding({right:S.Md})
        Row({space:S.Sm}){
          if(this.date){
            Button(this.dayText(this.date,false)).id('desktop-schedule-date').fontSize(T.Footnote)
              .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
              .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>this.open('date'))
          }
          Button(this.clock).id('desktop-schedule-time').fontSize(T.Footnote).accessibilityText(this.clock)
            .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
            .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>this.open('time'))
        }
      }.width('100%')
      if(this.panel==='date'&&this.date){this.calendar()}
      if(this.panel==='time'){this.wheel()}
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:6,bottom:6})
  }
}
