// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/library/LibraryScreen.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Only committed app-local artifact metadata, never webpage execution.
import { LengthMetrics } from '@kit.ArkUI';
import { ConversationDocument } from '../../../core/conversations';
import { ChartPreview49 } from './ChartPreview49';
import { LocalChart, ArtifactKind, CatalogResult, CatalogEntry, LocalPreview, localArtifactCatalog } from '../../../core/eta/presentation/localArtifactCatalog';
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
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct ArtifactLibraryScreen {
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
    if(!this.fullArtifact||!this.fullEntry){
      if(this.sampleEntry&&this.retainedSample&&!gallerySampleMatches(this.readSnapshot(),this.sampleEntry,this.retainedSample)){
        this.refresh();
      }
      return;
    }
    const fresh=this.fullAccess?.read(this.fullEntry)??null;
    if(!fresh||fresh.id!==this.fullArtifact.id||fresh.body!==this.fullArtifact.body||fresh.title!==this.fullArtifact.title||fresh.format!==this.fullArtifact.format)this.closePreview();
  }
  private localBack():boolean{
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
    const result=currentGallerySample(this.readSnapshot(),entry);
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
  aboutToAppear(): void { this.generation++; this.opening = false; this.fullAccess=this.attachFullOwner(()=>this.localBack(),()=>this.syncFullOwner());this.syncFullOwner();this.refresh();
    if(this.initialEntry){
      this.query=this.initialQuery;
      const hit=this.catalog.entries.find(entry=>entry.id===this.initialEntry);
      if(hit)this.showPreview(hit);else this.failed=true;
    }
  }
  aboutToDisappear(): void { this.generation++; this.fullAccess?.release();this.fullAccess=null;this.fullAllowed=false;this.catalog = { entries: [], complete: true };this.displayDates=[];this.widthVp=0; this.query = ''; this.closePreview(); }

  private refresh(): void {
    this.closePreview();
    const document = this.readSnapshot();
    this.available = document !== null;
    this.catalog = document ? localArtifactCatalog(document) : { entries: [], complete: true };
    this.displayDates=galleryConversationDates(document);
    this.pages = 1;
  }
  private view(): GalleryDisplayLayout { return galleryDisplayLayout(this.catalog,this.displayDates,this.query,this.kind,this.pages,this.widthVp,this.previewId); }
  private async open(entry: CatalogEntry): Promise<void> {
    if (this.opening) return;
    this.failed = false;
    const latest = this.readSnapshot();
    const id = latest ? localGallerySourceId(latest, entry) : null;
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
      case 'page': return $r('app.string.pang_gallery_page');
      case 'graphic': return $r('app.string.pang_gallery_graphic');
      case 'chart': return $r('app.string.pang_gallery_chart');
      default: return $r('app.string.pang_gallery_table');
    }
  }
  @Builder private filter(label: Resource, value: GalleryDisplayFilter) {
    Button({ type: ButtonType.Normal }) {
      Text(label).fontSize(T.Callout).fontColor(this.kind === value ? $r('app.color.pang_on_primary_button') : $r('app.color.pang_text_primary'))
    }.id('pang-gallery-filter-'+(value??'all')).accessibilitySelected(this.kind===value).accessibilityText(label).constraintSize({ minHeight: S.MinTouchTarget, minWidth: S.MinTouchTarget })
      .padding({left:S.Md,right:S.Md,top:S.Sm,bottom:S.Sm})
      .borderRadius(R.Md).backgroundColor(this.kind === value ? $r('app.color.pang_primary_button') : $r('app.color.pang_surface_raised'))
      .onClick(() => { this.closePreview(); this.kind = value; this.pages = 1; })
  }
  @Builder private item(entry: CatalogEntry) {
    Column({space:S.Sm}) {
    Button({ type: ButtonType.Normal }) {
      Column({space:S.Sm}) {
        Text(this.category(entry.reference.kind)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        if (entry.title.length > 0) {
          Text(entry.title).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        } else {
          Text($r('app.string.pang_gallery_untitled')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        }
        Text($r('app.string.pang_gallery_open')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      }.width('100%').alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({ minHeight:S.MinTouchTarget }).padding(S.Lg)
      .borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface')).enabled(!this.opening)
      .onClick(() => { void this.open(entry); })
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
        if (this.previewId===entry.id) {
          if(this.previewKind==='graphic'&&this.previewGraphic){PangStaticGraphicPreview({view:this.previewGraphic})}
          else if(this.detailChart&&this.plotting){
            ChartPreview49({chart:this.detailChart,tag:'gallery-chart'})
          }else{PangLocalArtifactPreview({kind:this.previewKind,chart:this.previewChart,table:this.previewRows})}
        }
      }
    }.width('100%')
  }

  @Builder private displayRows(){
    if(this.view().total===0&&this.view().complete){
      Text(this.kind===null&&!this.query.trim()?$r('app.string.pang_gallery_empty'):$r('app.string.library39_no_matches'))
        .fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
    }
    ForEach(this.view().days,(day:GalleryDisplayDay)=>{
      Column({space:S.Md}){
        if(day.time!==null){Text(new Date(day.time).toLocaleDateString()).id('pang-gallery-date-'+day.key)
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')}
        ForEach(day.rows,(row:GalleryDisplayRow)=>{
          Row({space:S.Md}){
            ForEach(row.entries,(entry:CatalogEntry)=>{
              Column(){this.item(entry)}.layoutWeight(1).id('pang-gallery-grid-card-'+entry.id)
            },(entry:CatalogEntry)=>entry.id)
            if(!row.selected&&row.entries.length<row.columns){Blank().layoutWeight(1)}
            if(!row.selected&&row.entries.length+1<row.columns){Blank().layoutWeight(1)}
          }.width('100%').alignItems(VerticalAlign.Top)
        },(row:GalleryDisplayRow)=>galleryDisplayRowKey(row))
      }.width('100%').alignItems(HorizontalAlign.Start)
    },(day:GalleryDisplayDay)=>galleryDisplayDayKey(day))
    if(this.view().more){
      Button($r('app.string.pang_gallery_more')).fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
        .onClick(()=>{this.pages++;})
    }
  }

  @Builder private content() {
    Column({space:S.Md}) {
      Text(this.catalog.entries.some(entry=>entry.graphicPreview===true)?$r('app.string.pang_gallery_static_scope'):$r('app.string.pang_gallery_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      if (!this.available) {
        Text($r('app.string.pang_gallery_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      } else {
        TextInput({placeholder:$r('app.string.pang_gallery_search'),text:this.query})
          .accessibilityText($r('app.string.pang_gallery_search'))
          .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface'))
          .constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Lg)
          .onChange((value:string) => { this.closePreview(); this.query=value; this.pages=1; })
        Flex({wrap:FlexWrap.Wrap,space:{ main:LengthMetrics.vp(S.Sm), cross:LengthMetrics.vp(S.Sm) }}) {
          this.filter($r('app.string.library39_all'),null)
          this.filter($r('app.string.library39_web'),'web')
          this.filter($r('app.string.library39_chart'),'chart')
          this.filter($r('app.string.library39_table'),'table')
          this.filter($r('app.string.library39_image'),'image')
          this.filter($r('app.string.library39_file'),'file')
        }.width('100%')
        if (!this.catalog.complete) {
          Text($r('app.string.pang_gallery_partial')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
        }
        if (this.failed) {
          Text($r('app.string.pang_gallery_missing')).fontSize(T.Body).fontColor($r('app.color.pang_danger'))
        }
        this.displayRows()
      }
      Button($r('app.string.pang_gallery_refresh')).fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
        .enabled(!this.opening).onClick(() => { this.failed=false; this.refresh(); })
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
      .onAreaChange((_old,area)=>{const measured=Number(area.width),width=Number.isFinite(measured)?Math.max(0,measured-2*S.Lg):0;if(this.widthVp!==width)this.widthVp=width;})
  }
  build() {
    if(this.fullArtifact!==null){SelectedCsvArtifactViewer({artifact:this.fullArtifact,onClose:()=>this.closeFull()})}
    else{MiuixScaffoldPage({title:$r('app.string.pang_gallery_title'),alignContentTop:true,onBack:()=>{if(!this.localBack())this.onBack();},content:():void => {this.content();}})}
  }
}
