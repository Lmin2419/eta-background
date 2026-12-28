// Ported from ui/screens/imagegen/{ImageGenSettingsScreen,ImageGenGalleryScreen}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaTextButton } from '../../eta/components/EtaControls';
import { FoundationController } from '../../../core/foundation/controller';
import { ImageDraft, ImageEntry, StudioState, STUDIO_FAILURES, IMAGE_PRESETS, RATIOS, RESOLUTIONS, emptyStudio, preset } from '../../../core/pang/media/imageGen';
import { PangShapes as R, PangTypography as T, PangSpacing as P } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct ImageGenPages{
  controller?:FoundationController;
  name:string='';
  @State private data:StudioState=emptyStudio();
  @State private draft:ImageDraft=preset(0);
  @State private prompt:string='';
  @State private selected:string='';
  @State private hint:ResourceStr='';
  @State private error:ResourceStr='';
  @State private dirty:boolean=false;
  @State private clearKey:boolean=false;
  @State private zoom:string='';
  private unsubscribe?:()=>void;
  private releaseBack?:()=>void;
  private failure(message:string):Resource{
    switch(message){
      case STUDIO_FAILURES.load:return $r('app.string.pang_studio_load');
      case STUDIO_FAILURES.unavailable:return $r('app.string.pang_studio_unavailable');
      case STUDIO_FAILURES.key:return $r('app.string.pang_studio_key');
      case STUDIO_FAILURES.missing:return $r('app.string.pang_studio_missing');
      case STUDIO_FAILURES.base:return $r('app.string.pang_studio_base');
      case STUDIO_FAILURES.model:return $r('app.string.pang_studio_model');
      case STUDIO_FAILURES.config:return $r('app.string.pang_studio_config');
      case STUDIO_FAILURES.keyCleanup:return $r('app.string.pang_studio_keycleanup');
      case STUDIO_FAILURES.save:return $r('app.string.pang_studio_save');
      case STUDIO_FAILURES.imageCleanup:return $r('app.string.pang_studio_imagecleanup');
      case STUDIO_FAILURES.credentials:return $r('app.string.pang_studio_credentials');
      case STUDIO_FAILURES.prompt:return $r('app.string.pang_studio_prompt');
      case STUDIO_FAILURES.size:return $r('app.string.pang_studio_size');
      case STUDIO_FAILURES.failed:return $r('app.string.pang_studio_failed');
      case 'CANCELLED':return $r('app.string.port_cancelled');
      default:return $r('app.string.pang_studio_unavailable');
    }
  }
  aboutToAppear():void{
    const studio=this.controller?.ports.images;
    if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
    this.draft=studio.snapshot().settings;
    this.unsubscribe=studio.observe(()=>{this.data=studio.snapshot();});
    this.releaseBack=this.controller?.navigation.linePages.attachBack(()=>{
      if(!this.zoom)return false;
      this.zoom='';return true;
    });
  }
  aboutToDisappear():void{this.unsubscribe?.();this.releaseBack?.();this.draft.key='';}
  private changed():void{this.error='';this.hint='';this.dirty=true;}
  private providerIndex():number{return IMAGE_PRESETS.findIndex(p=>p.backend===this.draft.backend);}
  private setBackend(i:number):void{
    if(this.data.busy||this.providerIndex()===i)return;
    this.draft=this.controller?.ports.images?.draft(IMAGE_PRESETS[i].backend)||preset(i);
    this.clearKey=false;this.changed();
  }
  private address(v:string):void{
    if(this.draft.baseUrl===v)return;
    this.draft.baseUrl=v;this.draft.key='';this.draft.hasKey=false;this.clearKey=true;this.changed();
  }
  private async save():Promise<void>{
    const service=this.controller?.ports.images;if(!service||this.data.busy)return;
    this.error='';this.hint='';
    try{
      await service.save(this.draft,this.clearKey);
      this.draft=service.snapshot().settings;this.dirty=false;this.clearKey=false;this.hint=$r('app.string.port_saved');
    }catch(e){this.error=this.failure((e as Error).message);}
  }
  private async generate():Promise<void>{
    const service=this.controller?.ports.images;if(!service)return;
    this.error='';this.hint='';
    try{
      const made=await service.generate({prompt:this.prompt});
      this.selected=made[0].uri;this.hint=$r('app.string.port_gallery_saved');
    }catch(e){this.error=this.failure((e as Error).message);}
  }
  private confirmTest():void{
    if(this.data.busy||this.dirty||!this.draft.hasKey)return;
    this.getUIContext().showAlertDialog({title:$r('app.string.imagegen_action_test'),
      message:$r('app.string.port_image_cost',this.draft.model,this.draft.baseUrl),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_confirm'),fontColor:$r('app.color.miuix_primary'),action:()=>{void this.generate();}}});
  }
  private async exportEntry(entry:ImageEntry):Promise<void>{
    this.error='';this.hint='';
    try{
      const studio=this.controller?.ports.images;
      if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
      this.hint=await studio.export(entry.id)?$r('app.string.port_image_saved'):$r('app.string.port_cancelled');
    }
    catch(_){this.error=$r('app.string.port_image_export_failed');}
  }
  private async remove(ids:string[]):Promise<void>{
    this.error='';this.hint='';
    try{
      const studio=this.controller?.ports.images;
      if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
      await studio.remove(ids);this.hint=$r('app.string.port_deleted');
    }
    catch(_){this.error=$r('app.string.port_delete_failed');}
  }
  private confirmRemove(ids:string[]):void{
    this.getUIContext().showAlertDialog({title:ids.length===1?$r('app.string.imagegen_gallery_delete_title'):$r('app.string.port_gallery_clear'),
      message:$r('app.string.port_image_delete',String(ids.length)),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),fontColor:$r('app.color.miuix_error'),action:()=>{void this.remove(ids);}}});
  }
  @Builder private label(value:ResourceStr){
    Text(value).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).fontWeight(FontWeight.Medium).width('100%')
  }
  @Builder private actions(){
    if(this.name==='ImageGenGallery'){
      if(this.data.gallery.length){
        Button($r('app.string.imagegen_action_clear')).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).backgroundColor(Color.Transparent).fontColor($r('app.color.miuix_error'))
          .enabled(!this.data.busy).onClick(()=>this.confirmRemove(this.data.gallery.map((v:ImageEntry)=>v.id)))
      }
    }else{
      Button($r('app.string.action_save')).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent)
        .id('image-config-save').enabled(!this.data.busy&&this.data.loaded).onClick(()=>{void this.save();})
    }
  }
  @Builder private settings(){
    Column({space:14}){
      Row(){
        Text($r('app.string.imagegen_enable_title')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Toggle({type:ToggleType.Switch,isOn:this.draft.enabled}).enabled(!this.data.busy&&this.data.loaded).id('image-enable').constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).accessibilityText($r('app.string.imagegen_enable_title')).onChange((v:boolean)=>{this.draft.enabled=v;this.changed();})
      }.width('100%')
      Text($r('app.string.port_image_help')).fontSize(T.Footnote)
        .fontColor($r('app.color.pang_text_secondary')).width('100%')
      Button($r('app.string.image_gen_gallery_title')).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).width('100%').fontColor($r('app.color.miuix_primary'))
        .backgroundColor($r('app.color.pang_surface_sunken')).id('image-gallery').enabled(this.data.loaded&&!this.data.busy).onClick(()=>this.controller?.openLinePage('ImageGenGallery'))
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
    Column({space:10}){
      this.label($r('app.string.imagegen_section_service'))
      Select(IMAGE_PRESETS.map((p):SelectOption=>{return {value:p.label};})).id('image-provider').accessibilityText($r('app.string.imagegen_section_service'))
        .width('100%').selected(this.providerIndex()).value(IMAGE_PRESETS[this.providerIndex()].label)
        .onSelect((i:number)=>this.setBackend(i))
      this.label($r('app.string.imagegen_field_model_id'))
      TextInput({text:this.draft.model}).id('image-model').accessibilityText($r('app.string.imagegen_field_model_id')).onChange((v:string)=>{this.draft.model=v;this.changed();})
      this.label($r('app.string.eta_provider_base_url'))
      TextInput({text:this.draft.baseUrl}).id('image-base').accessibilityText($r('app.string.eta_provider_base_url')).onChange((v:string)=>this.address(v))
      this.label($r('app.string.imagegen_field_api_key_local'))
      TextInput({text:this.draft.key,placeholder:this.draft.hasKey&&!this.clearKey?$r('app.string.port_key_saved'):'API Key'})
        .type(InputType.Password).id('image-key').accessibilityText($r('app.string.imagegen_field_api_key_local')).onChange((v:string)=>{this.draft.key=v;this.changed();})
      if(this.draft.hasKey){
        Row(){
          Text($r('app.string.port_key_remove')).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
          Toggle({type:ToggleType.Switch,isOn:this.clearKey}).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).accessibilityText($r('app.string.port_key_remove')).onChange((v:boolean)=>{this.clearKey=v;this.changed();})
        }.width('100%')
      }
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md).enabled(this.data.loaded&&!this.data.busy)
    Column({space:12}){
      this.label($r('app.string.imagegen_section_defaults'))
      Row({space:10}){
        Select(RATIOS.map((v:string):SelectOption=>{return {value:v};})).layoutWeight(1).selected(RATIOS.indexOf(this.draft.ratio))
          .id('image-ratio').accessibilityText($r('app.string.pang_image_ratio',this.draft.ratio)).value(this.draft.ratio).onSelect((i:number)=>{this.draft.ratio=RATIOS[i];this.changed();})
        Select(RESOLUTIONS.map((v:string):SelectOption=>{return {value:v};})).layoutWeight(1).selected(RESOLUTIONS.indexOf(this.draft.resolution))
          .id('image-resolution').accessibilityText($r('app.string.pang_image_resolution',this.draft.resolution)).value(this.draft.resolution).onSelect((i:number)=>{this.draft.resolution=RESOLUTIONS[i];this.changed();})
      }.width('100%')
      Text($r('app.string.port_image_sizes')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      this.label($r('app.string.imagegen_card_prompt_label'))
      TextArea({text:this.prompt,placeholder:$r('app.string.port_image_prompt')}).height(100).id('image-prompt').accessibilityText($r('app.string.imagegen_card_prompt_label')).onChange((v:string)=>{this.prompt=v;})
      if(this.data.busy){
        EtaTextButton({text:$r('app.string.action_cancel'),fill:true,onAction:()=>this.controller?.ports.images?.cancel()})
      }else{
        EtaTextButton({text:$r('app.string.imagegen_action_test'),controlId:'image-test',fill:true,primary:true,
          isEnabled:this.data.loaded&&!this.dirty&&this.draft.hasKey&&!!this.prompt.trim(),onAction:()=>this.confirmTest()})
      }
      if(this.selected&&this.data.gallery.some((v:ImageEntry)=>v.uri===this.selected)){
        Image(this.selected).accessibilityText(this.data.gallery.find((v:ImageEntry)=>v.uri===this.selected)?.prompt||this.prompt).width('100%').height(240).objectFit(ImageFit.Contain).onClick(()=>{this.zoom=this.selected;})
      }
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
  }
  private openGenerationSettings():void{
    const stack=this.controller?.navigation.linePages.snapshot()||[];
    if(stack.length>1&&stack[stack.length-2].name==='ImageGenSettings'){
      this.controller?.back();
    }else if(!this.controller?.openLinePage('ImageGenSettings')){
      this.error=$r('app.string.pang_studio_unavailable');
    }
  }
  @Builder private emptyGallery(){
    Column({space:P.Md}){
      Image($r('app.media.pang_paw')).width(P.Jumbo).height(P.Jumbo).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text($r('app.string.imagegen_gallery_empty_title')).fontSize(T.Headline).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
      EtaTextButton({text:$r('app.string.image_gen_settings_title'),controlId:'image-gallery-settings',
        isEnabled:!!this.controller?.ports.images&&!this.data.busy,onAction:()=>this.openGenerationSettings()})
    }.width('100%').padding(P.Xxxl)
  }
  @Builder private entry(item:ImageEntry){
    Column({space:10}){
      Image(item.uri).width('100%').aspectRatio(item.width/item.height).constraintSize({maxHeight:420,minHeight:P.MinTouchTarget})
        .objectFit(ImageFit.Contain).borderRadius(R.Sm).accessibilityText(item.prompt).onClick(()=>{this.zoom=item.uri;})
      Text(item.prompt).copyOption(CopyOptions.LocalDevice).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).width('100%')
      Text(item.model+' · '+String(item.width)+' × '+String(item.height)+' · '+new Date(item.at).toLocaleString())
        .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      Row({space:8}){
        EtaTextButton({text:$r('app.string.port_image_export'),isEnabled:!this.data.busy,
          onAction:()=>{void this.exportEntry(item);}}).layoutWeight(1)
        Button($r('app.string.action_delete')).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).accessibilityText($r('app.string.imagegen_gallery_delete_image_desc')).layoutWeight(1).enabled(!this.data.busy).fontColor($r('app.color.miuix_error'))
          .backgroundColor($r('app.color.pang_surface_sunken')).onClick(()=>this.confirmRemove([item.id]))
      }.width('100%')
    }.width('100%').padding(14).backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
  }
  @Builder private body(){
    Column(){
      if(this.error||this.data.error||this.hint){
        Text(this.error||(this.data.error?this.failure(this.data.error):this.hint)).fontSize(T.Subhead).padding(10)
          .fontColor(this.error||this.data.error?$r('app.color.miuix_error'):$r('app.color.pang_text_secondary'))
      }
      List({space:12}){
        if(this.name==='ImageGenGallery'){
          if(!this.data.gallery.length){ListItem(){this.emptyGallery()}}
          ForEach(this.data.gallery,(item:ImageEntry)=>{ListItem(){this.entry(item)}},(item:ImageEntry)=>item.id)
        }else{ListItem(){Column({space:12}){this.settings()}.width('100%')}}
      }.width('100%').layoutWeight(1).padding(16)
    }.width('100%').height('100%')
  }
  build(){
    Stack(){
      MiuixScaffoldPage({title:this.name==='ImageGenGallery'?$r('app.string.image_gen_gallery_title'):$r('app.string.image_gen_settings_title'),
        pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),actions:()=>{this.actions();},content:()=>{this.body();}})
      if(this.zoom){Image(this.zoom).width('100%').height('100%').backgroundColor(Color.Black).objectFit(ImageFit.Contain)
        .accessibilityText($r('app.string.port_image_close')).onClick(()=>{this.zoom='';})}
    }.width('100%').height('100%')
  }
}
