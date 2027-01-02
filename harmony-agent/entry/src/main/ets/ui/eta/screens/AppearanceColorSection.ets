// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/AppearanceColorSection.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { homeTextLength, homeSpacing } from '../../../core/pang/shell/homeType50';
import { LengthMetrics } from '@kit.ArkUI';
import { AppearanceSettings, defaultAppearance } from '../../../core/eta/appearanceSettings';
import { HUE_SWEEP, editBadgeInk, GLOWS, INITIAL_ACCENT, accentChoices, chosenAccent, accentChange, accentSample,
  colorBarFraction, colorBarUpdate, hexColor, parseHex, glowColors, seedGlow, hslColor, hslOf } from '../../../core/eta/appearanceColors';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaPreferenceGroup, EtaPreferenceDivider } from '../components/EtaPreferenceStyle';
import { settingText } from '../../pang/shell/SettingText';

function gradient(stops:string[]):Array<[ResourceColor,number]>{
  const result:Array<[ResourceColor,number]>=[];
  for(let i=0;i<stops.length;i++)result.push([stops[i],i/(stops.length-1)]);
  return result;
}

@Component
export struct AppearanceColorSection {
  @Prop settings:AppearanceSettings=defaultAppearance();
  @Prop busy:boolean=false;
  @Consume('pangWallpaperSeed') private seed:number=-1;
  @StorageProp('darkTheme') private systemDark:boolean=false;
  update:(patch:Partial<AppearanceSettings>)=>void=()=>{};
  @State private editing:boolean=false;
  @State private hsl:number[]=hslOf(INITIAL_ACCENT);
  @State private input:string='';
  private rainbow:string[]=HUE_SWEEP.slice();
  private wallpaper():number|null{return this.seed>=0?this.seed:null;}
  private dark():boolean{return this.settings.themeMode==='dark'||(this.settings.themeMode==='system'&&this.systemDark);}
  private accentLabel(key:string):Resource{
    switch(key){
      case 'wallpaper':return $r('app.string.pang49_appearance_accent_system');
      case 'blue':return $r('app.string.pang49_appearance_accent_blue');
      case 'purple':return $r('app.string.pang49_appearance_accent_purple');
      case 'pink':return $r('app.string.pang49_appearance_accent_pink');
      case 'red':return $r('app.string.pang49_appearance_accent_red');
      case 'orange':return $r('app.string.pang49_appearance_accent_orange');
      case 'yellow':return $r('app.string.pang49_appearance_accent_yellow');
      case 'green':return $r('app.string.pang49_appearance_accent_green');
      case 'teal':return $r('app.string.pang49_appearance_accent_teal');
      case 'custom':return $r('app.string.pang49_appearance_accent_custom');
      default:return this.settings.themePreset==='classic'?$r('app.string.pang49_appearance_accent_caramel'):$r('app.string.pang49_appearance_preset_accent');
    }
  }
  private glowLabel(key:string):Resource{
    switch(key){
      case 'coral':return $r('app.string.pang49_appearance_glow_palette_coral');
      case 'aurora':return $r('app.string.pang49_appearance_glow_palette_aurora');
      case 'ocean':return $r('app.string.pang49_appearance_glow_palette_ocean');
      case 'forest':return $r('app.string.pang49_appearance_glow_palette_forest');
      default:return $r('app.string.pang49_appearance_glow_palette_follow');
    }
  }
  private name(key:string,isGlow:boolean=false):string{
    const lookup=key==='wallpaper'?'system':key;
    const suffix=isGlow?'glow_palette_'+key:
      key==='caramel'&&this.settings.themePreset!=='classic'?'preset_accent':'accent_'+lookup;
    return settingText(this.getUIContext(),'pang49_appearance_'+suffix);
  }
  private selectedName():ResourceStr{
    const key=chosenAccent(this.settings);
    const label=this.accentLabel(key);
    return key==='custom'?this.name(key)+' · '+hexColor(this.settings.customAccentArgb??INITIAL_ACCENT):label;
  }
  private description(key:string,selected:boolean,isGlow:boolean=false):Resource{
    const label=isGlow?this.glowLabel(key):this.accentLabel(key);
    return selected?$r('app.string.pang49_appearance_accent_selected',this.name(key,isGlow)):label;
  }
  private textLength(base:number,style:number):string{
    return homeTextLength(base,style,this.currentScale());
  }
  private currentScale():number{
    try{
      const ui=this.getUIContext();
      const ratio=ui.px2vp(ui.fp2px(16))/16;
      return Number.isFinite(ratio)&&ratio>0?ratio:1;
    }catch(_){return 1;}
  }
  private largeText():number{return homeSpacing(this.fontScaleRatio());}
  private captionLine():string{
    const scale=this.fontScaleRatio();
    return (14+0.25*homeSpacing(scale))+'fp';
  }
  private fontScaleRatio():number{
    return Math.min(2,Math.max(1,this.currentScale()));
  }
  private select(key:string):void{
    if(this.busy)return;
    if(key!=='custom'){this.update(accentChange(key));return;}
    const value=this.settings.customAccentArgb??INITIAL_ACCENT;
    this.hsl=hslOf(value);
    this.input=hexColor(value);
    this.editing=true;
  }
  private sample():string{return hexColor(hslColor(this.hsl[0],this.hsl[1],this.hsl[2]));}
  private setComponent(index:number,value:number):void{
    this.hsl=colorBarUpdate(this.hsl,index,value);
    this.input=this.sample();
  }
  private tracks(index:number):string[]{
    const h=this.hsl[0],s=this.hsl[1],l=this.hsl[2];
    if(index===0)return [0,60,120,180,240,300,360].map(v=>hexColor(hslColor(v,Math.max(.5,s),.5)));
    if(index===1)return [0,1].map(v=>hexColor(hslColor(h,v,l)));
    return [.15,.5,.85].map(v=>hexColor(hslColor(h,s,v)));
  }
  // EtaSheet.kt @ bc970716 registers both actions in its fixed header.
  private saveColor():void{
    const parsed=parseHex(this.input);
    if(parsed===null||this.busy)return;
    this.editing=false;
    this.update(accentChange('custom',parsed));
  }
  @Builder private editorAction(save:boolean){
    Button({type:ButtonType.Normal}){
      Text(save?$r('app.string.action_save'):$r('app.string.action_cancel'))
        .fontSize(this.textLength(17,17)).lineHeight(this.textLength(22,17))
        .fontWeight(save?600:400)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
    }.constraintSize({minHeight:44,minWidth:44,maxWidth:this.fontScaleRatio()>1.3?'48%':'26%'})
      .padding({left:8,right:8,top:10,bottom:10}).backgroundColor(Color.Transparent)
      .id(save?'appearance-color-save':'appearance-color-cancel').enabled(!save||(parseHex(this.input)!==null&&!this.busy))
      .onClick(()=>{if(save)this.saveColor();else this.editing=false;})
  }
  @Builder private editorTitle(){
    Text($r('app.string.pang49_appearance_custom_color_title')).fontSize(this.textLength(17,17))
      .lineHeight(this.textLength(22,17)).fontWeight(600)
      .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
      .width(this.fontScaleRatio()>1.3?'100%':'46%')
  }
  @Builder private colorBar(index:number,label:Resource){
    Text(label).fontSize(this.textLength(13,13)).lineHeight(this.textLength(15.5,13)).fontColor($r('app.color.pang_text_secondary')).margin({top:12})
    Stack(){
      Row().height(12).width('100%').borderRadius(6).linearGradient({angle:90,colors:gradient(this.tracks(index))})
      Row(){
        Row().height(1).width((colorBarFraction(this.hsl,index)*100)+'%')
          .constraintSize({minWidth:11,maxWidth:'calc(100% - 11vp)'})
        Stack(){
          Circle().width(22).height(22).fill(Color.White).stroke($r('app.color.pang_accent_thumb_border')).strokeWidth(1)
          Circle().width(16).height(16).fill(this.sample())
        }.width(22).height(22).margin({left:-11})
      }.width('100%').hitTestBehavior(HitTestMode.None).accessibilityLevel('no-hide-descendants')
      Slider({value:colorBarFraction(this.hsl,index)*1000,style:SliderStyle.NONE,
        min:0,max:1000,step:1}).id('appearance-color-slider-'+index).accessibilityText(label)
        .width('100%').height(32).trackColor(Color.Transparent).selectedColor(Color.Transparent)
        .responseRegion({x:0,y:-6,width:'100%',height:44})
        .onChange((v:number)=>this.setComponent(index,v/1000))
    }.width('100%')
  }
  @Builder private editor(){
    Column(){
      Column(){
        Row().width(40).height(4).borderRadius(2).backgroundColor($r('app.color.pang_outline_strong'))
          .margin({top:10,bottom:10})
        Stack(){
          Row(){
            this.editorAction(false)
            Blank()
            this.editorAction(true)
          }.width('100%')
          if(this.fontScaleRatio()<=1.3){this.editorTitle()}
        }.width('100%')
        if(this.fontScaleRatio()>1.3){Column().height(4)
          this.editorTitle()
        }
        Scroll(){
          Column(){
            Text($r('app.string.pang49_appearance_custom_color_summary'))
              .fontSize(this.textLength(15,15)).lineHeight(this.textLength(17.5,15))
              .fontColor($r('app.color.pang_text_secondary')).width('100%').textAlign(TextAlign.Center)
              .margin({top:16,bottom:8})
            Row({space:12}){
              Circle().width(40).height(40).fill(this.sample()).id('appearance-color-sample')
              Row().height(10).layoutWeight(1).borderRadius(5)
                .linearGradient({angle:90,colors:gradient(seedGlow(hslColor(this.hsl[0],this.hsl[1],this.hsl[2])))})
            }.width('100%')
            this.colorBar(0,$r('app.string.pang49_appearance_custom_hue'))
            this.colorBar(1,$r('app.string.pang49_appearance_custom_saturation'))
            this.colorBar(2,$r('app.string.pang49_appearance_custom_lightness'))
            Row(){
              Column(){
                if(parseHex(this.input)===null){
                  Text($r('app.string.pang49_invalid_hex')).fontSize(this.textLength(11,13)).lineHeight(this.textLength(14,13))
                    .fontColor($r('app.color.pang_danger')).id('appearance-color-invalid')
                }else{
                  Text($r('app.string.pang49_appearance_custom_hex')).fontSize(this.textLength(11,13))
                    .lineHeight(this.textLength(14,13)).fontColor($r('app.color.pang_text_secondary'))
                }
                TextInput({text:this.input,placeholder:$r('app.string.pang49_appearance_custom_hex')})
                  .id('appearance-color-hex').accessibilityText($r('app.string.pang49_appearance_custom_hex'))
                  .enterKeyType(EnterKeyType.Done).maxLength(7).width('100%').padding(0).borderRadius(0)
                  .fontSize(this.textLength(17,17)).height(this.textLength(24,17))
                  .responseRegion({x:0,y:-14,width:'100%',height:'200%'})
                  .fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent)
                  .onChange((v:string)=>{this.input=v;const parsed=parseHex(v);if(parsed!==null)this.hsl=hslOf(parsed);})
              }.layoutWeight(1).alignItems(HorizontalAlign.Start)
              Button({type:ButtonType.Circle}){
                Image($r('app.media.ic_rounded_close')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))
              }.width(44).height(44).backgroundColor(Color.Transparent)
                .id('appearance-color-clear').accessibilityText($r('app.string.page_clear_84fcd7'))
                .onClick(()=>{this.input='';})
            }.width('100%').constraintSize({minHeight:52}).padding({left:16,right:4,top:4,bottom:4})
              .margin({top:11}).borderRadius(16).backgroundColor($r('app.color.pang_surface_sunken'))
          }.width('100%').alignItems(HorizontalAlign.Start)
        }.width('100%').flexShrink(1).scrollBar(BarState.Auto)
      }.width('100%').padding({left:16,right:16,bottom:16})
        .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(28)
    }.width('100%').padding({left:8,right:8,bottom:8})
  }
  @Builder private check(size:number){
    Image($r('app.media.ic_rounded_check')).fillColor(Color.White).width(size).height(size).accessibilityLevel('no')
  }
  @Builder private swatch(key:string,selected:boolean){
    Button({type:ButtonType.Normal}){
      Column({space:2}){
        Stack(){
          if(key==='custom'){
            Row().width(34).height(34).borderRadius(17).clip(true)
              .sweepGradient({start:0,end:360,center:['50%','50%'],colors:gradient(this.rainbow)})
            if(selected){Circle().width(24).height(24).fill(hexColor(this.settings.customAccentArgb??INITIAL_ACCENT))}
            Image($r('app.media.ic_rounded_edit')).width(14).height(14).fillColor(editBadgeInk(selected,this.settings.customAccentArgb??INITIAL_ACCENT)).accessibilityLevel('no')
          }else{
            Circle().width(34).height(34).fill(accentSample(key,this.settings,this.wallpaper(),this.dark()))
            if(selected){this.check(18)}
            else if(key==='wallpaper'){Image($r('app.media.ic_rounded_image')).width(16).height(16).fillColor(Color.White).accessibilityLevel('no')}
          }
        }.width(44).height(44).borderRadius(22).border({width:selected?2:0,color:$r('app.color.pang_text_primary')})
        Text(this.accentLabel(key)).accessibilityLevel('no').fontSize(T.Caption).lineHeight(this.captionLine()).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).fontColor(selected?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
      }.padding({top:4,bottom:4})
    }.width(56*this.fontScaleRatio()).padding(0).borderRadius(14).backgroundColor(Color.Transparent)
      .id('appearance-accent-'+key).accessibilityText(this.description(key,selected))
      .accessibilitySelected(selected).enabled(!this.busy).onClick(()=>this.select(key))
  }
  @Builder private glow(key:string,selected:boolean){
    Button({type:ButtonType.Normal}){
      Column({space:4}){
        Stack(){
          Row().width(48).height(18).borderRadius(10).linearGradient({angle:90,colors:gradient(glowColors(this.settings,this.wallpaper(),key))})
          if(selected){this.check(14)}
        }.height(26).width(56).borderRadius(14).border({width:selected?2:0,color:$r('app.color.pang_text_primary')})
        Text(this.glowLabel(key)).accessibilityLevel('no').fontSize(T.Caption).lineHeight(this.captionLine()).maxLines(1)
          .fontColor(selected?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
      }.padding(4)
    }.width(64*this.fontScaleRatio()).padding(0).borderRadius(14).backgroundColor(Color.Transparent).id('appearance-glow-'+key)
      .accessibilityText(this.description(key,selected,true)).accessibilitySelected(selected)
      .enabled(!this.busy).onClick(()=>this.update({glowPalette:key}))
  }
  @Builder private accents(){
    Text($r('app.string.pang49_appearance_accent_summary')).fontSize(this.textLength(13,13)).lineHeight(this.textLength(18.4-0.2*this.largeText(),13)).width('100%').fontColor($r('app.color.pang_text_secondary'))
      .margin({bottom:9-1.5*this.largeText()})
    Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(4),cross:LengthMetrics.vp(10)}}){
      ForEach(accentChoices(this.seed>=0),(key:string)=>{
        this.swatch(key,chosenAccent(this.settings)===key)
      },(key:string)=>key+'-'+chosenAccent(this.settings)+'-'+this.settings.customAccentArgb+'-'+this.settings.glowPalette+'-'+this.seed+'-'+this.dark()+'-'+this.settings.themePreset)
    }.width('100%')
  }
  @Builder private glows(){
    Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(2),cross:LengthMetrics.vp(8)}}){
      ForEach(GLOWS.slice(),(key:string)=>{
        this.glow(key,this.settings.glowPalette===key)
      },(key:string)=>key+'-'+chosenAccent(this.settings)+'-'+this.settings.customAccentArgb+'-'+this.settings.glowPalette+'-'+this.seed+'-'+this.dark()+'-'+this.settings.themePreset)
    }.width('100%')
  }
  @Builder private heading(title:Resource,accent:boolean){
    // The shorter glow line box has extra space before its two-line summary at large font sizes.
    Text(title).width('100%').fontSize(this.textLength(17,17)).lineHeight(this.textLength(accent?22-this.largeText():19,17)).fontWeight(FontWeight.Medium)
      .translate({y:accent?0:2*this.largeText()})
      .fontColor($r('app.color.pang_text_primary'))
    Text(accent?this.selectedName():$r('app.string.pang49_appearance_glow_palette_summary')).width('100%').fontSize(this.textLength(13,13)).lineHeight(this.textLength(accent?18-2*this.largeText():18,13))
      .margin({bottom:accent?7-2*this.largeText():9})
      .fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private rows(){
    Column(){
      this.heading($r('app.string.pang49_appearance_accent_color'),true)
      this.accents()
    }.width('100%').padding({left:16,right:16,top:12,bottom:8}).id('appearance-accent')
    EtaPreferenceDivider({hasLeading:false})
    Column(){
      this.heading($r('app.string.pang49_appearance_glow_palette'),false)
      this.glows()
    }.width('100%').padding({left:16,right:16,top:14,bottom:12}).id('appearance-glows')
  }
  build(){
    Column(){
      Text($r('app.string.pang49_appearance_group_color')).width('100%').fontSize(this.textLength(13,13)).lineHeight(this.textLength(16,13))
        .fontColor($r('app.color.pang_text_secondary')).padding({left:32,right:32,bottom:2})
      EtaPreferenceGroup({content:()=>{this.rows();}})
    }.width('100%').bindSheet($$this.editing,this.editor,{height:SheetSize.FIT_CONTENT,
      showClose:false,dragBar:false,backgroundColor:Color.Transparent})
  }
}
