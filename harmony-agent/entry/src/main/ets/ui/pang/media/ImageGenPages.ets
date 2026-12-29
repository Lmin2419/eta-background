// Ported from ui/screens/imagegen/{ImageGenSettingsScreen,ImageGenGalleryScreen}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { RunControl } from '../../../core/types';
import { Backend, IMAGE_CREDENTIAL_ERROR } from '../../../core/pang/media/imageGen';
import { ImageLink, STANDALONE, effectiveSize, imageRoot } from '../../../core/pang/media/imageOptions';
import { settingText } from '../shell/SettingText';
import { EtaDropdownItem, EtaOverlayDropdownPreference } from '../../eta/components/EtaDropdownPreference';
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
  @State private testing:boolean=false;
  @State private saving:boolean=false;
  @State private revealed:boolean=false;
  private trial?:RunControl;
  private drafts:Map<Backend,ImageDraft>=new Map<Backend,ImageDraft>();
  private revision:number=0;
  private disposed:boolean=false;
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
      case IMAGE_CREDENTIAL_ERROR:return $r('app.string.imagegen_error_decrypt_failed');
      case 'CANCELLED':return $r('app.string.port_cancelled');
      default:return $r('app.string.pang_studio_unavailable');
    }
  }
  aboutToAppear():void{
    const studio=this.controller?.ports.images;
    if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
    this.disposed=false;this.draft=studio.pageDraft(studio.snapshot().settings.backend);
    this.unsubscribe=studio.observe(()=>{this.data=studio.snapshot();});
    this.releaseBack=this.controller?.navigation.linePages.attachBack(()=>{
      if(!this.zoom)return false;
      this.zoom='';return true;
    });
  }
  aboutToDisappear():void{
    this.disposed=true;this.revision++;this.unsubscribe?.();this.releaseBack?.();
    this.trial?.stop();this.draft.key='';this.drafts.clear();
  }
  private changed():void{this.error='';this.hint='';this.revision++;this.dirty=true;}
  private providerIndex():number{return IMAGE_PRESETS.findIndex(p=>p.backend===this.draft.backend);}
  private rememberDraft():void{
    this.draft.clearKey=this.clearKey;
    const copy=this.controller?.ports.images?.copyDraft(this.draft);
    if(copy)this.drafts.set(copy.backend,copy);
  }
  private setBackend(i:number):void{
    if(this.data.busy||this.providerIndex()===i||!IMAGE_PRESETS[i])return;
    this.rememberDraft();
    const backend=IMAGE_PRESETS[i].backend;
    const next=this.drafts.get(backend)||this.controller?.ports.images?.pageDraft(backend)||preset(i);
    next.ratio=this.draft.ratio;next.enabled=this.draft.enabled;next.resolution=effectiveSize(next,this.draft.resolution);
    this.draft=next;this.revealed=false;
    this.clearKey=!!next.clearKey;this.changed();
  }
  private address(v:string):void{
    if(this.draft.baseUrl===v)return;
    this.draft.baseUrl=v;this.resetKey();
  }
  private resetKey():void{
    this.draft.key='';this.draft.hasKey=false;this.draft.clearKey=true;
    this.clearKey=true;this.revealed=false;this.changed();
  }
  private apiKey(value:string):void{
    this.draft.key=value;this.draft.clearKey=true;this.clearKey=true;
    this.draft.hasKey=false;this.draft.linkedProviderId=STANDALONE;this.changed();
  }
  private async reveal():Promise<void>{
    if(this.revealed){this.revealed=false;return;}
    const revision=this.revision;
    if(this.draft.hasKey&&!this.clearKey&&!this.draft.key){
      try{
        const key=await this.controller?.ports.images?.savedKey(this.draft.backend);
        if(this.disposed||revision!==this.revision||!key)return;
        this.draft.key=key;
      }catch(_){this.error=$r('app.string.imagegen_error_decrypt_failed');return;}
    }
    this.revealed=true;
  }
  private channel(backend:Backend,short:boolean):Resource{
    if(backend==='openai_compatible')return short?$r('app.string.imagegen_backend_short_openai'):$r('app.string.imagegen_backend_openai');
    if(backend==='xai')return short?$r('app.string.imagegen_backend_short_xai'):$r('app.string.imagegen_backend_xai');
    if(backend==='doubao')return short?$r('app.string.imagegen_backend_short_doubao'):$r('app.string.imagegen_backend_doubao');
    if(backend==='qwen')return short?$r('app.string.imagegen_backend_short_qwen'):$r('app.string.imagegen_backend_qwen');
    if(backend==='siliconflow')return short?$r('app.string.imagegen_backend_short_siliconflow'):$r('app.string.imagegen_backend_siliconflow');
    return short?$r('app.string.imagegen_backend_short_gemini'):$r('app.string.imagegen_backend_gemini');
  }
  private channels():EtaDropdownItem[]{
    return IMAGE_PRESETS.map((option):EtaDropdownItem=>new EtaDropdownItem(option.backend,this.channel(option.backend,false)));
  }
  private link():ImageLink|undefined{
    const item=this.controller?.ports.images?.linked(this.draft);
    return item?.hasApiKey?item:undefined;
  }
  private credentialSources():EtaDropdownItem[]{
    const items:EtaDropdownItem[]=[];
    if(this.draft.backend!=='doubao')items.push(new EtaDropdownItem('auto',$r('app.string.imagegen_link_auto_match')));
    const available=this.controller?.ports.images?.links(this.draft.backend)||[];
    for(const item of available)items.push(new EtaDropdownItem('linked-'+item.id,item.hasApiKey?
      item.name:$r('app.string.imagegen_link_provider_no_key',item.name)));
    const source=this.draft.linkedProviderId;
    if(source&&source!==STANDALONE&&!available.some((option:ImageLink)=>option.id===source)){
      items.push(new EtaDropdownItem('linked-'+source,$r('app.string.imagegen_link_provider_no_key',source)));
    }
    items.push(new EtaDropdownItem(STANDALONE,$r('app.string.imagegen_link_standalone')));
    return items;
  }
  private credentialIndex():number{
    const id=this.draft.linkedProviderId;
    const selected=id===STANDALONE?STANDALONE:id?'linked-'+id:'auto';
    return Math.max(0,this.credentialSources().findIndex((x:EtaDropdownItem)=>x.id===selected));
  }
  private selectCredential(index:number):void{
    const item=this.credentialSources()[index];if(!item)return;
    if(item.id!==STANDALONE)this.resetKey();
    this.draft.linkedProviderId=item.id==='auto'?'':item.id===STANDALONE?STANDALONE:item.id.slice(7);
    this.changed();
  }
  private async save():Promise<void>{
    const service=this.controller?.ports.images;if(!service||this.data.busy||this.saving)return;
    this.error='';this.hint='';this.saving=true;this.rememberDraft();
    try{
      await service.saveAll(this.draft.backend,Array.from(this.drafts.values()));
      if(this.disposed)return;
      this.draft=service.snapshot().settings;this.drafts.clear();this.dirty=false;this.clearKey=false;this.revealed=false;
      this.hint=this.draft.enabled?$r('app.string.imagegen_status_saved_enabled'):$r('app.string.imagegen_status_saved');
    }catch(error){
      const cause=(error as Error).message;
      this.error=cause===STUDIO_FAILURES.model?$r('app.string.imagegen_error_model_id_empty'):
        cause===STUDIO_FAILURES.missing?$r('app.string.imagegen_error_enable_requires_api_key'):
          cause===STUDIO_FAILURES.save?$r('app.string.imagegen_error_save_failed'):this.failure(cause);
    }finally{this.saving=false;}
  }
  private async generate():Promise<void>{
    const service=this.controller?.ports.images;if(!service||this.testing||this.disposed)return;
    this.error='';this.hint='';this.selected='';this.testing=true;
    const trial=new RunControl();this.trial=trial;
    try{
      this.draft.clearKey=this.clearKey;
      const made=await service.test(this.draft,settingText(this.getUIContext(),'imagegen_test_saved_prompt'),trial);
      if(this.disposed||trial.cancelled)return;
      this.selected=made.uri;this.hint=$r('app.string.imagegen_status_test_success',made.width,made.height);
    }catch(error){
      if(this.disposed||trial.cancelled)return;
      const cause=(error as Error).message;
      this.error=cause===STUDIO_FAILURES.credentials?$r('app.string.imagegen_error_test_requires_api_key'):
        cause===STUDIO_FAILURES.model?$r('app.string.imagegen_error_model_id_empty'):
          $r('app.string.imagegen_error_test_failed',this.failure(cause));
    }finally{this.testing=false;this.trial=undefined;}
  }
  private confirmTest():void{
    if(this.data.busy||this.testing)return;
    const link=this.link();
    if(!link&&!this.draft.key.trim()&&(!this.draft.hasKey||this.clearKey)){
      this.error=$r('app.string.imagegen_error_test_requires_api_key');return;
    }
    const revision=this.revision;
    this.getUIContext().showAlertDialog({title:$r('app.string.imagegen_action_test'),
      message:$r('app.string.port_image_cost',this.draft.model,link?.baseUrl||imageRoot(this.draft)),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_confirm'),fontColor:$r('app.color.miuix_primary'),action:()=>{
        if(revision!==this.revision||this.link()?.baseUrl!==link?.baseUrl||this.link()?.id!==link?.id)return;
        void this.generate();
      }}});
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
  @Builder private revealAction(){
    Button({type:ButtonType.Circle}){
      Image(this.revealed?$r('app.media.ic_rounded_visibility_off'):$r('app.media.ic_rounded_visibility'))
        .width(P.Xl).height(P.Xl).fillColor($r('app.color.pang_text_secondary'))
    }.width(P.MinTouchTarget).height(P.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
      .id('image-key-reveal').accessibilityText($r('app.string.imagegen_toggle_api_key_visibility')).onClick(()=>{void this.reveal();})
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
      EtaOverlayDropdownPreference({controlId:'image-provider',title:$r('app.string.imagegen_provider_channel'),
        items:this.channels(),selectedIndex:this.providerIndex(),onSelectedIndexChange:(i:number)=>this.setBackend(i)})
      EtaOverlayDropdownPreference({controlId:'image-link',title:$r('app.string.imagegen_credential_source'),
        items:this.credentialSources(),selectedIndex:this.credentialIndex(),onSelectedIndexChange:(i:number)=>this.selectCredential(i)})
      this.label($r('app.string.imagegen_field_model_id'))
      TextInput({text:this.draft.model}).id('image-model').accessibilityText($r('app.string.imagegen_field_model_id')).onChange((v:string)=>{this.draft.model=v;this.changed();})
      if(this.link()){
        Text($r('app.string.imagegen_linked_provider_footer_with_url',this.link()?.name||'',this.link()?.baseUrl||'')).width('100%')
      }else{
      this.label($r('app.string.eta_provider_base_url'))
      TextInput({text:this.draft.baseUrl}).id('image-base').accessibilityText($r('app.string.eta_provider_base_url')).onChange((v:string)=>this.address(v))
      this.label($r('app.string.imagegen_field_api_key_local'))
      Row(){
      TextInput({text:this.draft.key,placeholder:this.draft.hasKey&&!this.clearKey?$r('app.string.port_key_saved'):'API Key'})
        .type(this.revealed?InputType.Normal:InputType.Password).enableAutoFill(false).showPasswordIcon(false).layoutWeight(1).id('image-key').accessibilityText($r('app.string.imagegen_field_api_key_local')).onChange((v:string)=>this.apiKey(v))
      this.revealAction()
      }.width('100%')
      if(this.draft.hasKey){
        Row(){
          Text($r('app.string.port_key_remove')).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
          Toggle({type:ToggleType.Switch,isOn:this.clearKey}).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).accessibilityText($r('app.string.port_key_remove')).onChange((v:boolean)=>{this.clearKey=v;this.draft.key='';this.draft.clearKey=v;this.changed();})
        }.width('100%')
      }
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
      if(this.testing){
        EtaTextButton({text:$r('app.string.action_cancel'),fill:true,onAction:()=>this.trial?.stop()})
      }else{
        EtaTextButton({text:$r('app.string.imagegen_action_test'),controlId:'image-test',fill:true,primary:true,
          isEnabled:this.data.loaded&&!this.data.busy,onAction:()=>this.confirmTest()})
      }
      if(this.selected&&this.data.gallery.some((v:ImageEntry)=>v.uri===this.selected)){
        Image(this.selected).accessibilityText(this.data.gallery.find((v:ImageEntry)=>v.uri===this.selected)?.prompt||'').width('100%').height(240).objectFit(ImageFit.Contain).onClick(()=>{this.zoom=this.selected;})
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
      if(item.backend){Text(this.channel(item.backend,true)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')}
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
      if(this.error&&!this.data.error&&this.draft.enabled&&!this.draft.hasKey&&!this.draft.key.trim()&&!this.link()){
        Text(this.failure(STUDIO_FAILURES.missing)).fontColor($r('app.color.miuix_error')).fontSize(T.Footnote)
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
