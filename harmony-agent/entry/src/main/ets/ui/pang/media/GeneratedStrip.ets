import { VisibleTaskClock } from '../../../core/pang/tasks/visibleTaskClock';
import { VisibleMotion } from '../../../platform/WindowMotion';
import { breath } from '../../../core/eta/windowMotion';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/GeneratedImageMessageCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatImagePixels } from './ChatImagePixels';
import { common } from '@kit.AbilityKit';
import { LengthMetrics } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';
import { ToolActivityStatusUi } from '../../../core/eta/model/conversation';
import { ImageEntry,ImageProgress } from '../../../core/pang/media/imageGen';
import { GeneratedCard,generatedCards,generatedRatio,placeholderRatio } from '../../../core/pang/media/generatedCards';
import { PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { saveGenerated,shareGenerated } from '../../../platform/pang/media/GeneratedGallery';
import { stageImageDeletion } from './ImageUndoToast';
import { ChatImageViewer } from './ChatImageViewer';

@Component
struct ImageBusy {
  @Require @Prop progress:ImageProgress;
  @State private elapsed:number=0;
  @State private pulse:number=.0432;
  private motion:VisibleMotion=new VisibleMotion();
  clock?:VisibleTaskClock;
  private releaseClock?:()=>void;
  private setVisible(visible:boolean):void{
    this.motion.setVisible(this.getUIContext(),visible,(time:number|null)=>{
      this.pulse=.0432+.0588*breath(time,1200);
    });
    if(!visible){this.releaseClock?.();this.releaseClock=undefined;return;}
    if(this.releaseClock)return;
    this.releaseClock=(this.clock??new VisibleTaskClock()).observe((wall:number)=>{
      const seconds=Math.max(0,Math.floor((wall-this.progress.startedAt)/1000));
      if(seconds!==this.elapsed)this.elapsed=seconds;
    });
  }
  aboutToDisappear():void{this.motion.stop();this.releaseClock?.();this.releaseClock=undefined;}
  private label():Resource{
    if(this.progress.editing)return this.progress.count>1?$r('app.string.imagegen_card_editing_multiple',this.progress.count):$r('app.string.imagegen_card_editing');
    return this.progress.count>1?$r('app.string.imagegen_card_generating_multiple',this.progress.count):$r('app.string.imagegen_card_generating');
  }
  build(){
    Column(){
      Stack(){
        Column().width('100%').height('100%').backgroundColor($r('app.color.miuix_primary')).opacity(this.pulse)
        Column({space:6}){
          LoadingProgress().width(30).height(30).color($r('app.color.miuix_primary'))
          Text(this.label()).fontSize(T.Subhead).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
          Text(this.elapsed>0?$r('app.string.imagegen_card_elapsed_seconds',this.elapsed):$r('app.string.imagegen_card_please_wait'))
            .fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }.padding(12)
      }.width('100%').aspectRatio(placeholderRatio(this.progress.ratio))
      if(this.progress.prompt){
        Text(this.progress.prompt).width('100%').fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp').maxLines(2)
          .textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_secondary')).padding({left:12,right:12,top:8,bottom:8})
      }
    }.width('100%').constraintSize({maxWidth:300}).clip(true).backgroundColor($r('app.color.pang_surface_sunken'))
      .borderRadius(R.Lg).borderWidth(0.75).borderColor($r('app.color.pang_outline')).id('generated-progress')
      .onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{this.setVisible(visible&&ratio>0);})
  }
}

@Component
struct GeneratedTile {
  @Require @Prop item:ImageEntry;
  @Prop single:boolean=false;
  @Prop index:number=0;
  @State private missing:boolean=false;
  @State private menu:boolean=false;
  onShow:()=>void=()=>{};
  onSave:()=>void=()=>{};
  onShare:()=>void=()=>{};
  onRemove:()=>void=()=>{};
  @Builder private actions(){
    Menu(){
      if(!this.missing){
        MenuItem({content:$r('app.string.action_save')}).id('generated-save-one').onClick(()=>{this.menu=false;this.onSave();})
        MenuItem({content:$r('app.string.imagegen_card_action_share')}).id('generated-share-one').onClick(()=>{this.menu=false;this.onShare();})
      }
      MenuItem({content:$r('app.string.imagegen_gallery_delete_image_desc')}).id('generated-delete-one')
        .onClick(()=>{this.menu=false;this.onRemove();})
    }
  }
  build(){
    Stack({alignContent:Alignment.TopEnd}){
      if(this.missing||this.item.pending){
        Text($r('app.string.imagegen_card_image_missing')).id('generated-missing-'+String(this.index)).textAlign(TextAlign.Center).fontSize(T.Caption)
          .fontColor($r('app.color.pang_text_secondary')).width('100%').height('100%')
      }else{
        ChatImagePixels({source:this.item.uri,limit:1600,controlId:'generated-tile-'+String(this.index),
          label:$r('app.string.imagegen_generated_image_desc'),onFailed:()=>{this.missing=true;}})
          .width('100%').height('100%')
          .onClick(()=>this.onShow())
          .gesture(LongPressGesture().onAction(()=>{this.menu=true;}))
      }
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_more_horiz')).width(18).height(18).fillColor($r('app.color.pang_text_primary'))
      }.width(32).height(32).padding(0).margin(8).responseRegion({x:-8,y:-8,width:48,height:48})
        .backgroundColor($r('app.color.pang_surface_raised')).accessibilityText($r('app.string.action_more')).id('generated-more-'+String(this.index))
        .visibility(this.item.pending?Visibility.None:Visibility.Visible)
        .onClick(()=>{this.menu=!this.menu;}).bindMenu(this.menu,this.actions,{onDisappear:()=>{this.menu=false;}})
    }.width('100%').aspectRatio(this.single?generatedRatio(this.item):1).backgroundColor($r('app.color.pang_surface_sunken'))
      .borderRadius(16).borderWidth(0.75).borderColor($r('app.color.pang_outline')).clip(true)
  }
}

