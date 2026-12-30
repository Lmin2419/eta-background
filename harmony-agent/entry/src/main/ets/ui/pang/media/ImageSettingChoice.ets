// Ported from ui/components/EtaDropdownPreference.kt and
// ui/screens/imagegen/ImageGenSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ImageTypography, imageTypography } from '../../../core/pang/media/imageTypography';
import { LengthMetrics } from '@kit.ArkUI';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangSpacing as P } from '../../../core/eta/pangTokens';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';

// The provider, linked profile and model can be longer than the ordinary
// trailing control. Wrap the complete choice with its arrow on the first
// measure, including when the user changes font size or folds the device.
@Component
export struct ImageSettingChoice {
  @Consume('pangImageTypography') private typography:ImageTypography=imageTypography(1);
  @Require @Prop title:ResourceStr;
  @Require @Prop controlId:string;
  @Prop selectedIndex:number=-1;
  @Prop @Watch('availabilityChanged') items:EtaDropdownItem[]=[];
  @State private expanded:boolean=false;
  onSelectedIndexChange:(index:number)=>void=()=>{};

  private availabilityChanged():void{
    if(!this.items.length)this.expanded=false;
  }

  @Builder private arrow(){
    Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(S.Dp10).height(S.Dp16)
      .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no').flexShrink(0)
  }

  @Builder private choice(){
    if(this.typography.stack){
      Column({space:P.Xxs}){
        Row({space:P.Sm}){
          Text(this.title).fontSize(this.typography.title).lineHeight(this.typography.titleLine)
            .fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
          this.arrow()
        }.width('100%')
        if(this.items[this.selectedIndex]){
          Text(this.items[this.selectedIndex].label).id(this.controlId+'-value').width('100%')
            .fontSize(this.typography.value).lineHeight(this.typography.valueLine)
            .fontColor($r('app.color.pang_text_secondary'))
        }
      }.width('100%').alignItems(HorizontalAlign.Start)
    }else{
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.SpaceBetween,alignItems:ItemAlign.Center,
        space:{main:LengthMetrics.vp(P.Sm),cross:LengthMetrics.vp(P.Xs)}}){
        Text(this.title).fontSize(this.typography.title).lineHeight(this.typography.titleLine)
          .fontColor($r('app.color.pang_text_primary'))
        Row({space:P.Sm}){
          if(this.items[this.selectedIndex]){
            Text(this.items[this.selectedIndex].label).id(this.controlId+'-value').fontSize(this.typography.value)
              .lineHeight(this.typography.valueLine).textAlign(TextAlign.End)
              .fontColor($r('app.color.pang_text_secondary')).flexShrink(1)
          }
          this.arrow()
        }.constraintSize({maxWidth:'100%'})
      }.width('100%')
    }
  }

  @Builder private choices(){
    Menu(){
      ForEach(this.items,(item:EtaDropdownItem,index:number)=>{
        MenuItem({content:item.label}).id(this.controlId+'-'+item.id).selected(index===this.selectedIndex)
          .enabled(item.isEnabled).onClick(()=>{
            if(!item.isEnabled)return;
            this.expanded=false;
            this.onSelectedIndexChange(index);
            item.onAction();
          })
      },(item:EtaDropdownItem)=>item.id)
    }
  }

  build(){
    EtaPreferenceRow({controlId:this.controlId,title:this.title,hasCustomTitle:true,titleAction:()=>{this.choice();},
      holding:this.expanded,isEnabled:this.items.length>0,onAction:()=>{
        this.expanded=!this.expanded;
        if(this.expanded)EtaHaptics.perform(EtaHaptic.ContextClick);
      }})
      .bindMenu(this.expanded,this.choices,{onDisappear:()=>{this.expanded=false;}})
  }
}
