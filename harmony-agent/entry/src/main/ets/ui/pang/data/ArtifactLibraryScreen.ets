// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/library/LibraryScreen.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Only committed app-local artifact metadata, never webpage execution.
import { FoundationController } from '../../../core/foundation/controller';
import { galleryType } from '../../../core/pang/data/galleryType';
import { scanLibraryCatalog,currentLibraryAsset,selectedLibraryVersion } from '../../../core/pang/data/libraryCatalog';
import { ImageEntry } from '../../../core/pang/media/imageGen';
import { TypedText } from '../../../core/eta/typedText';
import { ChatImageViewer } from '../media/ChatImageViewer';
import { LengthMetrics } from '@kit.ArkUI';
import { ConversationDocument } from '../../../core/conversations';
import { ChartPreview49 } from './ChartPreview49';
import { LocalChart, ArtifactKind, CatalogResult, CatalogEntry, LocalPreview } from '../../../core/eta/presentation/localArtifactCatalog';
import { localGallerySourceId } from '../../../core/eta/presentation/localGalleryView';
import { GalleryConversationDate, GalleryDisplayFilter, GalleryDisplayLayout, GalleryDisplayDay, GalleryDisplayRow, galleryConversationDates, galleryDisplayLayout, galleryDisplayDayKey, galleryDisplayRowKey } from '../../../core/pang/data/galleryDisplayLayout';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../../core/eta/pangTokens';
import { localChartView, PreviewChartView } from '../../../core/eta/presentation/localArtifactPreview';
import { PangLocalArtifactPreview } from '../../harmony/PangLocalArtifactPreview';
import { PangStaticGraphicPreview } from './PangStaticGraphicPreview';
import { StaticGraphicView,staticGraphicView } from '../../../core/pang/data/staticGraphic';
import { GalleryFullAccess, galleryPreviewBack } from '../../../core/pang/data/galleryFullOwner';
import { currentGallerySample, gallerySampleMatches } from '../../../core/pang/data/gallerySamplePreview';
import { SelectedCsvArtifact } from '../../../core/pang/data/selectedCsvArtifact';
import { SelectedCsvArtifactViewer } from './SelectedCsvArtifactViewer';
import { MiuixBackButton } from '../../eta/components/MiuixBackButton';
import { LibraryTile } from './LibraryTile';
import { i18n } from '@kit.LocalizationKit';

@Component
export struct ArtifactLibraryScreen {
  controller:FoundationController|undefined=undefined;
  @State private galleryScale:number=1;
  @StorageProp('darkTheme') private dark:boolean=false;
  cardLabel:(entry:CatalogEntry)=>string = (entry:CatalogEntry)=>entry.title;
  loadTile:((entry:CatalogEntry)=>LocalPreview|null)|undefined=undefined;
  private inset():number{return this.galleryScale>1&&this.widthVp<268?13:S.Lg;}
  private readScale():void{
    const ui=this.getUIContext();
    const current=ui.px2vp(ui.fp2px(100))/100;
    if(Number.isFinite(current)&&current>0&&current!==this.galleryScale)this.galleryScale=current;
  }
  @State private scanning:boolean=true;
  @State private scanFailed:boolean=false;
  @State private versionId:string='';
  @State private imageSource:string='';
  @State private detail:CatalogEntry|null=null;
  @State private detailVisible:boolean=false;
  private queryEdit:TypedText=new TypedText();
  private scanEpoch:number=0;
  private latestRevision:number=-1;
  private scanTimer:number=-1;
  private receiptTimer:number=-1;
  private releaseImages:(()=>void)|undefined=undefined;
  @State private refreshed:boolean=false;
  @State private names:string[]=[];
  private grid:Scroller=new Scroller();
  private toolImages=(owner:string,turn:string):ImageEntry[]=>this.controller?.ports.images?.chatImages(owner,turn)||[];
  // Root must supply its already-loaded ConversationRepository.snapshot and existing local select action.
  readSnapshot: () => ConversationDocument | null = () => null;
  onOpenSource: (id: string) => Promise<boolean> = async (_id: string) => false;
  onBack: () => void = () => {};
  attachFullOwner: (back:()=>boolean,sync:()=>void)=>GalleryFullAccess|null = (_back:()=>boolean,_sync:()=>void)=>null;
  @State private catalog: CatalogResult = { entries: [], complete: true };
  @State private displayDates:GalleryConversationDate[]=[];
  @State private widthVp:number=0;
  @State private query: string = '';
  @State private kind: GalleryDisplayFilter = null;
  @State private pages: number = 1;
  @State private available: boolean = false;
  @State private opening: boolean = false;
  @State private failed: boolean = false;
  @State private previewId: string = '';
  @State private previewKind: string = '';
  @State private detailChart:LocalChart|null=null;
  @State private plotting:boolean=false;
  @State private previewChart: PreviewChartView = {kind:'',marks:[],omitted:0,bar:false};
  @State private previewRows: string[][] = [];
  @State private previewGraphic: StaticGraphicView|null=null;
  @State private fullAllowed:boolean=false;
  @State private fullArtifact:SelectedCsvArtifact|null=null;
  private fullEntry:CatalogEntry|null=null;
  private sampleEntry:CatalogEntry|null=null;
  private retainedSample:LocalPreview|null=null;
  private fullAccess:GalleryFullAccess|null=null;
  private generation: number = 0;