@Component
struct GeneratedBatch {
  controller?:FoundationController;
  @Require @Prop entries:ImageEntry[];
  @State private expanded:boolean=false;
  @State private saving:boolean=false;
  @State private showing:boolean=false;
  @State private page:number=0;
  private mounted:boolean=false;
  aboutToAppear():void{this.mounted=true;}
  aboutToDisappear():void{this.mounted=false;}
  private toast(message:Resource):void{
    if(!this.mounted)return;
    try{this.getUIContext().getPromptAction().showToast({message});}catch(_){}
  }
  private async save(entries:ImageEntry[]):Promise<void>{
    if(this.saving)return;
    this.saving=true;
    try{
      const count=await saveGenerated(this.getUIContext().getHostContext() as common.UIAbilityContext,entries.map((v:ImageEntry)=>v.uri));
      if(count<0)return;
      if(count<entries.length)this.controller?.log('storage','image.batch.save',String(count)+'/'+String(entries.length));
      if(count>0)EtaHaptics.perform(EtaHaptic.Confirm);
      this.toast(count>1?$r('app.string.imagegen_card_saved_multiple',count):count===1?$r('app.string.imagegen_card_saved_single'):$r('app.string.imagegen_card_save_failed'));
    }catch(_){this.controller?.log('storage','image.batch.save');this.toast($r('app.string.imagegen_card_save_failed'));}
    finally{if(this.mounted)this.saving=false;}
  }
  private async share(index:number):Promise<void>{
    try{await shareGenerated(this.getUIContext().getHostContext() as common.UIAbilityContext,this.entries[index].uri);}
    catch(_){this.controller?.log('storage','image.batch.share');this.toast($r('app.string.imagegen_card_share_failed'));}
  }
  private async edit(index:number):Promise<void>{
    if(await this.controller?.editGeneratedImage(this.entries[index].id))this.toast($r('app.string.imagegen_card_edit_loaded_hint'));
  }
  @Builder private viewer(){
    ChatImageViewer({onSaveFailed:()=>this.controller?.log('storage','image.gallery.save'),
      source:this.entries[this.page].uri,label:this.entries[this.page].prompt,
      index:this.page,count:this.entries.length,onPage:(index:number)=>{this.page=index;},
      onDismiss:()=>{this.showing=false;},onEdit:()=>{void this.edit(this.page);}})
  }
  @Builder private tile(index:number){
    GeneratedTile({item:this.entries[index],index:index,single:this.entries.length===1,
      onShow:()=>{this.page=index;this.showing=true;},onRemove:()=>{
        stageImageDeletion(this.controller?.ports.images,this.entries[index],this.getUIContext());
      },
      onSave:()=>{void this.save([this.entries[index]]);},onShare:()=>{void this.share(index);}})
  }
  @Builder private chip(icon:Resource,label:Resource,id:string,active:boolean,action:()=>void){
    Row({space:4}){
      Image(icon).width(14).height(14).fillColor($r('app.color.pang_text_primary')).opacity(active?0.85:0.4)
      Text(label).fontSize(T.Caption).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).opacity(active?0.88:0.4)
    }.id(id).enabled(active).constraintSize({minHeight:44}).padding({left:10,right:10,top:6,bottom:6})
      .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(24).onClick(()=>action())
  }
  build(){
    Column({space:8}){
      if(this.entries.length===1){this.tile(0)}
      else{
        Column({space:6}){
          ForEach(this.entries.filter((_entry:ImageEntry,index:number)=>index%2===0),(entry:ImageEntry,row:number)=>{
            Row({space:6}){
              Column(){this.tile(row*2)}.layoutWeight(1)
              Column(){if(this.entries.length>row*2+1){this.tile(row*2+1)}}.layoutWeight(1)
            }.width('100%')
          },(entry:ImageEntry)=>entry.id)
        }.width('100%')
      }
      Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center,space:{main:LengthMetrics.vp(6),cross:LengthMetrics.vp(6)}}){
        this.chip($r('app.media.ic_rounded_download'),this.saving?$r('app.string.imagegen_card_saving'):this.entries.length>1?
          $r('app.string.imagegen_card_save_all'):$r('app.string.action_save'),'generated-save',!this.saving&&!this.entries.some((v:ImageEntry)=>v.pending===true),()=>{void this.save(this.entries);})
        this.chip($r('app.media.pang_chat_ios_share'),$r('app.string.imagegen_card_action_share'),'generated-share',!this.entries[0].pending,()=>{void this.share(0);})
        this.chip($r('app.media.pang_symbol_edit'),$r('app.string.imagegen_card_action_edit'),'generated-edit',!this.entries[0].pending,()=>{void this.edit(0);})
        if(this.entries[0].prompt){
          Row({space:4}){
            Text($r('app.string.imagegen_card_prompt_label')).fontSize(T.Micro).fontColor($r('app.color.pang_text_secondary'))
            Image($r('app.media.pang_symbol_keyboard_arrow_down')).width(14).height(14)
              .rotate({angle:this.expanded?180:0}).fillColor($r('app.color.pang_text_secondary'))
          }.id('generated-prompt-toggle').constraintSize({minHeight:44}).onClick(()=>{this.expanded=!this.expanded;})
        }
      }.width('100%')
      if(this.expanded){
        Column({space:4}){
          Text(this.entries[0].model+' · '+String(this.entries[0].width)+'×'+String(this.entries[0].height))
            .fontWeight(FontWeight.Medium).fontSize(T.Micro).fontColor($r('app.color.pang_text_secondary')).width('100%')
          Text(this.entries[0].prompt).copyOption(CopyOptions.LocalDevice).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp')
            .fontColor($r('app.color.pang_text_primary')).width('100%').id('generated-prompt')
        }.padding({left:12,right:12,top:9,bottom:9}).width('100%').borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
      }
    }.width('100%').constraintSize({maxWidth:324}).id('generated-batch')
      .bindSheet($$this.showing,this.viewer,{height:SheetSize.LARGE,showClose:false,backgroundColor:Color.Black})
  }
}

