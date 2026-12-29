// Ported from ChatHubTab.kt:143 and ConversationPanePanel.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { LocalProject } from '../../../core/eta/presentation/localProjects';
import { TrashRow } from '../../../core/pang/chat/conversationManagement';
import { PaneDeleteDialog } from './ConversationSelectionControls';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { TypedText } from '../../../core/eta/typedText';
import { ConversationDrawerGroup, ConversationSummaryUi } from '../../../core/eta/conversationDrawer';
import { PangConversationPaneProjection, PangConversationPaneSection, historySections, historyPage } from '../../../core/pang/chat/conversationPane';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
import { EtaComponentSizes as E, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';

@Builder
function EmptyPangHistoryRow(_item:ConversationSummaryUi) {}

/** The same history/archived pane uses the shell's actual conversation row
 * builder, preserving its native menu, selection, and confirmation host. */
@Component
export struct PangConversationHistory {
  controller:FoundationController|undefined=undefined;
  @State private showingTrash:boolean=false;
  @State private deleted:TrashRow[]=[];
  @State private changingTrash:boolean=false;
  @State private trashFailure:boolean=false;
  private purgeDialog?:CustomDialogController;
  aboutToDisappear():void{this.purgeDialog?.close();}
  private showTrash():void{
    this.trashFailure=false;
    this.deleted=this.controller?.trashRows()||[];
    this.showingTrash=true;
  }
  private async updateDeleted(rows:TrashRow[],restore:boolean):Promise<boolean>{
    if(!this.controller||this.changingTrash)return false;
    this.changingTrash=true;
    const ok=restore?await this.controller.restoreTrash(rows):await this.controller.purgeTrash(rows);
    this.changingTrash=false;this.trashFailure=!ok;
    this.deleted=this.controller.trashRows();
    return ok;
  }
  private purge(rows:TrashRow[]):void{
    if(this.changingTrash||this.purgeDialog||!rows.length)return;
    const targets=rows.slice();
    this.purgeDialog=new CustomDialogController({builder:PaneDeleteDialog({count:targets.length,permanent:true,
      confirm:():Promise<boolean>=>this.updateDeleted(targets,false)}),customStyle:true,onDidDisappear:()=>{this.purgeDialog=undefined;}});
    this.purgeDialog.open();
  }
  @Builder private trash(){
    Column({space:E.Dp8}){
      Row({space:E.Dp8}){
        if(this.deleted.length){
          EtaTextButton({controlId:'pane-trash-purge-all',destructive:true,text:$r('app.string.hig_trash_delete_all'),
            onAction:()=>this.purge(this.deleted)})
        }
        Text($r('app.string.hig_recently_deleted')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
          .layoutWeight(1).textAlign(TextAlign.Center)
        EtaTextButton({controlId:'pane-trash-close',text:$r('app.string.action_done'),onAction:()=>{this.showingTrash=false;}})
      }.width('100%').constraintSize({minHeight:E.Dp48})
      Text($r('app.string.hig_trash_retention')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      if(this.trashFailure){Text($r('app.string.conversation_delete_save_failed')).fontColor($r('app.color.miuix_error'))}
      if(!this.deleted.length){
        Text($r('app.string.hig_trash_empty')).id('pane-trash-empty').fontColor($r('app.color.pang_text_secondary'))
          .fontSize(T.Body).padding(E.Dp24)
      }else{
        Scroll(){
          Column(){
            ForEach(this.deleted,(row:TrashRow)=>{
              Row({space:E.Dp8}){
                Text(row.title||$r('app.string.conversation_export_default_name')).fontSize(T.Body)
                  .fontColor($r('app.color.pang_text_primary')).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
                EtaTextButton({text:$r('app.string.hig_restore'),onAction:()=>{void this.updateDeleted([row],true);}})
                Button({type:ButtonType.Normal}){
                  Image($r('app.media.ic_rounded_delete')).width(E.Dp24).height(E.Dp24).fillColor($r('app.color.miuix_error'))
                }.accessibilityText($r('app.string.action_delete')).backgroundColor($r('app.color.eta_transparent'))
                  .width(E.Dp44).height(E.Dp44).onClick(()=>this.purge([row]))
              }.width('100%').constraintSize({minHeight:E.Dp44}).id('pane-trash-row-'+row.id)
            },(row:TrashRow)=>row.id)
          }.width('100%')
        }.width('100%').flexShrink(1).scrollBar(BarState.Auto)
      }
    }.width('100%').id('pane-trash-sheet').padding(E.Dp16).enabled(!this.changingTrash)
  }
  @Builder private projectHeader(group:LocalProject,count:number){
    Row({space:E.Dp8}){
      Image($r('app.media.ic_rounded_chevron_right')).rotate({angle:group.collapsed?0:90})
        .width(E.Dp20).height(E.Dp20).fillColor($r('app.color.pang_text_secondary'))
      Text($r('app.string.eta_group_count',group.name,count)).fontSize(T.Footnote)
        .fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
    }.width('100%').constraintSize({minHeight:E.Dp44}).padding({left:S.Md,right:S.Md})
      .id('pane-project-'+group.id)
      .accessibilityDescription(group.collapsed?$r('app.string.eta_group_collapsed'):$r('app.string.eta_group_expanded'))
      .onClick(()=>{void this.controller?.togglePaneGroup(group.id);})
  }
  @Builder private ageHeader(section:PangConversationPaneSection){
    Text(section.age==='today'?$r('app.string.conversation_section_today'):section.age==='yesterday'?$r('app.string.eta_yesterday'):
      section.age==='lastWeek'?$r('app.string.eta_last_week'):$r('app.string.eta_earlier'))
      .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      .padding({left:S.Md,top:S.Md,bottom:S.Sm}).backgroundColor($r('app.color.pang_canvas'))
  }
  @Prop @Watch('refresh') groups:ConversationDrawerGroup[]=[];
  @Prop @Watch('refresh') searchQuery:string='';
  private typedSearch:TypedText=new TypedText();
  @Prop @Watch('refresh') archived:boolean=false;
  @Require @BuilderParam rowContent:(item:ConversationSummaryUi)=>void=EmptyPangHistoryRow;
  onBack:()=>void=()=>{};
  onArchiveMode:(archived:boolean)=>void=()=>{};
  onSearchChange:(query:string)=>void=()=>{};
  onNew:()=>void=()=>{};
  @State private pane:PangConversationPaneProjection={sections:[],archiveCount:0,showArchiveEntry:false};
  private pages:number=1;
  private scope:string='';
  private hasMore:boolean=false;
  aboutToAppear():void {this.refresh();}
  private refresh():void {
    const scope=(this.archived?'a':'h')+this.searchQuery;
    if(scope!==this.scope){this.scope=scope;this.pages=1;}
    const source=historySections(this.groups,this.searchQuery,this.archived,
      this.controller?.ports.chats.projectChoices()||[],this.controller?.ports.paneDate?.());
    this.pane=historyPage(source,this.pages);
    let total=0,shown=0;
    for(const section of source.sections)total+=section.items.length;
    for(const section of this.pane.sections)shown+=section.items.length;
    this.hasMore=shown<total;
  }
  private nextPage():void{
    if(this.hasMore){this.pages++;this.refresh();}
  }
  private goBack():void {
    this.onSearchChange('');
    if(this.archived)this.onArchiveMode(false);else this.onBack();
  }
  @Builder private backButton(){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.ic_rounded_chevron_left')).width(S.Xxl).height(S.Xxl).fillColor($r('app.color.pang_text_primary'))
    }.id('pang-history-back').width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0)
      .borderRadius(S.MinTouchTarget).backgroundColor($r('app.color.pang_surface_sunken'))
      .accessibilityText($r('app.string.action_back')).onClick(()=>this.goBack())
  }
  @Builder private empty(){
    // Same ListEmptyState styling and actions, rendered as a local builder.
    // Native Previewer failed on the inline icon slot when the last archived
    // row was restored; avoid a cross-component anonymous BuilderParam here.
    Column({space:E.Dp6}){
      Stack(){
        Image($r('app.media.ic_rounded_search')).width(S.Xxl).height(S.Xxl).fillColor($r('app.color.pang_text_secondary'))
      }.width(E.Dp48).height(E.Dp48).backgroundColor($r('app.color.miuix_surface_container_high'))
        .borderRadius(E.Dp16).margin({bottom:E.Dp6})
      Text(this.searchQuery.trim()?$r('app.string.conversation_no_results'):$r('app.string.conversation_empty'))
        .fontSize(F.Body2).fontWeight(FontWeight.Regular).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .textAlign(TextAlign.Center)
      Column(){
        Button(this.searchQuery.trim()?$r('app.string.eta_clear_search'):$r('app.string.eta_new_session'))
          .fontSize(T.Callout).constraintSize({minHeight:S.MinTouchTarget})
          .backgroundColor($r('app.color.pang_surface_raised')).fontColor($r('app.color.pang_text_primary'))
          .onClick(()=>{if(this.searchQuery.trim())this.onSearchChange('');else this.onNew();})
      }.margin({top:E.Dp10})
    }.width('100%').padding({left:E.Dp24,right:E.Dp24,top:E.Dp40,bottom:E.Dp40})
  }
  @Builder private sectionHeader(section:ConversationDrawerGroup){
    Text(section.section==='Pinned'?$r('app.string.conversation_section_pinned'):
      section.section==='Today'?$r('app.string.conversation_section_today'):section.label)
      .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      .padding({left:S.Md,top:S.Md,bottom:S.Sm}).backgroundColor($r('app.color.pang_canvas'))
  }
  build(){
    Column(){
      if(this.archived){
        Row({space:S.Sm}){
          this.backButton()
          Text($r('app.string.eta_archived')).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        }.width('100%').constraintSize({minHeight:S.RowMinHeight}).padding({left:S.Sm,right:S.Sm})
      }
      List({space:S.Xs}){
        if(!this.archived){
          ListItem(){Row(){this.backButton()}.width('100%')}
          ListItem(){
            Search({value:this.typedSearch.show(this.searchQuery),placeholder:$r('app.string.conversation_search_hint')})
              .id('pang-history-search').searchButton('').width('100%').constraintSize({minHeight:S.MinTouchTarget})
              .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
              .onChange((value:string)=>this.onSearchChange(this.typedSearch.typed(value)))
          }
        }
        if(this.pane.sections.length===0){
          ListItem(){this.empty()}
        }
        ForEach(this.pane.sections,(section:PangConversationPaneSection)=>{
          if(section.project){ListItem(){this.projectHeader(section.project,section.count||0)}}
          else if(section.age){ListItem(){this.ageHeader(section)}}
          else if(section.header!==null){ListItem(){this.sectionHeader(section.header)}}
          ForEach(section.items,(item:ConversationSummaryUi)=>{
            ListItem(){this.rowContent(item)}
          },(item:ConversationSummaryUi)=>renderKey(item.id,item))
        },(section:PangConversationPaneSection)=>renderKey(section.key,section))
        if(this.controller&&!this.archived&&!this.searchQuery.trim()&&!this.hasMore){
          ListItem(){
            EtaArrowPreference({controlId:'pane-recently-deleted',title:$r('app.string.hig_recently_deleted'),onAction:()=>this.showTrash()})
          }
        }
        if(this.pane.showArchiveEntry){
          ListItem(){
            EtaArrowPreference({controlId:'pang-history-archive-entry',title:$r('app.string.eta_archived_count',this.pane.archiveCount),onAction:()=>{
              this.onSearchChange('');this.onArchiveMode(true)
            }})
          }.borderRadius(R.Lg).clip(true).margin({top:S.Sm})
        }
      }.id('pang-history-list').width('100%').layoutWeight(1).onReachEnd(()=>this.nextPage())
        .padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Sm}).scrollBar(BarState.Auto)
    }.id('pang-history-page').width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
      .bindSheet(this.showingTrash,this.trash,{height:SheetSize.FIT_CONTENT,detents:[SheetSize.FIT_CONTENT,SheetSize.LARGE],
        showClose:false,dragBar:true,onDisappear:()=>{this.showingTrash=false;}})
  }
}
