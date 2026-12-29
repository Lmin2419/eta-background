// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/hub/HubBarEditor.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {homeTextLength,homeSpacing,scaledTextLength} from '../../../core/pang/shell/homeType50';
import { UIContext } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';
import { HUB_BAR_CHOICES, BarTab, BarSlot, barTabs, decodeBar, encodeBar, pickBar, DEFAULT_BAR } from '../../../core/pang/shell/hubBar';
import { PangSpacing as G, PangTypography as T, PangShapes as R } from '../../../core/eta/pangTokens';
import { EtaDropdownItem,EtaDropdownPreference } from '../../eta/components/EtaDropdownPreference';
import { settingText } from './SettingText';

export function barName(tab:BarTab):Resource{
  switch(tab){
    case 'projects':return $r('app.string.hub_tab_projects');
    case 'desktop':return $r('app.string.hub_tab_desktop');
    case 'tasks':return $r('app.string.hub_tab_tasks');
    case 'scheduled':return $r('app.string.hub_tab_scheduled');
    case 'characters':return $r('app.string.hub_tab_characters');
    case 'skills':return $r('app.string.hub_tab_skills');
    case 'memory':return $r('app.string.hub_tab_memory');
    case 'images':return $r('app.string.hub_tab_images');
    default:return $r('app.string.hub_tab_chat');
  }
}
export function barIcon(tab:BarTab):Resource{
  switch(tab){
    case 'projects':return $r('app.media.pang_symbol_folder');
    case 'desktop':return $r('app.media.pang_symbol_computer');
    case 'tasks':return $r('app.media.pang_symbol_task_alt');
    case 'scheduled':return $r('app.media.pang_symbol_schedule');
    case 'characters':return $r('app.media.pang_symbol_verified_user_filled');
    case 'skills':return $r('app.media.pang_symbol_extension_filled');
    case 'memory':return $r('app.media.pang_symbol_memory');
    case 'images':return $r('app.media.pang_symbol_image');
    default:return $r('app.media.pang_symbol_chat');
  }
}
export function barSummary(ui:UIContext,encoded?:string):ResourceStr{
  const labels=barTabs(decodeBar(encoded)).slice(1).map((key:BarTab)=>settingText(ui,'hub_tab_'+key));
  return labels.length?labels.join(' · '):$r('app.string.hub_bar_only_fixed');
}