@Component
export struct GeneratedStrip {
  controller?:FoundationController;
  @Prop @Watch('refresh') messageId:string='';
  @Prop @Watch('refresh') statuses:ToolActivityStatusUi[]=[];
  @State private rows:GeneratedCard[]=[];
  private unsubscribe?:()=>void;
  private previous:string='';
  aboutToAppear():void{
    const studio=this.controller?.ports.images;
    if(studio)this.unsubscribe=studio.observe(()=>this.refresh());
  }
  private refresh():void{
    const studio=this.controller?.ports.images,owner=this.controller?.ports.chats.selectedId;
    if(!studio||!owner||!this.messageId.endsWith('-user'))return;
    const turn=this.messageId.slice(0,-5);
    const next=generatedCards(studio.chatImages(owner,turn),this.statuses,studio.chatProgress(owner,turn));
    const key=next.map((v:GeneratedCard)=>this.cardKey(v)).join('/');
    if(this.previous!==key){this.previous=key;this.rows=next;}
  }
  private cardKey(card:GeneratedCard):string{
    return card.status+':'+card.id+':'+card.tiles.map((v:ImageEntry)=>v.id+(v.pending?':pending':'')).join(',');
  }
  aboutToDisappear():void{this.unsubscribe?.();this.unsubscribe=undefined;}
  build(){
    Column({space:12}){
      ForEach(this.rows,(card:GeneratedCard)=>{
        if(card.progress){ImageBusy({progress:card.progress,clock:this.controller?.taskClock})}
        else if(card.tiles.length){GeneratedBatch({controller:this.controller,entries:card.tiles})}
        else{
          Text(card.status==='Success'?$r('app.string.imagegen_card_completed'):$r('app.string.imagegen_card_failed'))
            .fontSize(T.Subhead).fontWeight(FontWeight.Medium)
            .fontColor(card.status==='Success'?$r('app.color.pang_text_primary'):$r('app.color.miuix_error'))
            .width('100%').padding(14).borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
        }
      },(card:GeneratedCard)=>this.cardKey(card))
    }.width('100%').alignItems(HorizontalAlign.Start).padding({top:6,bottom:6})
      .visibility(this.rows.length?Visibility.Visible:Visibility.None)
  }
}
