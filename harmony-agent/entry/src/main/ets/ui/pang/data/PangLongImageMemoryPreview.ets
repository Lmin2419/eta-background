// Android ConversationLongImage.kt article composition @ bc970716,
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Candidate for one bounded genuine native memory bitmap; no image loader,
// source URL, file, sharing, encoder or network.
// Public ArkUI OffscreenCanvasRenderingContext2D → ImageBitmap → Canvas.
import { common } from '@kit.AbilityKit';
import { ReadArticlePage } from '../../../core/pang/data/gallerySave49';
import { LongImageBitmap } from '../../../core/pang/data/longImageOutput';
import { Conversation } from '../../../core/conversations';
import { ExplicitLongImageSelection,composeLongImageText,projectSelectedLongImageText } from '../../../core/pang/data/selectedLongImageText';
import { boundedBitmapDimensions,layoutLongImageMemory,LongImageArticle,nativeLongImageHasInk,LongImageRgb,LongImageMemoryLayout,LONG_IMAGE_BODY_FONT,LONG_IMAGE_LABEL_FONT,LONG_IMAGE_WIDTH } from '../../../core/pang/data/longImageMemoryLayout';
import { PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { MiuixBackButton } from '../../eta/components/MiuixBackButton';

export interface NativeLongImageReceipt { blocks:number; lines:number; width:number; height:number }
export interface LongImagePaletteInput { paperArgb:number; inkArgb:number; secondaryArgb:number; questionArgb:number; userLabel:string; imagesOmitted?:(count:number)=>string }
function rgb(argb:number):LongImageRgb{
  if(!Number.isInteger(argb)||((argb>>>24)&255)!==255)throw Error('Unavailable opaque palette');
  return {red:(argb>>>16)&255,green:(argb>>>8)&255,blue:argb&255};
}
function css(value:LongImageRgb):string{
  return 'rgb('+String(value.red)+','+String(value.green)+','+String(value.blue)+')';
}
function contrast(a:LongImageRgb,b:LongImageRgb):boolean{
  return Math.max(Math.abs(a.red-b.red),Math.abs(a.green-b.green),Math.abs(a.blue-b.blue))>80;
}
interface LongImagePalette { paper:LongImageRgb; ink:LongImageRgb; secondary:LongImageRgb; question:LongImageRgb }

@Component
export struct PangLongImageMemoryPreview {
  readConversation:()=>Conversation|null=()=>null;
  readSelection:()=>ExplicitLongImageSelection|null=()=>null;
  onClose:()=>void=()=>{};
  // Explicit Previewer fixture input only. Default production path still reads
  // current native theme resources; if unavailable, rendering fails closed.
  readPreviewFixturePalette:()=>LongImagePaletteInput|null=()=>null;
  pageIndex:number=0;
  article:LongImageArticle=new LongImageArticle();
  private total:number=1;
  onBitmap?:(bitmap:LongImageBitmap,total:number,readPage:ReadArticlePage)=>void;
  private readPage:ReadArticlePage|undefined=undefined;
  private validated:LongImageBitmap|undefined=undefined;
  onRendered:(receipt:NativeLongImageReceipt)=>void=(_receipt:NativeLongImageReceipt)=>{};
  onFailure:(stage:string)=>void=(_stage:string)=>{};
  @State private phase:string='loading';
  @State private bitmapHeight:number=0;
  private settings:RenderingContextSettings=new RenderingContextSettings(true);
  private display:CanvasRenderingContext2D=new CanvasRenderingContext2D(this.settings);
  private bitmap:ImageBitmap|undefined=undefined;
  private receipt:NativeLongImageReceipt|undefined=undefined;
  private transferred:boolean=false;
  private disposed:boolean=false;

  aboutToAppear():void{
    this.disposed=false;this.phase='loading';this.renderSelected();
  }
  aboutToDisappear():void{this.disposed=true;this.release();}
  private release():void{
    try{this.bitmap?.close();}catch(_){}
    this.readPage=undefined;this.validated=undefined;this.bitmap=undefined;this.receipt=undefined;this.transferred=false;
  }
  private drawArticle(canvas:OffscreenCanvasRenderingContext2D,layout:LongImageMemoryLayout,palette:LongImagePalette,user:string):void{
    canvas.fillStyle=css(palette.paper);canvas.fillRect(0,0,layout.width,layout.height);
    canvas.textAlign='left';canvas.textBaseline='top';
    for(const block of layout.blocks){
      if(block.speaker==='user'){
        canvas.fillStyle=css(palette.question);canvas.beginPath();
        canvas.roundRect(27,block.top,layout.width-54,block.bottom-block.top,6);canvas.fill();
      }
      canvas.font=LONG_IMAGE_LABEL_FONT;canvas.fillStyle=css(palette.secondary);
      canvas.fillText(block.speaker==='user'?user:'PANG',34,block.labelY);
      canvas.font=LONG_IMAGE_BODY_FONT;canvas.fillStyle=css(palette.ink);
      for(const line of block.lines){
        if(line.style==='code'){
          canvas.fillStyle=css(palette.question);
          canvas.fillRect(line.x-5,line.y,line.width+10,line.height);
        }
        if(line.style==='quote'){
          canvas.fillStyle=css(palette.secondary);
          canvas.fillRect(line.x-7,line.y,1,line.height);
        }
        canvas.fillStyle=css(palette.ink);
        canvas.font=line.font||LONG_IMAGE_BODY_FONT;
        if(line.text)canvas.fillText(line.text,line.x,line.y);
      }
    }
  }
  private renderSelected():void{
    const selection=this.readSelection(),conversation=this.readConversation();
    const blocks=selection?projectSelectedLongImageText(conversation,selection):null;
    if(!blocks){this.phase='selection';this.onFailure('selection');return;}
    let stage='native-measure';
    try{
      const fixtureInput=this.readPreviewFixturePalette();
      composeLongImageText(blocks,(count:number):string=>{
        if(fixtureInput?.imagesOmitted)return fixtureInput.imagesOmitted(count);
        const host=this.getUIContext().getHostContext() as common.UIAbilityContext;
        return host.resourceManager.getStringSync($r('app.string.longimage39_images_omitted').id,count);
      });
      // Measure a genuine native rendering context, then allocate one exact
      // bounded article bitmap only after validating the selection and size.
      const measure=new OffscreenCanvasRenderingContext2D(1,1,this.settings);
      measure.font=LONG_IMAGE_BODY_FONT;measure.textAlign='left';measure.textBaseline='top';
      const width=(value:string):number=>measure.measureText(value).width;
      const pages=this.onBitmap?this.article.measure(blocks,this.getUIContext().vp2px(1),
        (value:string,font:string):number=>{measure.font=font;return measure.measureText(value).width;}):null;
      const layout=this.onBitmap?pages?.[this.pageIndex]:layoutLongImageMemory(blocks,width);
      this.total=pages?.length??1;
      if(!layout)throw Error('Unavailable bounded layout');
      for(const block of layout.blocks)for(const line of block.lines){
        if(!line.text.trim())continue;
        measure.font=line.font||LONG_IMAGE_BODY_FONT;
        const metrics=measure.measureText(line.text);
        if(!Number.isFinite(metrics.height)||metrics.height<=0||metrics.height>line.height)throw Error('Native line height unavailable');
      }
      stage='memory-bound';
      const ui=this.getUIContext();
      if(!boundedBitmapDimensions(Math.ceil(ui.vp2px(layout.width)),Math.ceil(ui.vp2px(layout.height))))throw Error('Bitmap limit');
      stage='native-palette';
      // Previewer getColorSync is a documented runtime mock (run 52082977470,
      // step 12). Only its explicit test fixture supplies committed light tokens.
      // No catch/fallback: real theme or injected fixture must both be valid.
      let input:LongImagePaletteInput;
      if(fixtureInput){input=fixtureInput;}else{
        const host=ui.getHostContext() as common.UIAbilityContext;
        const resources=host.resourceManager;
        input={paperArgb:resources.getColorSync($r('app.color.pang_canvas').id),
          inkArgb:resources.getColorSync($r('app.color.pang_text_primary').id),
          secondaryArgb:resources.getColorSync($r('app.color.pang_text_secondary').id),
          questionArgb:resources.getColorSync($r('app.color.pang_user_bubble').id),
          userLabel:resources.getStringSync($r('app.string.message_selection_user').id)};
      }
      const palette:LongImagePalette={paper:rgb(input.paperArgb),ink:rgb(input.inkArgb),
        secondary:rgb(input.secondaryArgb),question:rgb(input.questionArgb)};
      const user=input.userLabel;
      if(!user.trim()||!contrast(palette.ink,palette.paper)||!contrast(palette.ink,palette.question))throw Error('Unavailable palette');
      stage='native-draw';
      const canvas=new OffscreenCanvasRenderingContext2D(layout.width,layout.height,this.settings);
      this.drawArticle(canvas,layout,palette,user);
      // The native RGBA readback must prove ink in all nonblank body rows;
      // background alone is not success. No static substitute on failure.
      stage='native-readback';
      const pixels=canvas.getImageData(0,0,layout.width,layout.height);
      if(!nativeLongImageHasInk(layout,pixels.data,pixels.width,pixels.height,palette.ink))throw Error('Native bitmap readback unavailable');
      stage='native-bitmap-transfer';
      const image=canvas.transferToImageBitmap();
      if(!image||!Number.isFinite(image.width)||!Number.isFinite(image.height)||image.width<=0||image.height<=0){
        try{image?.close();}catch(_){}throw Error('Native bitmap unavailable');
      }
      if(this.onBitmap&&pages){
        const shown:LongImageBitmap={width:pixels.width,height:pixels.height,data:pixels.data};
        this.validated=shown;
        this.readPage=(index:number):LongImageBitmap=>{
          if(this.disposed||!pages[index])throw Error('Unavailable article page');
          if(index===this.pageIndex)return shown;
          const next=pages[index];
          if(!boundedBitmapDimensions(Math.ceil(ui.vp2px(next.width)),Math.ceil(ui.vp2px(next.height))))throw Error('Bitmap limit');
          const layer=new OffscreenCanvasRenderingContext2D(next.width,next.height,this.settings);
          this.drawArticle(layer,next,palette,user);
          const data=layer.getImageData(0,0,next.width,next.height);
          if(!nativeLongImageHasInk(next,data.data,data.width,data.height,palette.ink))throw Error('Native page unavailable');
          return {width:data.width,height:data.height,data:data.data};
        };
      }
      this.bitmap=image;
      this.bitmapHeight=layout.height;
      this.receipt={blocks:layout.blocks.length,lines:layout.blocks.reduce((n,b)=>n+b.lines.filter(l=>l.text.trim().length>0).length,0),
        width:pixels.width,height:pixels.height};
      this.phase='bitmap';
    }catch(_){this.release();this.phase='failed';this.onFailure(stage);}
  }
  private showBitmap():void{
    if(this.disposed||this.transferred||!this.bitmap||!this.receipt)return;
    try{
      this.display.transferFromImageBitmap(this.bitmap);
      this.transferred=true;this.onRendered(this.receipt);this.phase='shown';
      if(this.validated&&this.readPage)this.onBitmap?.(this.validated,this.total,this.readPage);
    }catch(_){this.release();this.phase='failed';this.onFailure('native-display');}
  }
  build(){
    Column({space:S.Md}){
      Row({space:S.Sm}){
        MiuixBackButton({onAction:this.onClose})
        Text($r('app.string.longimage39_preview')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      }.width('100%')
      Text($r('app.string.longimage39_limit')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      if(this.phase==='bitmap'||this.phase==='shown'){
        Scroll(){
          Scroll(){
            Canvas(this.display).width(LONG_IMAGE_WIDTH).height(this.bitmapHeight)
              .id('pang-long-image-native-bitmap').onReady(()=>this.showBitmap())
          }.scrollable(ScrollDirection.Horizontal).width('100%')
        }.layoutWeight(1).width('100%').scrollBar(BarState.Auto).id(this.phase==='shown'?'pang-long-image-native-rendered':'pang-long-image-native-pending')
      }else{
        Text(this.phase==='selection'?$r('app.string.longimage39_selection_changed'):this.phase==='failed'?$r('app.string.longimage39_failed'):$r('app.string.longimage39_loading'))
          .fontSize(T.Body).id('pang-long-image-memory-status').fontColor($r('app.color.pang_text_primary')).width('100%')
      }
    }.width('100%').height('100%').padding(S.Lg).backgroundColor($r('app.color.pang_grouped_canvas'))
  }
}
