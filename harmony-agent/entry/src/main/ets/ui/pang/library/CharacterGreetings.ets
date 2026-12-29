// CharacterHero.kt, GreetingPager and PagerDots @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSpacing as S,PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as D } from '../../../core/eta/tokens';
import { HeroCard,describeRole } from '../../../core/pang/library/characterHero';

export function greetingLabel(index:number):Resource{
  return index===0?$r('app.string.character_greeting_default'):$r('app.string.character_greeting_numbered',index+1);
}

@Component
export struct CharacterGreetings {
  @Prop profile:HeroCard=describeRole();
  @Prop index:number=0;
  onSelect:(index:number)=>void=()=>{};
  onRead:(index:number)=>void=()=>{};
  private dots():number[]{return this.profile.greetings.slice(0,9).map((_value:string,i:number)=>i);}
  @Builder private item(i:number){
    Column({space:S.Sm}){
      Row(){
        Text(greetingLabel(i)).fontSize(T.Footnote).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_accent')).layoutWeight(1)
        if(this.profile.greetings.length>1&&this.index===i){
          Stack(){
            Image($r('app.media.ic_rounded_check')).width(S.Md).height(S.Md).fillColor($r('app.color.pang_on_primary_button'))
          }.width(D.Dp18).height(D.Dp18).borderRadius(D.Dp18).backgroundColor($r('app.color.pang_accent'))
            .accessibilityText($r('app.string.character_greeting_selected')).id('greeting-selected-'+i)
        }
      }.width('100%')
      Text(this.profile.greetings[i]?.trim()?this.profile.greetings[i]:$r('app.string.character_greeting_empty'))
        .fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp')
        .fontColor(this.profile.greetings[i]?.trim()?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
        .maxLines(6).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1).width('100%').align(Alignment.TopStart)
        .id('greeting-preview-'+i)
      if(this.profile.greetings[i]?.trim()){
        Text($r('app.string.character_greeting_read_full')).fontSize(T.Footnote).fontColor($r('app.color.pang_accent'))
      }
    }.width('100%').height('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
    .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).id('greeting-page-'+i)
    .onClick(()=>{if(this.profile.greetings[i]?.trim())this.onRead(i);})
  }
  build(){
    Column(){
      Text($r('app.string.character_section_greetings')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        .width('100%').lineHeight(T.FootnoteLineHeight+'fp').padding({left:S.Lg,right:S.Lg,top:S.Xs,bottom:D.Dp6})
      Swiper(){
        ForEach(this.profile.greetings.map((_text:string,i:number)=>i),
          (i:number)=>{this.item(i)},(i:number)=>this.profile.id+'-'+i)
      }.width('100%').height(200).itemSpace(D.Dp10).loop(false).index(this.index)
      .indicator(false).id('character-greetings').onChange((i:number)=>{this.onSelect(i);})
      if(this.profile.greetings.length>1){
        Row({space:D.Dp6}){
          ForEach(this.dots(),(i:number)=>{
            Row(){}.height(D.Dp6).width(i===Math.min(this.index,8)?S.Lg:D.Dp6).borderRadius(D.Dp6)
              .backgroundColor(i===Math.min(this.index,8)?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))
              .opacity(i===Math.min(this.index,8)?1:0.3)
          },(i:number)=>String(i))
        }.width('100%').justifyContent(FlexAlign.Center).margin({top:D.Dp10}).id('greeting-dots')
      }
    }.width('100%').padding({bottom:S.Lg})
  }
}
