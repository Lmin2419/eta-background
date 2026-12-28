// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/TurnTextSelection.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { TurnSegment, turnPlainText } from '../../../core/pang/chat/turnTextSelection';
import { copyEtaText } from '../../../platform/EtaTextActions';

@Component
export struct TurnSelectionContent {
  @Prop segments:TurnSegment[]=[];
  @State private copiedPart:string='';
  private generation:number=0;
  private reset:number=-1;

  aboutToDisappear():void {
    this.generation++;
    clearTimeout(this.reset);
  }
  private async copy(part:string):Promise<void> {
    const text=turnPlainText(this.segments,part==='all');
    if(!text)return;
    const generation=++this.generation;
    try{
      await copyEtaText(text);
      if(generation!==this.generation)return;
      clearTimeout(this.reset);
      this.copiedPart=part;
      this.reset=setTimeout(()=>{this.copiedPart='';},2000);
    }catch(_){
      if(generation===this.generation)this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});
    }
  }
  private label(part:string):Resource {
    if(this.copiedPart===part)return $r('app.string.copy_copied');
    return part==='all'?$r('app.string.eta_copy_all'):$r('app.string.eta_copy_answer_only');
  }
  @Builder private copyButton(part:string){
    Button({type:ButtonType.Normal}){
      Text(this.label(part)).fontSize(F.Body2).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
    }.constraintSize({minHeight:S.Dp48}).padding({left:S.Dp8,right:S.Dp8,top:S.Dp6,bottom:S.Dp6})
      .layoutWeight(1).borderRadius(S.Dp12).backgroundColor($r('app.color.pang_surface_sunken'))
      .accessibilityText(this.label(part)).id('pang-answer-copy-'+part).onClick(()=>{void this.copy(part);})
  }
  build(){
    Column({space:S.Dp10}){
      Row({space:S.Dp8}){
        this.copyButton('all')
        if(this.segments.some(segment=>segment.thinking)){this.copyButton('only')}
      }.width('100%')
      Scroll(){
        Column({space:S.Dp4}){
          if(this.segments[0]?.thinking){
            Text($r('app.string.eta_turn_thinking_label')).fontSize(F.Body2).fontColor($r('app.color.pang_text_tertiary'))
          }
          // One native selection spans the entire turn. Labels are outside
          // the selectable text, so the clipboard never contains UI chrome.
          Text(){
            ForEach(this.segments,(segment:TurnSegment,index:number)=>{
              Span((index?'\n\n':'')+segment.text).fontSize(F.Body1)
                .fontColor(segment.thinking?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
            },(_segment:TurnSegment,index:number)=>String(index))
          }.copyOption(CopyOptions.LocalDevice).id('pang-answer-select-content').width('100%')
        }.alignItems(HorizontalAlign.Start).padding({bottom:S.Dp24}).width('100%')
      }.layoutWeight(1).width('100%').align(Alignment.TopStart).scrollBar(BarState.Auto)
    }.padding({left:S.Dp20,right:S.Dp20,top:S.Dp12}).constraintSize({maxWidth:600}).width('100%').height('100%')
  }
}