  private closeFull():void{this.fullArtifact=null;this.fullEntry=null;}
  private syncFullOwner():void{
    this.fullAllowed=this.fullAccess?.allowed()===true;
    const revision=this.controller?.ports.chats.contentRevision;
    if(this.latestRevision>=0&&revision!==undefined&&revision!==this.latestRevision){
      this.latestRevision=revision;this.rescan();
    }
    if(this.detail&&this.detailVisible&&!this.exactSource(selectedLibraryVersion(this.detail,this.versionId))){
      this.refresh();this.failed=true;return;
    }
    if(!this.fullArtifact||!this.fullEntry){
      if(this.sampleEntry&&this.retainedSample&&!gallerySampleMatches(this.snapshotOrNull(),this.sampleEntry,this.retainedSample)){
        this.refresh();
      }
      return;
    }
    const fresh=this.fullAccess?.read(this.fullEntry)??null;
    if(!fresh||fresh.id!==this.fullArtifact.id||fresh.body!==this.fullArtifact.body||fresh.title!==this.fullArtifact.title||fresh.format!==this.fullArtifact.format)this.closePreview();
  }
  private localBack():boolean{
    if(this.detailVisible){this.detailVisible=false;return true;}
    const action=galleryPreviewBack(this.fullArtifact!==null,this.previewId!=='');
    if(action==='full'){this.closeFull();return true;}
    if(action==='sample'){this.closePreview();return true;}
    return false;
  }
  private showFull(entry:CatalogEntry):void{
    if(this.opening||this.previewId!==entry.id||this.previewKind!=='table'||this.fullAccess?.allowed()!==true)return;
    this.closeFull();const artifact=this.fullAccess?.read(entry)??null;
    if(!artifact){this.refresh();this.failed=true;return;}
    this.fullEntry=entry;this.fullArtifact=artifact;
  }

  private closePreview(): void {
    this.closeFull();
    this.sampleEntry=null;this.retainedSample=null;
    this.detailChart=null;this.plotting=false;
    this.previewId=''; this.previewKind=''; this.previewRows=[];this.previewGraphic=null;
    this.previewChart={kind:'',marks:[],omitted:0,bar:false};
  }
  private showPreview(entry: CatalogEntry): void {
    this.closePreview(); this.failed=false;
    const result=this.sampleOrNull(entry);
    if (result?.kind==='chart') {
      this.detailChart=result.chart;this.plotting=false;this.previewChart=localChartView(result.chart); this.previewKind='chart';
    } else if (result?.kind==='table') {
      this.previewRows=result.rows; this.previewKind='table';
    } else if(result?.kind==='graphic'){
      const view=staticGraphicView(result.graphic);
      if(!view){this.refresh();this.failed=true;return;}
      this.previewGraphic=view;this.previewKind='graphic';
    } else { this.failed=true; this.refresh(); return; }
    this.sampleEntry=entry;this.retainedSample=result;
    this.previewId=entry.id;
  }

