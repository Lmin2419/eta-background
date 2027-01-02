// Ported from ui/screens/imagegen/{ImageGenSettingsScreen,ImageGenGalleryScreen}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ImageTypography, imageTypography } from '../../../core/pang/media/imageTypography';
import { common } from '@kit.AbilityKit';
import { accessibility } from '@kit.AccessibilityKit';
import { shareGenerated } from '../../../platform/pang/media/GeneratedGallery';
import { ChatImageViewer } from './ChatImageViewer';
import { RunControl } from '../../../core/types';
import { Backend, IMAGE_CREDENTIAL_ERROR } from '../../../core/pang/media/imageGen';
import { ImageConfirmation } from './ImageConfirmation';
import { ImageSettingField } from './ImageSettingField';
import { EtaArrowPreference,EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { ImageLink, ImageModel, STANDALONE, effectiveSize, imageModels, formatImageBytes, supportedSizes,
  qualityTier,deprecatedImage } from '../../../core/pang/media/imageOptions';
import { settingText } from '../shell/SettingText';
import { ImageSettingChoice } from './ImageSettingChoice';
import { EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { FoundationController } from '../../../core/foundation/controller';
import { ImageDraft, ImageEntry, StudioState, STUDIO_FAILURES, IMAGE_PRESETS, RATIOS, emptyStudio, preset } from '../../../core/pang/media/imageGen';
import { PangShapes as R, PangTypography as T, PangSpacing as P } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct ImageGenPages{
  @Provide('pangImageTypography') private typography:ImageTypography=imageTypography(1);
  @Provide('pangSettingsRows49') private useSettingsRows:boolean=true;
  controller?:FoundationController;
  name:string='';
  @State private data:StudioState=emptyStudio();
  @State private draft:ImageDraft=preset(0);
  @State private testing:boolean=false;
  @State private saving:boolean=false;
  @State private revealed:boolean=false;
  private trial?:RunControl;
  private confirmation?:CustomDialogController;
  private drafts:Map<Backend,ImageDraft>=new Map<Backend,ImageDraft>();
  private revision:number=0;
  private disposed:boolean=false;
  @State private selected:string='';
  @State private hint:ResourceStr='';
  @State private error:ResourceStr='';
  @State private noticeInView:boolean=false;
  private noticeEpoch:number=0;
  private noticeVisibility(visible:boolean):void{
    // A disappearing notice can report its last visibility synchronously
    // during a builder update. Commit only the newest event after render.
    const epoch=++this.noticeEpoch;
    setTimeout(()=>{
      if(epoch===this.noticeEpoch&&!this.disposed)this.noticeInView=visible;
    },0);
  }
  @State private missingKey:boolean=false;
  @State private clearKey:boolean=false;
  @State private zoom:string='';
  @State private viewing:boolean=false;
  @State private visible:ImageEntry[]=[];
  @State private page:number=0;
  private refreshGallery():void{
    const studio=this.controller?.ports.images;
    if(!studio)return;
    const snapshot=studio.snapshot();
    if(!this.data.loaded&&snapshot.loaded)this.draft=studio.pageDraft(snapshot.settings.backend);
    this.data=snapshot;
    if(this.name!=='ImageGenGallery')return;
    const active=this.viewing?this.visible[this.page]?.id:'';
    const items=snapshot.gallery.filter((item:ImageEntry)=>!snapshot.pendingDeletion?.includes(item.id));
    this.visible=items;
    if(active){
      const position=items.findIndex((item:ImageEntry)=>item.id===active);
      if(position<0)this.viewing=false;else this.page=position;
    }
  }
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
  private refreshTypography():void{
    const ui=this.getUIContext();
    const measured=imageTypography(ui.px2vp(ui.fp2px(10))/10);
    if(this.typography.title!==measured.title||this.typography.stack!==measured.stack)this.typography=measured;
  }
  aboutToAppear():void{
    this.refreshTypography();
    const studio=this.controller?.ports.images;
    if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
    this.disposed=false;this.draft=studio.pageDraft(studio.snapshot().settings.backend);
    this.unsubscribe=studio.observe(()=>this.refreshGallery());
    this.releaseBack=this.controller?.navigation.linePages.attachBack(()=>{
      if(this.viewing){this.viewing=false;return true;}
      if(!this.zoom)return false;
      this.zoom='';return true;
    });
  }
  aboutToDisappear():void{
    this.disposed=true;this.revision++;this.unsubscribe?.();this.releaseBack?.();
    this.confirmation?.close();this.confirmation=undefined;
    this.trial?.stop();this.draft.key='';this.drafts.clear();
  }
  private changed():void{this.error='';this.hint='';this.revision++;this.missingKey=false;}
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
    // The saved draft intentionally has an empty password. A native editor may
    // echo that reset, which is not a request to remove the stored credential.
    if(this.draft.key===value)return;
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
    this.missingKey=false;this.error='';this.hint='';this.saving=true;this.rememberDraft();
    try{
      await service.saveAll(this.draft.backend,Array.from(this.drafts.values()));
      if(this.disposed)return;
      this.draft=service.snapshot().settings;this.drafts.clear();this.missingKey=false;this.clearKey=false;this.revealed=false;
      this.hint=this.draft.enabled?$r('app.string.imagegen_status_saved_enabled'):$r('app.string.imagegen_status_saved');
    }catch(error){
      const cause=(error as Error).message;
      this.missingKey=cause===STUDIO_FAILURES.missing;
      this.error=cause===STUDIO_FAILURES.model?$r('app.string.imagegen_error_model_id_empty'):
        cause===STUDIO_FAILURES.missing?$r('app.string.imagegen_error_enable_requires_api_key'):
          cause===STUDIO_FAILURES.save?$r('app.string.imagegen_error_save_failed'):this.failure(cause);
    }finally{this.saving=false;}
  }
  private async generate():Promise<void>{
    const service=this.controller?.ports.images;if(!service||this.testing||this.disposed)return;
    this.missingKey=false;this.error='';this.hint='';this.selected='';this.testing=true;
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
    this.missingKey=false;this.hint='';this.error='';
    const link=this.link();
    if(!link&&!this.draft.key.trim()&&(!this.draft.hasKey||this.clearKey)){
      this.error=$r('app.string.imagegen_error_test_requires_api_key');return;
    }
    const revision=this.revision,studio=this.controller?.ports.images;
    if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
    let model='',service='';
    try{
      const target=studio.testTarget(this.draft);
      model=target.model;service=target.service;
    }catch(error){this.error=this.failure((error as Error).message);return;}
    this.confirmation=new CustomDialogController({customStyle:true,builder:ImageConfirmation({
      title:$r('app.string.imagegen_action_test'),
      summary:$r('app.string.port_image_cost',model,service),
      onAccept:()=>{
        if(this.disposed||revision!==this.revision||this.link()?.baseUrl!==link?.baseUrl||this.link()?.id!==link?.id)return;
        void this.generate();
      }
    })});
    this.confirmation.open();
  }
  private galleryToast(message:Resource):void{
    if(this.disposed)return;
    try{this.getUIContext().getPromptAction().showToast({message});}catch(_){}
  }
  private async exportEntry(entry:ImageEntry):Promise<void>{
    this.error='';this.hint='';
    try{
      const studio=this.controller?.ports.images;
      if(!studio){this.error=$r('app.string.pang_studio_unavailable');return;}
      const result=await studio.export(entry.id)?$r('app.string.port_image_saved'):$r('app.string.port_cancelled');
      this.galleryToast(result);
    }
    catch(_){this.controller?.log('storage','image.gallery.export');
      this.galleryToast($r('app.string.port_image_export_failed'));}
  }
  private async shareEntry(item:ImageEntry):Promise<void>{
    try{await shareGenerated(this.getUIContext().getHostContext() as common.UIAbilityContext,item.uri);}
    catch(_){this.controller?.log('storage','image.gallery.share');
      this.galleryToast($r('app.string.imagegen_card_share_failed'));}
  }
  private stageDeletion(item:ImageEntry):void{
    this.error='';this.hint='';
    const ui=this.getUIContext();
    let timeout=4000;
    try{if(accessibility.isScreenReaderOpenSync())timeout=10000;}catch(_){}
    this.controller?.ports.images?.stageRemoval(item.id,timeout,()=>{
      ui.getPromptAction().showToast({message:$r('app.string.imagegen_gallery_delete_failed')});
    });
  }
  private async clearGallery(ids:string[]):Promise<void>{
    const studio=this.controller?.ports.images;
    if(!studio||this.disposed)return;
    this.error='';this.hint='';
    try{
      const selected=new Set(ids);
      const current=studio.snapshot().gallery.filter((v:ImageEntry)=>selected.has(v.id));
      if(current.length)await studio.remove(current.map((v:ImageEntry)=>v.id));
      const count=current.length;
      this.galleryToast(count<1?$r('app.string.imagegen_gallery_nothing_to_clear'):
        count===1?$r('app.string.imagegen_gallery_cleared_one',count):$r('app.string.imagegen_gallery_cleared_other',count));
    }catch(_){if(!this.disposed)this.error=$r('app.string.imagegen_gallery_delete_failed');}
  }
  private totalSize():string{return formatImageBytes(this.data.gallery.reduce((sum:number,item:ImageEntry):number=>sum+(item.bytes||0),0));}
  private header():Resource{
    const count=this.data.gallery.length;
    const summary=count===1?settingText(this.getUIContext(),'imagegen_gallery_header_summary_one'):settingText(this.getUIContext(),'imagegen_gallery_header_summary_other');
    return $r('app.string.imagegen_gallery_header_with_delete',summary.replace('%1$d',String(count)).replace('%2$s',this.totalSize()));
  }
  private confirmClear():void{
    const count=this.data.gallery.length,ids=this.data.gallery.map((v:ImageEntry)=>v.id);
    this.confirmation=new CustomDialogController({customStyle:true,builder:ImageConfirmation({
      title:$r('app.string.imagegen_gallery_clear_title'),
      summary:count===1?$r('app.string.imagegen_gallery_clear_message_one',count,this.totalSize()):$r('app.string.imagegen_gallery_clear_message_other',count,this.totalSize()),
      accept:$r('app.string.imagegen_action_clear'),destructive:true,onAccept:()=>{void this.clearGallery(ids);}
    })});
    this.confirmation.open();
  }
  @Builder private actions(){
    if(this.name==='ImageGenGallery'){
      if(this.data.gallery.length){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_delete_outline')).width(24).height(24).fillColor($r('app.color.pang_text_primary'))
        }.width(48).height(48).padding(0).id('image-gallery-clear').backgroundColor(Color.Transparent)
          .accessibilityText($r('app.string.imagegen_gallery_clear_title')).enabled(!this.data.busy).onClick(()=>this.confirmClear())
      }
    }else{
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_image')).width(P.Xxl).height(P.Xxl).fillColor($r('app.color.pang_text_primary'))
      }.width(P.MinTouchTarget).height(P.MinTouchTarget).backgroundColor(Color.Transparent).padding(0)
        .id('image-gallery').accessibilityText($r('app.string.image_gen_gallery_title')).enabled(this.data.loaded&&!this.data.busy)
        .onClick(()=>this.controller?.openLinePage('ImageGenGallery'))
      Button($r('app.string.action_save')).constraintSize({minHeight:P.MinTouchTarget,minWidth:P.MinTouchTarget}).fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent)
        .id('image-config-save').enabled(!this.data.busy&&this.data.loaded).onClick(()=>{void this.save();})
    }
  }
  private setModel(model:string):void{
    if(this.draft.model===model)return;
    this.draft.model=model;this.draft.resolution=effectiveSize(this.draft);this.changed();
  }
  private models():EtaDropdownItem[]{
    const options=imageModels[this.draft.backend].map((preset:ImageModel,i:number):EtaDropdownItem=>
      new EtaDropdownItem(String(i),preset.id==='Kwai-Kolors/Kolors'?$r('app.string.imagegen_preset_label_kolors'):preset.label));
    options.push(new EtaDropdownItem('custom',$r('app.string.imagegen_preset_custom_model')));
    return options;
  }
  private presetIndex():number{
    const list=imageModels[this.draft.backend],index=list.findIndex((option:ImageModel)=>option.id===this.draft.model.trim());
    return index<0?list.length:index;
  }
  private ratioOptions():EtaDropdownItem[]{
    return [new EtaDropdownItem('auto',$r('app.string.imagegen_aspect_ratio_auto')),
      new EtaDropdownItem('1_1',$r('app.string.imagegen_aspect_ratio_1_1')),new EtaDropdownItem('16_9',$r('app.string.imagegen_aspect_ratio_16_9')),
      new EtaDropdownItem('9_16',$r('app.string.imagegen_aspect_ratio_9_16')),new EtaDropdownItem('4_3',$r('app.string.imagegen_aspect_ratio_4_3')),
      new EtaDropdownItem('3_4',$r('app.string.imagegen_aspect_ratio_3_4')),new EtaDropdownItem('3_2',$r('app.string.imagegen_aspect_ratio_3_2')),
      new EtaDropdownItem('2_3',$r('app.string.imagegen_aspect_ratio_2_3'))];
  }
  private sizeLabel(value:string):Resource{
    if(qualityTier(this.draft))return value==='1K'?$r('app.string.imagegen_quality_standard_auto'):$r('app.string.imagegen_quality_high');
    return value==='1K'?$r('app.string.imagegen_resolution_1k'):value==='2K'?$r('app.string.imagegen_resolution_2k'):
      value==='8K'?$r('app.string.pang53_imagegen_resolution_8k'):$r('app.string.imagegen_resolution_4k');
  }
  private sizes():EtaDropdownItem[]{
    return supportedSizes(this.draft).map((value:string):EtaDropdownItem=>new EtaDropdownItem(value,this.sizeLabel(value)));
  }
  private urlTitle():Resource{
    switch(this.draft.backend){
      case 'gemini':return $r('app.string.imagegen_field_base_url_optional');
      case 'openai_compatible':return $r('app.string.imagegen_field_openai_base_url');
      case 'doubao':return $r('app.string.imagegen_field_doubao_base_url');
      case 'qwen':return $r('app.string.imagegen_field_qwen_base_url');
      case 'siliconflow':return $r('app.string.imagegen_field_siliconflow_base_url');
      case 'xai':return $r('app.string.pang_imagegen_xai_base_url');
    }
  }
  private gallerySummary():Resource{
    const count=this.data.gallery.length;
    if(!count)return $r('app.string.imagegen_gallery_summary_empty');
    const bytes=formatImageBytes(this.data.gallery.reduce((sum:number,item:ImageEntry):number=>sum+(item.bytes||0),0));
    return count===1?$r('app.string.imagegen_gallery_summary_one',count,bytes):$r('app.string.imagegen_gallery_summary_other',count,bytes);
  }
  @Builder private imageIcon(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_image'),color:$r('app.color.eta_preference_orange')})
  }
  @Builder private galleryIcon(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_image'),color:$r('app.color.eta_preference_green')})
  }
  @Builder private enable(){
    EtaSwitchPreference({title:$r('app.string.imagegen_enable_title'),summary:$r('app.string.imagegen_enable_summary'),
      controlId:'image-enable',checked:this.draft.enabled,hasLeading:true,startAction:()=>{this.imageIcon();},
      onCheckedChange:(value:boolean)=>{this.draft.enabled=value;this.changed();}}).padding({top:P.Xs,bottom:P.Xxs})
  }
  @Builder private service(){
    Column(){
      ImageSettingChoice({controlId:'image-provider',title:$r('app.string.imagegen_provider_channel'),
        items:this.channels(),selectedIndex:this.providerIndex(),onSelectedIndexChange:(i:number)=>this.setBackend(i)})
      EtaPreferenceDivider({hasLeading:false})
      ImageSettingChoice({controlId:'image-link',title:$r('app.string.imagegen_credential_source'),
        items:this.credentialSources(),selectedIndex:this.credentialIndex(),onSelectedIndexChange:(i:number)=>this.selectCredential(i)})
      EtaPreferenceDivider({hasLeading:false})
      ImageSettingChoice({controlId:'image-presets',title:$r('app.string.imagegen_model_presets'),
        items:this.models(),selectedIndex:this.presetIndex(),onSelectedIndexChange:(i:number)=>{
          const preset=imageModels[this.draft.backend][i];this.setModel(preset?preset.id:'');
        }})
      if(this.link()){
        EtaPreferenceDivider({hasLeading:false})
        Text($r('app.string.imagegen_linked_provider_footer_with_url',this.link()?.name||'',
          this.link()?.baseUrl||$r('app.string.imagegen_official_default'))).width('100%')
          .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(P.Lg).id('image-linked-info')
      }
      if(deprecatedImage(this.draft,this.link()?.baseUrl||this.draft.baseUrl)){
        EtaPreferenceDivider({hasLeading:false})
        Text($r('app.string.imagegen_deprecation_gpt_image_1')).width('100%')
          .fontSize(T.Subhead).fontColor($r('app.color.eta_status_warning')).padding(P.Lg).id('image-retired-note')
      }
    }.width('100%')
  }
  @Builder private connection(){
    Column(){
      Column({space:P.Md}){
        ImageSettingField({controlId:'image-model',source:this.draft.backend,value:this.draft.model,
          label:this.draft.backend==='doubao'?$r('app.string.imagegen_field_model_or_endpoint_id'):$r('app.string.imagegen_field_model_id'),
          change:(v:string)=>this.setModel(v)})
        if(!this.link()){
          ImageSettingField({controlId:'image-base',source:this.draft.backend,label:this.urlTitle(),value:this.draft.baseUrl,
            change:(v:string)=>this.address(v)})
          if(this.draft.backend==='gemini'&&this.draft.geminiVertex){
            ImageSettingField({controlId:'image-project',label:$r('app.string.imagegen_field_vertex_project'),value:this.draft.vertexProject||'',
              change:(v:string)=>{this.draft.vertexProject=v;this.resetKey();}})
            ImageSettingField({controlId:'image-location',label:$r('app.string.imagegen_field_vertex_location_default'),value:this.draft.vertexLocation||'',
              change:(v:string)=>{this.draft.vertexLocation=v;this.resetKey();}})
          }
          ImageSettingField({controlId:'image-key',source:this.draft.backend,label:$r('app.string.imagegen_field_api_key_local'),
            value:this.draft.key,secret:true,hidden:!this.revealed,saved:this.draft.hasKey&&!this.clearKey,
            change:(v:string)=>this.apiKey(v),reveal:()=>{void this.reveal();}})
        }
      }.width('100%').padding(P.Lg)
      if(!this.link()&&this.draft.hasKey){
        EtaPreferenceDivider({hasLeading:false})
        EtaSwitchPreference({title:$r('app.string.port_key_remove'),controlId:'image-key-remove',checked:this.clearKey,
          onCheckedChange:(value:boolean)=>{this.clearKey=value;this.draft.key='';this.draft.clearKey=value;this.revealed=false;this.changed();}})
      }
      if(!this.link()&&this.draft.backend==='gemini'){
        EtaPreferenceDivider({hasLeading:false})
        ImageSettingChoice({controlId:'image-platform',title:$r('app.string.imagegen_gemini_platform'),
          items:[new EtaDropdownItem('studio','Google AI Studio'),new EtaDropdownItem('vertex','Google Cloud Vertex AI')],
          selectedIndex:this.draft.geminiVertex?1:0,onSelectedIndexChange:(i:number)=>{
            if(!!this.draft.geminiVertex===(i===1))return;
            this.draft.geminiVertex=i===1;
            if(this.draft.baseUrl===IMAGE_PRESETS[0].baseUrl)this.draft.baseUrl='';
            this.resetKey();
          }})
      }
      if(!this.link()&&this.draft.backend==='qwen'){
        EtaPreferenceDivider({hasLeading:false})
        ImageSettingChoice({controlId:'image-region',title:$r('app.string.imagegen_qwen_region'),
          items:[new EtaDropdownItem('beijing',$r('app.string.imagegen_qwen_region_beijing')),
            new EtaDropdownItem('singapore',$r('app.string.imagegen_qwen_region_singapore'))],
          selectedIndex:this.draft.singapore?1:0,onSelectedIndexChange:(i:number)=>{
            if(!!this.draft.singapore===(i===1))return;
            this.draft.singapore=i===1;
            if(this.draft.baseUrl===IMAGE_PRESETS[4].baseUrl)this.draft.baseUrl='';
            this.resetKey();
          }})
      }
    }.width('100%')
  }
  @Builder private defaults(){
    Column(){
      ImageSettingChoice({controlId:'image-ratio',title:$r('app.string.imagegen_default_aspect_ratio'),
        items:this.ratioOptions(),selectedIndex:RATIOS.indexOf(this.draft.ratio),
        onSelectedIndexChange:(i:number)=>{this.draft.ratio=RATIOS[i];this.changed();}})
      EtaPreferenceDivider({hasLeading:false})
      if(supportedSizes(this.draft).length>1){
        ImageSettingChoice({controlId:'image-resolution',title:qualityTier(this.draft)?
          $r('app.string.imagegen_default_quality_tier'):$r('app.string.imagegen_default_resolution'),
          items:this.sizes(),selectedIndex:supportedSizes(this.draft).indexOf(effectiveSize(this.draft)),
          onSelectedIndexChange:(i:number)=>{this.draft.resolution=supportedSizes(this.draft)[i];this.changed();}})
      }else{
        EtaPreferenceRow({controlId:'image-resolution-fixed',title:$r('app.string.imagegen_default_resolution'),
          summary:$r('app.string.imagegen_resolution_fixed_by_model',this.sizeLabel(effectiveSize(this.draft)))})
      }
      if(this.draft.backend==='doubao'){
        EtaPreferenceDivider({hasLeading:false})
        EtaSwitchPreference({controlId:'image-watermark',title:$r('app.string.imagegen_doubao_watermark_title'),
          summary:$r('app.string.imagegen_doubao_watermark_summary'),checked:!!this.draft.watermark,
          onCheckedChange:(v:boolean)=>{this.draft.watermark=v;this.changed();}})
      }
      if(this.draft.backend==='qwen'){
        EtaPreferenceDivider({hasLeading:false})
        EtaSwitchPreference({controlId:'image-extend',title:$r('app.string.imagegen_qwen_prompt_extend_title'),
          summary:$r('app.string.imagegen_qwen_prompt_extend_summary'),checked:this.draft.promptExtend!==false,
          onCheckedChange:(v:boolean)=>{this.draft.promptExtend=v;this.changed();}})
        EtaPreferenceDivider({hasLeading:false})
        EtaSwitchPreference({controlId:'image-watermark',title:$r('app.string.imagegen_qwen_watermark_title'),
          checked:!!this.draft.watermark,onCheckedChange:(v:boolean)=>{this.draft.watermark=v;this.changed();}})
      }
    }.width('100%')
  }
  @Builder private notice(){
    Column(){
      Text(this.error||(this.data.error?this.failure(this.data.error):this.hint)).fontSize(T.Subhead).width('100%')
        .fontColor(this.error||this.data.error?$r('app.color.eta_status_error'):$r('app.color.eta_status_success')).id('image-feedback')
      if(this.missingKey){
        Text(this.failure(STUDIO_FAILURES.missing)).fontColor($r('app.color.pang_text_secondary')).fontSize(T.Footnote).width('100%')
      }
    }.width('100%').padding({left:14,right:14,top:10,bottom:10}).borderRadius(R.Md)
      .backgroundColor(this.error||this.data.error?$r('app.color.pang_danger_soft'):$r('app.color.pang_success_soft'))
      .margin({left:P.Lg,right:P.Lg})
  }
  @Builder private galleryLink(){
    EtaArrowPreference({controlId:'image-gallery-summary',title:$r('app.string.image_gen_gallery_title'),summary:this.gallerySummary(),
      hasLeading:true,startAction:()=>{this.galleryIcon();},onAction:()=>this.controller?.openLinePage('ImageGenGallery')})
  }
  @Builder private settings(){
    Column(){
      EtaPreferenceGroup({content:()=>{this.enable();}})
      EtaPreferenceGroupTitle({title:$r('app.string.imagegen_section_service')})
      EtaPreferenceGroup({content:()=>{this.service();}})
      EtaPreferenceGroupTitle({title:$r('app.string.imagegen_section_connection')}).offset({y:P.Xxs})
      EtaPreferenceGroup({content:()=>{this.connection();}})
      EtaPreferenceGroupTitle({title:$r('app.string.imagegen_section_defaults')}).offset({y:P.Xxs})
      EtaPreferenceGroup({content:()=>{this.defaults();}})
    }.width('100%').enabled(!this.data.busy)
    Row({space:P.Md}){
      EtaTextButton({text:this.testing?$r('app.string.imagegen_action_testing'):$r('app.string.imagegen_action_test'),
        controlId:'image-test',fill:true,primary:true,isEnabled:!this.data.busy,onAction:()=>this.confirmTest()}).layoutWeight(1)
      EtaTextButton({text:this.saving?$r('app.string.imagegen_action_saving'):$r('app.string.imagegen_action_save_config'),
        controlId:'image-save',fill:true,primary:true,isEnabled:!this.data.busy,onAction:()=>{void this.save();}}).layoutWeight(1)
    }.width('100%').padding({left:P.Lg,right:P.Lg,top:P.Xs,bottom:P.Xs})
    if(this.testing){
      EtaTextButton({text:$r('app.string.action_cancel'),controlId:'image-trial-cancel',onAction:()=>this.trial?.stop()})
    }
    if(this.error||this.hint||this.data.error){
      Column(){this.notice()}.width('100%').padding({top:6,bottom:6})
        .onVisibleAreaChange([0.9],(visible:boolean)=>{this.noticeVisibility(visible);})
    }
    if(this.selected&&this.data.gallery.some((v:ImageEntry)=>v.uri===this.selected)){
      Row({space:P.Md}){
        Image(this.selected).accessibilityText($r('app.string.imagegen_test_preview_desc')).width(64).height(64)
          .objectFit(ImageFit.Cover).borderRadius(R.Sm)
        Text($r('app.string.imagegen_test_preview_title')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      }.padding(P.Sm).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Lg)
        .id('image-test-preview').onClick(()=>{this.zoom=this.selected;})
    }
    Column(){EtaPreferenceGroup({content:()=>{this.galleryLink();}})}.width('100%').enabled(!this.data.busy).padding({top:P.Lg})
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
    Column(){
      Image($r('app.media.pang_paw_done')).width(56).height(56).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text($r('app.string.imagegen_gallery_empty_title')).fontSize(T.Headline).lineHeight(T.BodyLineHeight+'fp').fontWeight(600)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).margin({top:16})
      Button({type:ButtonType.Normal}){
        Text($r('app.string.image_gen_settings_title')).fontSize(T.Callout).lineHeight(T.CalloutLineHeight+'fp')
          .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
      }.id('image-gallery-settings').constraintSize({minWidth:48,minHeight:44}).borderRadius(22)
        .padding({left:16,right:16,top:8,bottom:8}).margin({top:20})
        .responseRegion([{x:0,y:0,width:'100%',height:'100%'},{x:0,y:-2,width:'100%',height:48}])
        .backgroundColor($r('app.color.pang_control_fill')).enabled(!!this.controller?.ports.images&&!this.data.busy)
        .onClick(()=>this.openGenerationSettings())
    }.width('100%').padding({left:24,right:24,top:32,bottom:32})
  }
  @Builder private galleryViewer(){
    if(this.visible[this.page]){
      ChatImageViewer({onSaveFailed:()=>this.controller?.log('storage','image.gallery.save'),
      source:this.visible[this.page].uri,label:this.visible[this.page].prompt,count:this.visible.length,index:this.page,
        onPage:(index:number)=>{this.page=index;},onDismiss:()=>{this.viewing=false;},
        onShare:()=>{void this.shareEntry(this.visible[this.page]);},onExport:()=>{void this.exportEntry(this.visible[this.page]);}})
    }
  }
  @Builder private thumbnail(index:number){
    Column(){
      if(this.visible[index]){
        Image(this.visible[index].uri).width('100%').aspectRatio(1).objectFit(ImageFit.Cover)
          .sourceSize({width:480,height:480}).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
          .id('gallery-tile-'+String(index)).accessibilityText(this.visible[index].prompt.slice(0,60))
          .gesture(GestureGroup(GestureMode.Exclusive,
            LongPressGesture().onActionEnd(()=>this.stageDeletion(this.visible[index])),
            TapGesture().onAction(()=>{this.page=index;this.viewing=true;})))
      }
    }.layoutWeight(1)
  }
  @Builder private gallery(){
    if(!this.visible.length){this.emptyGallery()}
    else{
      Text(this.header()).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp').width('100%')
        .fontColor($r('app.color.pang_text_secondary')).padding({left:32,right:32,top:8,bottom:8}).id('image-gallery-header')
      ForEach(this.visible.filter((_item:ImageEntry,index:number)=>index%3===0),(item:ImageEntry,row:number)=>{
        Row({space:8}){
          this.thumbnail(row*3)
          this.thumbnail(row*3+1)
          this.thumbnail(row*3+2)
        }.width('100%').padding({left:16,right:16,top:4,bottom:4})
      },(item:ImageEntry,row:number)=>String(row)+':'+this.visible.slice(row*3,row*3+3).map((v:ImageEntry)=>v.id).join(','))
    }
  }
  @Builder private undo(){
    Column({space:6}){
      ForEach(this.data.pendingDeletion||[],(id:string)=>{
        Row({space:12}){
          Text($r('app.string.imagegen_gallery_deleted')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
          EtaTextButton({text:$r('app.string.eta_undo'),controlId:'gallery-undo-'+id,
            onAction:()=>{this.controller?.ports.images?.undoRemoval(id);}})
        }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised')).padding({left:16,right:8,top:4,bottom:4})
      },(id:string)=>id)
    }.width('100%').constraintSize({maxWidth:420}).padding(16)
  }
  @Builder private body(){
    if(!this.data.loaded){
      Text(this.data.error?this.failure(this.data.error):$r('app.string.imagegen_loading')).fontSize(T.Subhead)
        .fontColor($r('app.color.pang_text_secondary')).padding(P.Xxl).width('100%')
      if(this.data.error){
        EtaTextButton({controlId:'image-studio-retry',text:$r('app.string.action_retry'),
          onAction:()=>{void this.controller?.ports.images?.load();}})
      }
    }else if(this.name==='ImageGenGallery'){
      if(this.error||this.hint||this.data.error){this.notice()}
      this.gallery()
    }else{
      this.settings()
    }
  }
  build(){
    Stack({alignContent:Alignment.Bottom}){
      MiuixScaffoldPage({title:this.name==='ImageGenGallery'?$r('app.string.image_gen_gallery_title'):$r('app.string.image_gen_settings_title'),
        chevronBack:true,capLargeHeading:true,tightTitle:true,tightTitleTop:2,tightTitleBottom:4,pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),actions:()=>{this.actions();},content:()=>{this.body();}})
      if(this.data.loaded&&this.name!=='ImageGenGallery'&&!this.noticeInView&&(this.error||this.data.error||this.hint)){
        Column(){this.notice()}.width('100%').padding({bottom:P.Lg}).hitTestBehavior(HitTestMode.None)
      }
      if(this.name==='ImageGenGallery'&&this.data.pendingDeletion?.length){this.undo()}
      if(this.zoom){Image(this.zoom).width('100%').height('100%').backgroundColor(Color.Black).objectFit(ImageFit.Contain)
        .accessibilityText($r('app.string.port_image_close')).onClick(()=>{this.zoom='';})}
    }.width('100%').height('100%').onAreaChange(()=>this.refreshTypography())
      .bindSheet($$this.viewing,this.galleryViewer,{height:SheetSize.LARGE,showClose:false,backgroundColor:Color.Black})
  }
}