@Component
export struct HubBarEditor {
  controller:FoundationController|undefined=undefined;
  @Prop configured:string=DEFAULT_BAR;
  onClose:()=>void=()=>{};
  @State private draft:BarSlot[]=decodeBar();
  @State private saving:boolean=false;
  @State private failed:boolean=false;
  private disposed:boolean=false;
  @State private editorScale:number=1;
  private readScale():void{
    const ui=this.getUIContext();
    const value=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(value)&&value>0&&value!==this.editorScale)this.editorScale=value;
  }
  private editorTextSize(base:number):string{return homeTextLength(base,base,this.editorScale);}
  aboutToAppear():void{
    this.readScale();
    this.disposed=false;this.draft=decodeBar(this.configured);
    this.failed=false;this.saving=false;
  }
  aboutToDisappear():void{this.disposed=true;}
  private async save(reset:boolean):Promise<void>{
    if(this.saving)return;
    const encoded=reset?DEFAULT_BAR:encodeBar(this.draft);
    this.saving=true;this.failed=false;
    try{
      const c=this.controller;
      if(!c?.ports.appearance||c.snapshot().busy)throw Error('navigation preferences unavailable');
      await c.updateAppearance({barSlots:encoded});
      if(!this.disposed){
        const actual=c.ports.appearance.snapshot().barSlots??DEFAULT_BAR;
        if(actual===encoded)this.onClose();
        else this.failed=true;
      }
    }catch(_){if(!this.disposed)this.failed=true;}
    finally{if(!this.disposed)this.saving=false;}
  }
  private index(slot:BarSlot):number{return slot===null?HUB_BAR_CHOICES.length:HUB_BAR_CHOICES.indexOf(slot);}
  private options():EtaDropdownItem[]{
    const items:EtaDropdownItem[]=[];
    for(const tab of HUB_BAR_CHOICES)items.push(new EtaDropdownItem(tab,barName(tab.toLowerCase() as BarTab)));
    items.push(new EtaDropdownItem('None',$r('app.string.hub_bar_none')));
    return items;
  }
  @Builder private slot(index:number){
    EtaDropdownPreference({controlId:'hub-bar-slot-'+(index+2),title:$r('app.string.hub_bar_slot',index+2),
      stackedTextScale:this.editorScale,isEnabled:!this.saving,items:this.options(),selectedIndex:this.index(this.draft[index]),useWindow:false,
      onSelectedIndexChange:(choice:number)=>{
        if(choice<0||choice>HUB_BAR_CHOICES.length||this.saving)return;
        this.draft=pickBar(this.draft,index,choice===HUB_BAR_CHOICES.length?null:HUB_BAR_CHOICES[choice]);
        this.failed=false;
      }})
  }
  @Builder private preview(){
    Row({space:G.Xs}){
      ForEach(barTabs(this.draft),(tab:BarTab)=>{
        Column(){
          Image(barIcon(tab)).width(20).height(20).accessibilityLevel('no')
            .fillColor(tab==='chat'?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
          Text(barName(tab)).fontSize(scaledTextLength(11,11,this.editorScale,22.5)).lineHeight('14fp').maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
            .fontColor(tab==='chat'?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
        }.layoutWeight(1).padding({top:6,bottom:6}).borderRadius(R.Md).id('hub-bar-preview-'+tab)
          .backgroundColor(tab==='chat'?$r('app.color.eta_transparent'):$r('app.color.pang_canvas'))
      },(tab:BarTab)=>tab)
    }.width('100%').padding(G.Xs).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_sunken')).id('hub-bar-preview')
  }
  @Builder private heading(){
    Row(){
      Text($r('app.string.hub_bar_reset')).fontSize(this.editorTextSize(T.Body)).fontColor($r('app.color.pang_text_primary'))
        .layoutWeight(1).constraintSize({minHeight:48}).id('hub-bar-reset').enabled(!this.saving).onClick(()=>{void this.save(true);})
      Text($r('app.string.hub_bar_title')).fontSize(this.editorTextSize(T.Headline)).fontWeight(600).textAlign(TextAlign.Center)
        .layoutWeight(1.4+0.85*homeSpacing(this.editorScale)).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.action_done')).fontSize(this.editorTextSize(T.Headline)).fontWeight(600).textAlign(TextAlign.End)
        .layoutWeight(1).constraintSize({minHeight:48}).fontColor($r('app.color.pang_text_primary'))
        .id('hub-bar-done').enabled(!this.saving).onClick(()=>{void this.save(false);})
    }.width('100%').padding({left:G.Lg,right:G.Lg})
  }
  build(){
    Column(){
      Column(){
      Row().width(40).height(4).onAreaChange(()=>this.readScale()).margin({top:10,bottom:9+3*homeSpacing(this.editorScale)}).borderRadius(R.Sm)
        .backgroundColor($r('app.color.pang_outline')).accessibilityLevel('no')
      this.heading()
      Scroll(){
        Column({space:6}){
          Text($r('app.string.hub_bar_summary')).fontSize(scaledTextLength(T.Subhead,T.Subhead,this.editorScale,26.25)).lineHeight(homeTextLength(20,T.Subhead,this.editorScale)).textAlign(TextAlign.Center)
            .width('100%').fontColor($r('app.color.pang_text_secondary')).padding({left:G.Xs+11*homeSpacing(this.editorScale),right:11*homeSpacing(this.editorScale)}).margin({top:12+3.5*homeSpacing(this.editorScale),bottom:1.5*homeSpacing(this.editorScale)})
          if(this.failed){Text($r('app.string.page_save_failed_40525a')).fontColor($r('app.color.pang_danger')).fontSize(T.Footnote)}
          Column(){this.preview()}.width('100%').padding({left:G.Sm,right:G.Sm})
          Column({space:2}){
            this.slot(0)
            this.slot(1)
            this.slot(2)
          }.width('100%').margin({top:-2}).padding({left:G.Sm,right:6})
        }.width('100%')
      }.width('100%').layoutWeight(0).flexShrink(1)
      }.width('100%').padding({left:G.Sm,right:G.Sm,bottom:14}).borderRadius(R.Xl)
        .backgroundColor($r('app.color.pang_surface')).flexShrink(1)
    }.width('100%').padding({left:G.Sm,right:G.Sm,bottom:G.Sm})
  }
}
