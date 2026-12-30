// Ported from ui/components/TaskEvidenceContent.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {common} from '@kit.AbilityKit';
import {FoundationController} from '../../../core/foundation/controller';
import {Evidence,EvidenceItem,EvidenceSource,EvidenceDoc,emptyEvidence,evidenceItems,evidenceLink} from '../../../core/pang/tasks/taskEvidence';
import {PangTypography as T,PangSpacing as S,PangShapes as R} from '../../../core/eta/pangTokens';
import {openEtaLink} from '../../../platform/EtaTextActions';
import {MarkdownWebLinkDialog} from '../../eta/markdown/MarkdownWebLinkDialog';

@Component
export struct TaskEvidenceContent{
  controller?:FoundationController;
  @Prop turn:string='';
  @Prop success:boolean=false;
  @Prop headline:boolean=false;
  @Prop expanded:boolean=false;
  @State private row:Evidence=emptyEvidence();
  @State private items:EvidenceItem[]=[];
  @State private more:boolean=false;
  @State private busy:boolean=false;
  @State private issue:ResourceStr='';
  @State private loading:boolean=false;
  @State private loadFailed:boolean=false;
  @State private opening:boolean=false;
  private openRequest:number=0;
  @State private preview:boolean=false;
  @State private photo:string='';
  @State private unreadable:boolean=false;
  @State private doc:EvidenceDoc|undefined=undefined;
  @State private body:string='';
  @State private title:ResourceStr='';
  private owner:string='';
  private currentPhoto?:EvidenceItem;
  private revision:number=0;
  private dialog?:CustomDialogController;
  private unsubscribe?:()=>void;
  aboutToAppear():void{
    this.owner=this.controller?.ports.chats.selectedId||'';
    this.unsubscribe=this.controller?.ports.evidence?.observe(()=>{void this.load();});
  }
  aboutToDisappear():void{
    this.revision++;this.closeViewer();this.unsubscribe?.();this.dialog?.close();this.preview=false;this.owner='';
  }
  private valid():boolean{
    return !!this.owner&&this.owner===this.controller?.ports.chats.selectedId;
  }
  private async load():Promise<void>{
    const epoch=++this.revision;
    this.loading=true;
    try{
      const loaded=await this.controller?.ports.evidence?.list(this.owner,this.turn);
      if(!this.valid()||epoch!==this.revision)return;
      if(!loaded)throw Error('Unavailable');
      if(this.preview&&(this.row.photo!==loaded.photo||
        this.doc&&!loaded.documents.some(item=>item.copy===this.doc?.copy)))this.preview=false;
      this.row=loaded;this.items=evidenceItems(loaded);
      if(this.loadFailed)this.issue='';
      this.loadFailed=false;
    }catch(_){
      if(epoch===this.revision&&this.valid()){
        this.loadFailed=true;this.preview=false;
        this.issue=$r('app.string.task_evidence_unavailable');
      }
    }finally{if(epoch===this.revision)this.loading=false;}
  }
  private async add():Promise<void>{
    if(this.busy||this.loading||this.loadFailed||!this.valid())return;
    this.busy=true;this.issue='';
    try{await this.controller?.ports.evidence?.select(this.owner,this.turn,():boolean=>this.valid());}
    catch(_){if(this.valid())this.issue=$r('app.string.task_evidence_unavailable');}
    finally{this.busy=false;}
  }
  private closeViewer():void{
    ++this.openRequest;this.opening=false;
    this.body='';this.photo='';this.doc=undefined;
  }
  private async external(doc:EvidenceDoc):Promise<void>{
    const repo=this.controller?.ports.evidence;
    if(!repo||this.opening||this.loading||this.loadFailed||!this.valid())return;
    const request=++this.openRequest,revision=this.revision;
    this.opening=true;this.issue='';
    try{
      const result=await repo.open(this.row,doc);
      if(request!==this.openRequest||revision!==this.revision||!this.valid())return;
      if(result==='choose')this.issue=$r('app.string.task_evidence_select_named_original',doc.name);
      else if(result!=='opened')this.issue=$r('app.string.task_evidence_unavailable_named',doc.name);
    }catch(_){
      if(request===this.openRequest&&revision===this.revision&&this.valid()){
        this.issue=$r('app.string.task_evidence_unavailable_named',doc.name);
      }
    }finally{if(request===this.openRequest)this.opening=false;}
  }
  private label(item:EvidenceItem):ResourceStr{
    if(item.kind==='photo')return $r('app.string.task_evidence_screenshot');
    if(item.kind==='image')return $r('app.string.task_evidence_generated_image',item.index);
    if(item.kind==='link')return item.id.split('/')[2]||item.id;
    return item.document?.copy?item.id:$r('app.string.task_evidence_original',item.id);
  }
  private link(url:string):void{
    if(!this.valid()||!evidenceLink(url))return;
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    this.dialog=new CustomDialogController({customStyle:true,autoCancel:true,
      builder:MarkdownWebLinkDialog({destination:url,onCancel:():void=>{this.dialog?.close();},onConfirm:()=>{
        this.dialog?.close();
        if(this.valid()&&(this.row.opened===url||this.row.sources.some(item=>item.url===url))){
          void openEtaLink(context,url).catch(()=>{this.issue=$r('app.string.task_evidence_unavailable');});
        }
      }})
    });
    this.dialog.open();
  }
  private async show(item:EvidenceItem):Promise<void>{
    const repo=this.controller?.ports.evidence;
    if(!repo||this.busy||this.loading||this.loadFailed||!this.valid())return;
    this.issue='';this.unreadable=false;
    if(item.kind==='link'){this.link(item.id);return;}
    this.busy=true;
    const epoch=this.revision;
    this.title=this.label(item);this.body='';this.photo='';this.doc=undefined;this.currentPhoto=item;
    try{
      const doc=item.document;
      if(doc){
        if(!doc.copy){await this.external(doc);return;}
        this.body=await repo.text(this.row,doc);this.doc=doc;
      }else if(item.kind==='photo'){
        this.photo=await repo.photo(this.row);
      }else{
        const record=this.controller?.ports.images?.snapshot().gallery.find(entry=>
          entry.owner===this.owner&&entry.turn===this.turn&&entry.id===item.id);
        if(!record?.uri)throw Error('Image unavailable');
        this.photo=record.uri;
      }
      if(this.valid()&&epoch===this.revision)this.preview=true;
    }catch(_){
      if(item.document){
        this.issue=!this.success?$r('app.string.task_evidence_unavailable_named',item.id):
          this.headline?$r('app.string.completion_copy_unavailable',item.id):$r('app.string.completion_copy_unreadable',item.id);
      }else if(item.kind==='photo'){
        this.unreadable=true;this.preview=this.valid()&&epoch===this.revision;
      }else this.issue=$r('app.string.task_evidence_unavailable');
    }finally{this.busy=false;}
  }
  @Builder private viewer(){
    Scroll(){
      Column({space:S.Md}){
        if(this.doc){
          Text(this.body).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
            .copyOption(CopyOptions.LocalDevice).wordBreak(WordBreak.BREAK_ALL)
          Button($r('app.string.task_evidence_open_document')).id('task-open-externally')
            .constraintSize({minHeight:S.MinTouchTarget}).enabled(!this.opening&&!this.loading&&!this.loadFailed).onClick(()=>{if(this.doc)void this.external(this.doc);})
          if(this.issue){this.issueNote()}
        }else if(this.unreadable){
          this.note(this.currentPhoto?.kind==='image'?$r('app.string.task_evidence_unavailable'):$r('app.string.task_evidence_screenshot_unreadable'))
          Button($r('app.string.action_retry')).constraintSize({minHeight:S.MinTouchTarget})
            .onClick(()=>{if(this.currentPhoto)void this.show(this.currentPhoto);})
        }else if(this.photo){
          Image(this.photo).width('100%').height(420).objectFit(ImageFit.Contain).accessibilityText($r('app.string.task_evidence_screenshot'))
            .onError(()=>{this.unreadable=true;})
        }
      }.width('100%').padding(S.Lg)
    }.width('100%').constraintSize({maxHeight:620})
  }
  // The picker can report different errors on consecutive attempts without
  // closing this sheet. A positional Builder argument would keep the first.
  @Builder private issueNote(){
    Text(this.issue).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private note(label:ResourceStr){
    Text(label).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private attachment(item:EvidenceItem){
    Row({space:10}){
      Image(item.kind==='link'?$r('app.media.ic_rounded_open_in_new'):item.document?
        $r('app.media.pang_symbol_description'):$r('app.media.pang_symbol_image'))
        .width(S.Xl).height(S.Xl).fillColor($r('app.color.pang_text_secondary'))
      Text(this.label(item)).layoutWeight(1).maxLines(item.document?1:2).fontSize(T.Subhead)
        .fontColor($r('app.color.pang_text_primary')).textOverflow({overflow:TextOverflow.Ellipsis})
      Image($r('app.media.ic_rounded_chevron_right')).width(S.Lg).height(S.Lg).fillColor($r('app.color.pang_text_tertiary'))
    }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Md)
      .backgroundColor($r('app.color.pang_control_fill')).padding({top:S.Sm,bottom:S.Sm,left:S.Md,right:S.Md})
      .accessibilityGroup(true).enabled(!this.busy&&!this.loading&&!this.loadFailed).onClick(()=>{void this.show(item);})
  }
  build(){
    Column({space:S.Sm}){
      ForEach(this.more?this.items:this.items.slice(0,2),(item:EvidenceItem)=>{
        this.attachment(item)
      },(item:EvidenceItem)=>JSON.stringify(item))
      if(this.items.length>2){
        Button(this.more?$r('app.string.speech_collapse'):this.items.length===3?$r('app.string.completion_more_one'):
          $r('app.string.completion_more',this.items.length-2)).fontSize(T.Footnote)
          .fontColor($r('app.color.pang_text_secondary')).backgroundColor(Color.Transparent)
          .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{this.more=!this.more;})
      }
      if(this.expanded){
        if(!this.loading&&!this.items.length&&!this.row.sources.length&&!this.issue){this.note($r('app.string.task_card_no_evidence'))}
        if(this.controller?.ports.evidence&&!this.row.photo){
          Button($r('app.string.task_evidence_add_picture')).id('task-card-add-picture').fontSize(T.Footnote)
            .backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary'))
            .constraintSize({minHeight:S.MinTouchTarget}).enabled(!this.busy&&!this.loading&&!this.loadFailed).onClick(()=>{void this.add();})
        }
        ForEach(this.row.sources,(item:EvidenceSource)=>{
          Text(item.title||item.url).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
            .constraintSize({minHeight:S.MinTouchTarget}).width('100%').onClick(()=>this.link(item.url))
        },(item:EvidenceSource)=>item.url)
      }
      if(this.issue&&!this.preview){this.issueNote()}
      if(this.loadFailed){
        Button($r('app.string.action_retry')).id('task-evidence-retry').constraintSize({minHeight:S.MinTouchTarget})
          .enabled(!this.loading).onClick(()=>{void this.load();})
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
      .visibility(this.expanded||this.items.length>0||!!this.issue?Visibility.Visible:Visibility.None)
      .bindSheet($$this.preview,this.viewer,{height:SheetSize.FIT_CONTENT,title:{title:this.title},
        onDisappear:()=>{this.closeViewer();}})
  }
}