  initialQuery:string='';
  initialEntry:string='';
  private pendingFocus:string='';
  aboutToAppear():void{
    this.readScale();
    this.generation++;this.opening=false;
    this.fullAccess=this.attachFullOwner(()=>this.localBack(),()=>this.syncFullOwner());
    this.syncFullOwner();
    let initial=true;
    this.releaseImages=this.controller?.ports.images?.observe(()=>{if(!initial)this.rescan();});
    initial=false;
    this.pendingFocus=this.initialEntry;
    if(this.pendingFocus)this.query=this.initialQuery;
    this.refresh();
  }
  aboutToDisappear():void{
    this.generation++;this.scanEpoch++;this.latestRevision=-1;
    clearTimeout(this.scanTimer);clearTimeout(this.receiptTimer);
    this.releaseImages?.();this.releaseImages=undefined;
    this.imageSource='';this.detail=null;this.detailVisible=false;
    this.fullAccess?.release();this.fullAccess=null;this.fullAllowed=false;
    this.catalog={entries:[],complete:true};this.displayDates=[];this.names=[];this.widthVp=0;this.query='';
    this.closePreview();
  }
  private rescan():void{
    this.scanEpoch++;
    clearTimeout(this.scanTimer);
    this.scanTimer=setTimeout(()=>{void this.scan(++this.scanEpoch);},400);
  }
  private refresh(manual:boolean=false):void{
    clearTimeout(this.scanTimer);clearTimeout(this.receiptTimer);
    this.closePreview();this.detailVisible=false;this.versionId='';this.pages=1;
    this.refreshed=false;this.scanning=true;this.scanFailed=false;
    this.latestRevision=this.controller?.ports.chats.contentRevision??-1;
    void this.scan(++this.scanEpoch,manual);
  }
  private async scan(epoch:number,manual:boolean=false):Promise<void>{
    const current=():boolean=>this.scanEpoch===epoch;
    try{
      const pending=this.controller?.ports.chats.prepareSnapshot();
      if(pending)await pending;
      if(!current())return;
      const document=this.readSnapshot();
      this.available=document!==null;
      const next:CatalogResult|null=document?await scanLibraryCatalog(document,current,this.toolImages):null;
      if(!current())return;
      let names:string[]=[];
      if(next?.entries.some(entry=>entry.reference.kind==='file')&&this.controller?.ports.workspace){
        try{names=(await this.controller.ports.workspace.list()).map(item=>item.name);}catch(_){names=[];}
      }
      if(!current())return;
      this.names=names;
      if(next)this.catalog=next;
      else this.catalog={entries:[],complete:true};
      this.displayDates=galleryConversationDates(document);
      if(this.detail&&this.detailVisible&&!this.exactSource(selectedLibraryVersion(this.detail,this.versionId))){
        this.detailVisible=false;this.failed=true;
      }
      if(next&&this.pendingFocus){
        const target=this.pendingFocus;
        this.pendingFocus='';
        const hit=next.entries.find(entry=>entry.id===target||entry.versions?.some(item=>item.id===target));
        if(hit)this.showDetail(hit,target);else this.failed=true;
      }
      if(manual&&next){
        this.refreshed=true;
        this.receiptTimer=setTimeout(()=>{this.refreshed=false;},2800);
      }
    }catch(_){
      if(!current())return;
      this.scanFailed=true;this.catalog={entries:[],complete:true};this.displayDates=[];
    }finally{
      if(current())this.scanning=false;
    }
  }
  private image(entry:CatalogEntry):string{
    const found=this.controller?.ports.images?.chatImage(entry.reference.conversationId,entry.asset||'');
    return found?.turn===entry.reference.turnId?found.uri:'';
  }
  private showImage(entry:CatalogEntry):void{
    const asset=currentLibraryAsset(this.snapshotOrNull(),entry,this.toolImages);
    const uri=asset?this.image(asset):'';
    if(!uri){this.refresh();this.failed=true;return;}
    this.detail=entry;this.imageSource=uri;this.detailVisible=true;
  }
  @Builder private imageViewer(){
    ChatImageViewer({onSaveFailed:()=>this.controller?.log('storage','image.gallery.save'),
      source:this.imageSource,label:this.getUIContext().getHostContext()?.resourceManager
      .getStringSync($r('app.string.library39_image').id)||'',onDismiss:()=>{this.detailVisible=false;}})
  }
  private sampleOrNull(entry:CatalogEntry):LocalPreview|null{
    try{return currentGallerySample(this.readSnapshot(),entry);}catch(_){return null;}
  }
  private snapshotOrNull():ConversationDocument|null{
    try{return this.readSnapshot();}catch(_){return null;}
  }
  private exactSource(entry:CatalogEntry):string|null{
    const latest=this.snapshotOrNull();
    if(entry.asset)return currentLibraryAsset(latest,entry,this.toolImages)?.reference.conversationId||null;
    return latest?localGallerySourceId(latest, entry):null;
  }
  private showDetail(entry:CatalogEntry,version:string=''):void{
    const current=selectedLibraryVersion(entry,version);
    if(current.reference.kind==='image'){this.showImage(current);return;}
    if(!this.exactSource(current)){this.refresh();this.failed=true;return;}
    this.versionId=current.id;this.detail=entry;this.detailVisible=true;
    this.detailPreview(current);
  }
  private detailPreview(entry:CatalogEntry):void{
    this.closePreview();
    if(entry.reference.kind==='chart'||entry.reference.kind==='table'||entry.graphicPreview)this.showPreview(entry);
  }
  @Builder private detailBody(entry:CatalogEntry){
    Scroll(){
      Column({space:12}){
        Row(){
          Text(this.cardLabel(entry)||this.category(entry.reference.kind)).layoutWeight(1)
            .fontSize(galleryType(T.Headline,this.galleryScale)).fontColor($r('app.color.pang_text_primary'))
          Button({type:ButtonType.Circle}){
            Image($r('app.media.ic_rounded_close')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
          }.width(44).height(44).backgroundColor(Color.Transparent).accessibilityText($r('app.string.action_close'))
            .id('library-detail-close').onClick(()=>{this.detailVisible=false;})
        }.width('100%')
        if(entry.versions?.length){this.versions(entry)}
        if(this.previewKind==='graphic'&&this.previewGraphic){
          PangStaticGraphicPreview({view:this.previewGraphic})
        }else if(this.previewKind==='chart'||this.previewKind==='table'){
          PangLocalArtifactPreview({kind:this.previewKind,chart:this.previewChart,table:this.previewRows})
        }else{
          Text(this.category(entry.reference.kind)).fontSize(galleryType(T.Callout,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
        }
        Button($r('app.string.library39_original')).width('100%').constraintSize({minHeight:S.MinTouchTarget})
          .enabled(!this.opening).id('library-detail-source').onClick(()=>{
            const selected=selectedLibraryVersion(entry,this.versionId);
            this.detailVisible=false;void this.open(selected);
          })
      }.width('100%').padding(16).id('library-detail')
    }.width('100%').constraintSize({maxHeight:'100%'})
  }
  @Builder private panel(){
    if(this.imageSource){this.imageViewer()}
    else if(this.detail){this.detailBody(this.detail)}
  }
  private version(entry:CatalogEntry):number{
    const versions=entry.versions||[];
    const index=versions.findIndex(row=>row.id===this.versionId);
    return index<0?versions.length-1:index;
  }
  private select(entry:CatalogEntry,change:number):void{
    const target=entry.versions?.[this.version(entry)+change];
    if(!target)return;
    if(!this.exactSource(target)){this.refresh();this.failed=true;return;}
    this.versionId=target.id;
    this.detailPreview(target);
  }
  @Builder private versions(entry:CatalogEntry){
    Row(){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_chevron_left')).width(18).height(18).fillColor($r('app.color.pang_text_primary'))
      }.width(44).height(44).backgroundColor(Color.Transparent).enabled(this.version(entry)>0).id('library-version-previous')
        .accessibilityText($r('app.string.longimage39_previous')).onClick(()=>this.select(entry,-1))
      Text($r('app.string.artifact_version',this.version(entry)+1)).layoutWeight(1).textAlign(TextAlign.Center)
        .fontSize(galleryType(T.Caption,this.galleryScale)).fontColor($r('app.color.pang_text_secondary')).id('library-version')
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_chevron_right')).width(18).height(18).fillColor($r('app.color.pang_text_primary'))
      }.width(44).height(44).backgroundColor(Color.Transparent).enabled(this.version(entry)<(entry.versions?.length||0)-1)
        .accessibilityText($r('app.string.longimage39_next')).id('library-version-next').onClick(()=>this.select(entry,1))
    }.width('100%')
  }
  private view(): GalleryDisplayLayout { return galleryDisplayLayout(this.catalog,this.displayDates,this.query,this.kind,this.pages,this.widthVp,this.detailVisible?'':this.previewId); }
  private async open(entry: CatalogEntry): Promise<void> {
    if (this.opening) return;
    this.failed = false;
    const id=this.exactSource(entry);
    if (id === null) { this.refresh(); this.failed = true; return; }
    const generation = this.generation;
    this.opening = true;
    try {
      const selected = await this.onOpenSource(id);
      if (generation === this.generation && !selected) this.failed = true;
    } catch (_) {
      if (generation === this.generation) this.failed = true;
    } finally {
      if (generation === this.generation) this.opening = false;
    }
  }
  private category(kind: ArtifactKind): Resource {
    switch (kind) {
      case 'image':return $r('app.string.library39_image');
      case 'file':return $r('app.string.library39_file');
      case 'page': return $r('app.string.pang_gallery_page');
      case 'graphic': return $r('app.string.pang_gallery_graphic');
      case 'chart': return $r('app.string.pang_gallery_chart');
      default: return $r('app.string.pang_gallery_table');
    }
  }
  private dateLabel(time:number):ResourceStr{
    try{return new Intl.DateTimeFormat(i18n.System.getSystemLocaleInstance().toString(),
      {year:'numeric',month:'short',day:'numeric'}).format(new Date(time));}
    catch(_){return $r('app.string.gallery_date_label',new Date(time).getFullYear().toString(),(new Date(time).getMonth()+1).toString(),new Date(time).getDate().toString());}
  }
  private thumbnail(entry:CatalogEntry):LocalPreview|null{
    if(entry.reference.kind!=='chart'&&entry.reference.kind!=='table')return null;
    const source=this.controller?.ports.chats.get(entry.reference.conversationId);
    if(!source)return this.loadTile?this.loadTile(entry):this.sampleOrNull(entry);
    const latest:ConversationDocument={version:1,selectedId:source.id,conversations:[source]};
    return currentGallerySample(latest,entry);
  }
  @Builder private filter(label: Resource, value: GalleryDisplayFilter) {
    Button({ type: ButtonType.Normal }) {
      Text(label).fontSize(galleryType(T.Callout,this.galleryScale)).fontColor(this.kind === value ? $r('app.color.pang_on_primary_button') : $r('app.color.pang_text_primary'))
    }.id('pang-gallery-filter-'+(value??'all')).accessibilitySelected(this.kind===value).accessibilityText(label).constraintSize({minHeight:44,minWidth:44})
      .padding({left:S.Md,right:S.Md,top:S.Sm,bottom:S.Sm})
      .borderRadius(R.Sm).backgroundColor(this.kind===value?$r('app.color.pang_primary_button'):Color.Transparent)
      .onClick(() => { this.closePreview(); this.kind=value;this.pages=1;this.grid.scrollEdge(Edge.Top); })
  }
  @Builder private item(entry:CatalogEntry,group:CatalogEntry) {
    Column({space:4}){
      Column({space:this.galleryScale>1?4:5}){
        if(this.kind===null||entry.reference.kind==='image'){
          LibraryTile({galleryScale:this.galleryScale,kind:entry.reference.kind,photo:entry.reference.kind==='image'?this.image(entry):'',
            filePresent:this.names.includes(entry.asset||''),load:()=>this.thumbnail(entry)})
        }else{
          Text(this.category(entry.reference.kind)).fontSize(galleryType(T.Footnote,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
            .width('100%').textAlign(TextAlign.Center).height(64).borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
        }
        Column({space:4}){
          Text(this.cardLabel(entry)||this.category(entry.reference.kind)).fontSize(galleryType(T.RowTitle,this.galleryScale)).lineHeight(galleryType(T.RowTitleLineHeight+1,this.galleryScale))
            .fontColor($r('app.color.pang_text_primary')).width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
          if(group.versions?.length){
            Text($r('app.string.artifact_version',group.versions?.length||1)).fontSize(galleryType(T.Caption,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
          }
        }.width('100%').alignItems(HorizontalAlign.Start).padding({left:4,right:4,bottom:this.galleryScale>1?2:6})
      }.width('100%').enabled(!this.opening).accessibilityRole(AccessibilityRoleType.BUTTON)
        .id('library-entry-'+group.id).onClick(()=>this.showDetail(group))
      if(this.kind!==null){
      Button($r('app.string.pang_gallery_open')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
        .backgroundColor(Color.Transparent).width('100%').constraintSize({minHeight:S.MinTouchTarget})
        .enabled(!this.opening).onClick(()=>{void this.open(entry);})
      if (entry.reference.kind==='chart' || entry.reference.kind==='table' || entry.graphicPreview===true) {
        Row({space:S.Sm}){
        Button(this.previewId===entry.id?$r('app.string.pang_artifact_close_preview'):$r('app.string.pang_artifact_preview'))
          .id('pang-artifact-preview-'+entry.id).accessibilityDescription(entry.title)
          .constraintSize({minHeight:S.MinTouchTarget}).layoutWeight(1)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
          .enabled(!this.opening).onClick(() => {
            if (this.previewId===entry.id) this.closePreview(); else this.showPreview(entry);
          })
          if(this.previewId===entry.id&&this.detailChart?.kind!==undefined&&this.detailChart?.kind!=='number'&&!this.plotting){
            Button($r('app.string.artifact_view_chart')).id('gallery-chart-open')
              .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_text_primary'))
              .backgroundColor($r('app.color.pang_surface_raised')).onClick(()=>{this.plotting=true;})
          }
          if(this.previewId===entry.id&&this.previewKind==='table'&&this.fullAllowed){
            Button($r('app.string.artifact_open')).id('pang-artifact-full-open-'+entry.id)
              .constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget}).fontColor($r('app.color.pang_text_primary'))
              .backgroundColor($r('app.color.pang_surface_raised')).enabled(!this.opening).onClick(()=>this.showFull(entry))
          }
        }.width('100%')
        if (!this.detailVisible&&this.previewId===entry.id) {
          if(this.previewKind==='graphic'&&this.previewGraphic){PangStaticGraphicPreview({view:this.previewGraphic})}
          else if(this.detailChart&&this.plotting){
            ChartPreview49({chart:this.detailChart,tag:'gallery-chart'})
          }else{PangLocalArtifactPreview({kind:this.previewKind,chart:this.previewChart,table:this.previewRows})}
        }
      }
      }
    }.width('100%')
  }

  private hasGraphicPreview():boolean{
    return this.view().days.some(day=>day.rows.some(row=>row.entries.some(item=>item.graphicPreview===true)));
  }
  @Builder private displayRows(){
    if(this.view().total===0&&this.view().complete){
      if(this.kind===null&&!this.query.trim()){
        Text($r('app.string.library39_empty')).fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_text_secondary')).id('library-empty-hint')
      }
      Text(this.kind===null&&!this.query.trim()?$r('app.string.pang_gallery_empty'):$r('app.string.library39_no_matches'))
        .fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
    }
    ForEach(this.view().days,(day:GalleryDisplayDay)=>{
      Column({space:S.Md}){
        if(day.time!==null){Text(this.dateLabel(day.time)).id('pang-gallery-date-'+day.key)
          .fontSize(galleryType(T.Footnote,this.galleryScale)).lineHeight(galleryType(T.FootnoteLineHeight,this.galleryScale)).fontColor($r('app.color.pang_text_secondary')).width('100%').margin({top:this.galleryScale>1?9:13})}
        ForEach(day.rows,(row:GalleryDisplayRow)=>{
          Row({space:S.Md}){
            ForEach(row.entries,(entry:CatalogEntry)=>{
              Column(){
                this.item(selectedLibraryVersion(entry,''),entry)
              }.layoutWeight(1).id('pang-gallery-grid-card-'+entry.id)
            },(entry:CatalogEntry)=>entry.id)
            if(!row.selected&&row.entries.length<row.columns){Blank().layoutWeight(1)}
            if(!row.selected&&row.entries.length+1<row.columns){Blank().layoutWeight(1)}
          }.width('100%').alignItems(VerticalAlign.Top)
        },(row:GalleryDisplayRow)=>galleryDisplayRowKey(row))
      }.width('100%').alignItems(HorizontalAlign.Start)
    },(day:GalleryDisplayDay)=>String(this.kind)+galleryDisplayDayKey(day))
    if(this.view().more){
      Button($r('app.string.pang_gallery_more')).fontSize(galleryType(T.Callout,this.galleryScale)).constraintSize({minHeight:S.MinTouchTarget})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
        .onClick(()=>{this.pages++;})
    }
  }

  @Builder private content(){
    Column({space:this.galleryScale>1?6:8}){
      Row(){
        MiuixBackButton({chevron:true,onAction:()=>{if(!this.localBack())this.onBack();}})
        Text($r('app.string.pang_gallery_title')).fontSize(galleryType(T.Headline,this.galleryScale)).fontWeight(FontWeight.Medium).padding({top:3})
          .fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        if(this.refreshed){
          Text($r('app.string.a11y_probe_refreshed')).fontSize(galleryType(T.Footnote,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
            .id('library-refreshed')
        }
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_refresh')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))
        }.width(44).height(44).backgroundColor(Color.Transparent).accessibilityText($r('app.string.pang_gallery_refresh'))
          .enabled(!this.opening&&!this.scanning).id('library-refresh').onClick(()=>{this.failed=false;this.refresh(true);})
      }.width('100%').height(this.galleryScale>1?44:48)
      if(this.scanFailed){
        Text($r('app.string.library39_failed')).fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_danger')).id('library-scan-failed')
      }else if(!this.available){
        Text($r('app.string.pang_gallery_unavailable')).fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_text_primary'))
      }else{
        // Keep the search hint stable while a scan fills or empties the list.
        // The field label below mirrors LibraryScreen's library39_search.
        TextInput({placeholder:$r('app.string.pang_gallery_search'),
          text:this.queryEdit.show(this.query)})
          .accessibilityText($r('app.string.library39_search')).fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_text_primary'))
          .id('library-search').placeholderFont({size:galleryType(T.Body,this.galleryScale)})
          .backgroundColor(this.dark?$r('app.color.pang_surface_raised'):$r('app.color.pang_surface_sunken')).height(this.galleryScale>1?59:57).borderRadius(R.Md).padding({left:16,right:16})
          .onChange((value:string)=>{this.closePreview();this.query=this.queryEdit.typed(value);this.pages=1;this.grid.scrollEdge(Edge.Top);})
        Flex({wrap:FlexWrap.Wrap,space:{ main:LengthMetrics.vp(4), cross:LengthMetrics.vp(4) }}) {
          this.filter($r('app.string.library39_all'),null)
          this.filter($r('app.string.library39_web'),'web')
          this.filter($r('app.string.library39_chart'),'chart')
          this.filter($r('app.string.library39_table'),'table')
          this.filter($r('app.string.library39_image'),'image')
          this.filter($r('app.string.library39_file'),'file')
        }.width('100%')
        Scroll(this.grid){
          Column({space:12}){
        if (!this.catalog.complete) {
          Text($r('app.string.pang_gallery_partial')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
        }
        if (this.failed) {
          Text($r('app.string.pang_gallery_missing')).fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_danger'))
        }
        if(this.scanning&&!this.catalog.entries.length){
          Row({space:8}){
            LoadingProgress().width(20).height(20).color($r('app.color.pang_accent'))
            Text($r('app.string.library39_scanning')).fontSize(galleryType(T.Body,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
          }.width('100%').justifyContent(FlexAlign.Center).id('library-scanning')
        }else{
          if(this.kind==='web'&&this.hasGraphicPreview()){
            Text($r('app.string.pang_gallery_static_scope')).fontSize(T.Subhead)
              .fontColor($r('app.color.pang_text_secondary')).width('100%')
          }
          this.displayRows()
          if(!this.catalog.entries.length&&!this.query&&!this.kind){
            Text($r('app.string.pang_gallery_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
          }
        }
          }.width('100%').alignItems(HorizontalAlign.Start).padding({bottom:24})
        }.width('100%').layoutWeight(1).align(Alignment.Top).scrollBar(BarState.Auto)
      }
    }.width('100%').height('100%').alignItems(HorizontalAlign.Start).padding({left:this.inset(),right:this.inset()}).backgroundColor($r('app.color.pang_canvas'))
      .onAreaChange((_old,area)=>{this.readScale();const measured=Number(area.width),width=Number.isFinite(measured)?Math.max(0,measured-2*S.Lg):0;if(this.widthVp!==width)this.widthVp=width;})
  }
  build() {
    if(this.fullArtifact!==null){SelectedCsvArtifactViewer({artifact:this.fullArtifact,onClose:()=>this.closeFull()})}
    else{Column(){this.content()}.width('100%').height('100%')
      .bindSheet($$this.detailVisible,this.panel,{height:this.imageSource?SheetSize.LARGE:SheetSize.FIT_CONTENT,
        showClose:false,dragBar:false,onDisappear:()=>{this.detail=null;this.imageSource='';this.closePreview();}})}
  }
}
