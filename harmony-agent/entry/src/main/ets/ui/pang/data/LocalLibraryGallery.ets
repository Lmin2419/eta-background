// Android LibraryScreen @ bc970716, using the existing local catalog and native previews.
// This independent candidate is not registered as a new production route.
import { EtaTextButton } from '../../eta/components/EtaControls';
import { LengthMetrics } from '@kit.ArkUI';
import { ConversationDocument } from '../../../core/conversations';
import { CatalogEntry, CatalogResult, localArtifactCatalog, ArtifactKind } from '../../../core/eta/presentation/localArtifactCatalog';
import { LibraryFilter, LibraryDay, LibraryGallery, LocalLibrarySelection, projectLocalLibrary, resolveLibrarySelection, libraryColumns, libraryDayRenderKey, libraryRowRenderKey } from '../../../core/pang/data/localLibraryGallery';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../../core/eta/pangTokens';
import { localChartView } from '../../../core/eta/presentation/localArtifactPreview';
import { PangLocalArtifactPreview } from '../../harmony/PangLocalArtifactPreview';
import { MiuixBackButton } from '../../eta/components/MiuixBackButton';
import { SelectedCsvArtifactViewer } from './SelectedCsvArtifactViewer';
import { SelectedCsvArtifact } from '../../../core/pang/data/selectedCsvArtifact';
@Component
export struct LocalLibraryGallery {
  readSnapshot:()=>ConversationDocument|null=()=>null;
  onOpenSource:(conversationId:string)=>Promise<boolean>=async(_id:string)=>false;
  onBack:()=>void=()=>{};
  @State private catalog:CatalogResult={entries:[],complete:true};
  @State private available:boolean=false;
  @State private failed:boolean=false;
  @State private query:string='';
  @State private filter:LibraryFilter='all';
  @State private pages:number=1;
  @State private widthVp:number=0;
  @State private selected:LocalLibrarySelection|null=null;
  @State private full:SelectedCsvArtifact|null=null;
  @State private opening:boolean=false;
  private generation=0;
  aboutToAppear():void{this.generation++;this.refresh();}
  aboutToDisappear():void{this.generation++;this.catalog={entries:[],complete:true};this.selected=null;this.full=null;this.opening=false;}
  private refresh():void{const snapshot=this.readSnapshot();this.available=snapshot!==null;this.catalog=snapshot?localArtifactCatalog(snapshot):{entries:[],complete:true};this.pages=1;this.failed=false;this.selected=null;this.full=null;}
  private view():LibraryGallery{return projectLocalLibrary(this.catalog,this.query,this.filter,this.pages,this.widthVp);}
  private choose(entry:CatalogEntry):void{if(this.opening)return;const resolved=resolveLibrarySelection(this.readSnapshot(),entry);if(!resolved){this.refresh();this.failed=true;return;}this.failed=false;this.selected=resolved;}
  private showFull(entry:CatalogEntry):void{const resolved=resolveLibrarySelection(this.readSnapshot(),entry);if(!resolved||!resolved.fullTable){this.refresh();this.failed=true;return;}this.full=resolved.fullTable;}
  private async open(entry:CatalogEntry):Promise<void>{
    if(this.opening)return;const resolved=resolveLibrarySelection(this.readSnapshot(),entry);if(!resolved){this.refresh();this.failed=true;return;}
    const generation=this.generation;this.opening=true;
    try{if(!await this.onOpenSource(resolved.entry.reference.conversationId)&&generation===this.generation)this.failed=true;}
    catch(_){if(generation===this.generation)this.failed=true;}
    finally{if(generation===this.generation)this.opening=false;}
  }
  private category(kind:ArtifactKind):Resource {switch(kind){case 'chart':return $r('app.string.library39_chart');case 'table':return $r('app.string.library39_table');default:return $r('app.string.library39_web');}}
  @Builder private chip(label:Resource,value:LibraryFilter){
    Button(label).id('pang-library-filter-'+value).accessibilitySelected(this.filter===value).fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget})
      .fontColor(this.filter===value?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))
      .backgroundColor(this.filter===value?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_raised')).borderRadius(R.Sm)
      .onClick(()=>{this.filter=value;this.pages=1;})
  }
  @Builder private tile(entry:CatalogEntry){
    Button({type:ButtonType.Normal}){
      Column({space:S.Sm}){
        Column(){Text(this.category(entry.reference.kind)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))}
          .justifyContent(FlexAlign.Center).width('100%').height(64).backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Md)
        Text(entry.title||this.category(entry.reference.kind)).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
      }.width('100%').alignItems(HorizontalAlign.Start)
    }.id('pang-library-entry-'+entry.id).layoutWeight(1).padding(S.Sm).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md).enabled(!this.opening).onClick(()=>{this.choose(entry);})
  }
  @Builder private gallery(){
    TextInput({placeholder:$r('app.string.library39_search'),text:this.query}).id('pang-library-search').accessibilityText($r('app.string.library39_search')).fontSize(T.Body).width('100%').onChange((value:string)=>{this.query=value;this.pages=1;})
    Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(S.Xs),cross:LengthMetrics.vp(S.Xs)}}){
      this.chip($r('app.string.library39_all'),'all');this.chip($r('app.string.library39_web'),'web');this.chip($r('app.string.library39_chart'),'chart');this.chip($r('app.string.library39_table'),'table');this.chip($r('app.string.library39_image'),'image');this.chip($r('app.string.library39_file'),'file');
    }.width('100%')
    if(!this.available){Text($r('app.string.pang_gallery_unavailable')).fontSize(T.Body)}
    else{
      if(!this.catalog.complete){Text($r('app.string.pang_gallery_partial')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      if(this.view().total===0&&this.catalog.complete){Text(this.filter==='all'&&!this.query.trim()?$r('app.string.library39_empty'):$r('app.string.library39_no_matches')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))}
      ForEach(this.view().groups,(group:LibraryDay)=>{
        Column({space:S.Md}){
          if(group.time!==null){Text(new Date(group.time).toLocaleDateString()).id('pang-library-day-'+group.key).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')}
          ForEach(group.rows,(row:CatalogEntry[])=>{
            Row({space:S.Md}){ForEach(row,(entry:CatalogEntry)=>{this.tile(entry)},(entry:CatalogEntry)=>entry.id);if(row.length<libraryColumns(this.widthVp)){Blank().layoutWeight(libraryColumns(this.widthVp)-row.length)}}.width('100%').alignItems(VerticalAlign.Top)
          },(row:CatalogEntry[])=>libraryRowRenderKey(row))
        }.width('100%')
      },(group:LibraryDay)=>libraryDayRenderKey(group))
      if(this.view().more){EtaTextButton({text:$r('app.string.pang_gallery_more'),onAction:()=>{this.pages++;}}).constraintSize({minHeight:S.MinTouchTarget})}
    }
    EtaTextButton({text:$r('app.string.pang_gallery_refresh'),onAction:()=>{this.refresh();}}).constraintSize({minHeight:S.MinTouchTarget})
  }
  @Builder private detail(selection:LocalLibrarySelection){
    Text(selection.entry.title||this.category(selection.entry.reference.kind)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).width('100%')
    if(selection.preview.kind==='chart'){PangLocalArtifactPreview({kind:'chart',chart:localChartView(selection.preview.chart)})}
    else if(selection.preview.kind==='table'){PangLocalArtifactPreview({kind:'table',table:selection.preview.rows})}
    if(selection.fullTable){EtaTextButton({text:$r('app.string.artifact_open'),controlId:'pang-library-full-table',fill:true,
      onAction:()=>{this.showFull(selection.entry);}}).constraintSize({minHeight:S.MinTouchTarget})}
    EtaTextButton({text:$r('app.string.library39_original'),controlId:'pang-library-original',fill:true,primary:true,
      isEnabled:!this.opening,onAction:()=>{void this.open(selection.entry);}}).constraintSize({minHeight:S.MinTouchTarget})
  }
  build(){
    if(this.full){SelectedCsvArtifactViewer({artifact:this.full,onClose:()=>{this.full=null;}})}
    else{Column({space:S.Sm}){
      Row({space:S.Sm}){MiuixBackButton({onAction:()=>{if(this.selected){this.selected=null;this.failed=false;}else this.onBack();}});Text($r('app.string.library39_title')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)}.width('100%')
      if(this.failed){Text($r('app.string.library39_missing')).fontSize(T.Body).fontColor($r('app.color.pang_danger')).width('100%')}
      Scroll(){Column({space:S.Md}){if(this.selected){this.detail(this.selected)}else{this.gallery()}}.width('100%').alignItems(HorizontalAlign.Start)}.width('100%').layoutWeight(1).align(Alignment.TopStart).scrollBar(BarState.Auto)
    }.width('100%').height('100%').padding(S.Lg).backgroundColor($r('app.color.pang_grouped_canvas')).onAreaChange((_old,area)=>{const width=Number(area.width)-2*S.Lg;if(this.widthVp!==width)this.widthVp=width;})}
  }
}
