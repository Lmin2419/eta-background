// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/{DesktopSessionsScreen,DesktopBridgeSettingsScreen,DesktopChatScreen}.kt @ bc97071
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { DesktopReferenceGroup, DesktopReferenceRow, DesktopReferenceProjection, referenceRowStatus, referenceRowShowsUnread,
  referenceGroupStatus,projectDesktopReference,toggleDesktopReferenceGroup } from '../../../core/pang/desktop/desktopReference';
import { DesktopClient, DeskState, DeskMessage, DeskApproval, emptyDesk } from '../../../core/pang/desktop/desktopClient';
import { desktopPair } from '../../../core/pang/desktop/desktopSocket';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { MiuixBackButton } from '../../eta/components/MiuixBackButton';

@Component
export struct DesktopPages {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  name:string='';
  argument:string='';
  @State private desk:DeskState=emptyDesk();
  @State private tip:boolean=true;
  @State private query:string='';
  @State private draft:string='';
  @State private pairing:string='';
  @State private invalid:boolean=false;
  @State private projected:DesktopReferenceProjection=projectDesktopReference([],[],'',[]);
  @State private detail:number=-1;
  private toggled:string[]=[];
  private hits:DesktopReferenceRow[]=[];
  private timer:number=-1;
  private scroller:Scroller=new Scroller();
  private unsubscribe:(()=>void)|undefined;
  private get client():DesktopClient|undefined{return this.controller?.ports.desktop;}
  aboutToAppear():void{
    if(this.name==='DesktopChat')this.client?.select(this.argument);
    this.unsubscribe=this.client?.observe(()=>{
      const next=this.client?.snapshot();
      if(!next)return;
      const scroll=this.name==='DesktopChat'&&(!this.desk.loaded||this.desk.live!==next.live||
        this.desk.items[this.desk.items.length-1]?.seq!==next.items[next.items.length-1]?.seq);
      this.desk=next;
      if(this.name==='DesktopSessions')this.refresh();
      if(scroll)setTimeout(()=>{if(this.unsubscribe)this.scroller.scrollEdge(Edge.Bottom);},30);
    });
  }
  aboutToDisappear():void{
    this.unsubscribe?.();this.unsubscribe=undefined;clearTimeout(this.timer);this.pairing='';
    if(this.name==='DesktopChat'&&this.client?.snapshot().sessionId===this.argument)this.client?.select('');
  }
  private refresh():void{
    const projected=projectDesktopReference(this.desk.rows,this.desk.workspaces,this.query,this.toggled);
    const local=projected.results;
    if(projected.searching)projected.results=local.concat(this.hits.filter(hit=>!local.some(row=>row.id===hit.id)));
    this.projected=projected;
  }
  private search(text:string):void{
    clearTimeout(this.timer);
    this.query=text;this.hits=[];this.refresh();
    if(!text.trim())return;
    this.timer=setTimeout(()=>{
      this.client?.search(text).then((rows:DesktopReferenceRow[])=>{
        if(this.unsubscribe&&this.query===text){this.hits=rows;this.refresh();}
      });
    },350);
  }
  private toggle(key:string):void{this.toggled=toggleDesktopReferenceGroup(this.toggled,key);this.refresh();}
  private configure():void{this.controller?.openLinePage('DesktopBridgeSettings');}
  private async pair():Promise<void>{
    this.invalid=!desktopPair(this.pairing);
    if(this.invalid)return;
    if(await this.client?.pair(this.pairing))this.pairing='';
  }
  private forget():void{
    this.getUIContext().showAlertDialog({title:$r('app.string.desktop_forget'),message:this.desk.address,
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),fontColor:$r('app.color.miuix_error'),action:()=>{
        this.invalid=false;this.pairing='';void this.client?.pair('');
      }}});
  }
  private open(id:string):void{if(id)this.controller?.openLinePage('DesktopChat',id);}
  private async create(workspaceId:string=''):Promise<void>{
    const id=await this.client?.create(workspaceId);
    if(id&&this.unsubscribe&&this.controller?.snapshot().linePages.slice(-1)[0]?.name==='DesktopSessions')this.open(id);
  }
  private async send():Promise<void>{
    const text=this.draft;
    if(await this.client?.send(text)&&this.draft===text)this.draft='';
  }
  private statusLabel():ResourceStr{
    if(this.invalid||this.desk.error==='pair')return $r('app.string.desktop_pairing_invalid');
    if(this.desk.error==='certificate')return $r('app.string.desktop_err_cert_mismatch_short');
    if(this.desk.error==='auth')return $r('app.string.desktop_err_bad_token',401);
    if(this.desk.error==='timeout')return $r('app.string.desktop_err_timeout');
    if(this.desk.error==='protocol')return $r('app.string.desktop_error_old_plugin');
    if(this.desk.error==='network')return $r('app.string.desktop_err_disconnected');
    if(this.desk.error)return $r('app.string.desktop_err_request_failed');
    if(this.desk.online)return $r('app.string.desktop_state_connected',this.desk.address,this.desk.latency);
    if(this.desk.connecting||this.desk.loading)return $r('app.string.desktop_state_connecting');
    return this.desk.address?$r('app.string.desktop_state_idle'):$r('app.string.desktop_not_configured');
  }
  @Builder private actions(){
    if(this.desk.online){
      Button('+').fontSize(T.Title2).width(S.MinTouchTarget).height(S.MinTouchTarget).backgroundColor($r('app.color.pang_surface'))
        .fontColor($r('app.color.pang_text_primary')).enabled(!this.desk.pending).accessibilityText($r('app.string.desktop_new_session'))
        .onClick(()=>{void this.create();})
    }
    Button(){Image($r('app.media.pang_symbol_settings')).width(22).height(22).fillColor($r('app.color.pang_text_secondary'))}
      .width(S.MinTouchTarget).height(S.MinTouchTarget).borderRadius(24).backgroundColor($r('app.color.pang_surface'))
      .accessibilityText($r('app.string.desktop_settings_title')).id('desktop-settings').onClick(()=>this.configure())
  }
  @Builder private status(){
    Row({space:S.Sm}){
      Circle({width:8,height:8}).fill(this.desk.online?$r('app.color.pang_accent'):$r('app.color.pang_text_tertiary'))
      Text(this.statusLabel()).layoutWeight(1).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).id('desktop-status')
      if(this.desk.error&&this.desk.address&&!this.desk.connecting){
        Button($r('app.string.desktop_retry')).enabled(!this.desk.loading).onClick(()=>{this.invalid=false;this.client?.reconnect();})
      }
    }.width('100%').padding(S.Md)
  }
  @Builder private settings(){
    Column({space:S.Md}){
      this.status()
      Text($r('app.string.desktop_pairing_code')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.desktop_pairing_hint')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      TextInput({text:this.pairing,placeholder:$r('app.string.desktop_pairing_code')}).id('desktop-code')
        .type(InputType.Password).showPasswordIcon(false).enableAutoFill(false)
        .onChange((text:string)=>{this.pairing=text;this.invalid=false;})
      Button($r('app.string.desktop_pair')).id('desktop-pair').width('100%').height(S.MinTouchTarget)
        .enabled(!this.desk.loading&&this.pairing.trim().length>0).onClick(()=>{void this.pair();})
      if(this.desk.address){
        Text(this.desk.address).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        Button($r('app.string.desktop_forget')).enabled(!this.desk.loading).backgroundColor($r('app.color.pang_surface'))
          .fontColor($r('app.color.miuix_error')).onClick(()=>this.forget())
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
  }
  @Builder private tipCard(){
    if(this.tip){Row(){Text($r('app.string.hig_desktop_tip')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).padding({top:S.Md,bottom:S.Md})
      Button(){Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))}.width(44).height(44).backgroundColor(Color.Transparent).accessibilityText($r('app.string.action_close')).id('desktop-tip-close').onClick(()=>{this.tip=false;})
    }.width('100%').padding({left:14,right:4}).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).margin({top:6,bottom:6})}
  }
  @Builder private unconfigured(){
    Column({space:S.Md}){
      Image($r('app.media.pang_paw')).width(56).height(56).objectFit(ImageFit.Contain).margin({bottom:8})
      Text($r('app.string.desktop_not_configured')).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
      Text($r('app.string.desktop_settings_entry_summary')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
      Button($r('app.string.desktop_configure')).height(44).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).onClick(()=>this.configure()).id('desktop-setup').margin({top:8})
    }.width('100%').padding({top:44,bottom:24,left:12,right:12})
  }
  @Builder private readMenu(row:DesktopReferenceRow){
    if(this.desk.online&&this.desk.features.includes('reading')){
      Menu(){
        MenuItem({content:row.unread?$r('app.string.desktop_mark_read'):$r('app.string.desktop_mark_unread')})
          .onClick(()=>{void this.client?.mark(row.id,!row.unread);})
      }
    }
  }
  @Builder private resultRow(row:DesktopReferenceRow,scope:string){
    Row({space:8}){
      if(referenceRowStatus(row)!=='none'){Circle({width:12,height:12}).fill(Color.Transparent).stroke(referenceRowStatus(row)==='attention'?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary')).strokeWidth(2)}
      Text(row.title.length?row.title:$r('app.string.desktop_untitled')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      if(referenceRowShowsUnread(row)){Circle({width:7,height:7}).fill($r('app.color.pang_accent'))}
    }.width('100%').constraintSize({minHeight:48}).padding({left:12,right:12,top:8,bottom:8}).id('desktop-row-'+scope+'-'+row.id).onClick(()=>this.open(row.id))
      .bindContextMenu(this.readMenu.bind(this,row),ResponseType.LongPress)
  }
  @Builder private groupTitle(group:DesktopReferenceGroup){
    Row({space:4}){
      if(group.kind==='recent'){Text($r('app.string.desktop_recent')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1)}
      else if(group.kind==='other'){Text($r('app.string.desktop_other_sessions')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1)}
      else if(group.kind==='archived'){Text($r('app.string.desktop_archived_title')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1)}
      else{Text(group.title).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})}
      if(group.kind!=='recent'){Text(' · '+group.rows.length.toString()).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      Stack(){
        if(referenceGroupStatus(group)!=='none'){
          Circle({width:12,height:12}).fill(Color.Transparent).stroke(referenceGroupStatus(group)==='attention'?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary')).strokeWidth(2)
        }
      }.width(16).height(16)
      Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20).fillColor($r('app.color.pang_text_secondary')).rotate({angle:group.expanded?90:0})
      if(group.kind==='workspace'&&this.desk.online){
        Button('+').width(44).height(44).fontSize(T.Title2).backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_secondary'))
          .accessibilityText($r('app.string.desktop_new_session_in',group.title)).enabled(!this.desk.pending)
          .onClick(()=>{void this.create(group.key.slice(10));})
      }else{Blank().width(44)}
    }.width('100%').constraintSize({minHeight:44}).padding({left:8,right:4,top:8,bottom:8}).accessibilityText(group.expanded?$r('app.string.desktop_group_expanded'):$r('app.string.desktop_group_collapsed')).id('desktop-group-'+group.key).onClick(()=>{this.toggle(group.key);})
  }
  @Builder private grouped(){
    TextInput({text:this.query,placeholder:$r('app.string.desktop_search_hint')}).fontSize(T.Body).height(44).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Lg).id('desktop-search').onChange((text:string)=>{this.search(text);})
    if(this.projected.searching){
      if(this.projected.results.length===0){Text($r('app.string.desktop_search_empty')).fontSize(T.Headline).fontColor($r('app.color.pang_text_secondary')).padding(24); Button($r('app.string.eta_clear_search')).onClick(()=>{this.search('');})}
      else{ForEach(this.projected.results,(row:DesktopReferenceRow)=>{this.resultRow(row,'search')},(row:DesktopReferenceRow)=>renderKey(row.id,row))}
    }else{
      ForEach(this.projected.groups,(group:DesktopReferenceGroup)=>{
        if(this.projected.showRecent&&group.kind==='workspace'&&group.key===this.projected.groups[1].key){Text($r('app.string.desktop_workspaces')).width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).padding({top:16,left:12,bottom:4})}
        this.groupTitle(group)
        if(group.expanded&&group.rows.length===0){Text($r('app.string.desktop_group_empty')).fontSize(T.Footnote).padding(S.Md).fontColor($r('app.color.pang_text_secondary'))}
        if(group.expanded){ForEach(group.rows,(row:DesktopReferenceRow)=>{this.resultRow(row,group.key)},(row:DesktopReferenceRow)=>renderKey(group.key+'/'+row.id,row))}
      },(group:DesktopReferenceGroup)=>renderKey(group.key,group))
    }
  }
  @Builder private sessions(){
    Column(){
      this.tipCard()
      this.status()
      if(!this.desk.address){this.unconfigured()}
      else{
        if(!this.desk.online&&this.desk.rows.length){Text($r('app.string.desktop_offline_hint')).fontSize(T.Footnote).padding(S.Md)}
        this.grouped()
        if(this.desk.online&&!this.projected.searching&&this.projected.groups.length===0){
          Text($r('app.string.desktop_no_sessions')).width('100%').textAlign(TextAlign.Center).padding(S.Xxl).fontSize(T.Subhead)
        }
      }
    }.width('100%').padding({left:S.Lg,right:S.Lg}).alignItems(HorizontalAlign.Start)
  }
  @Builder private message(item:DeskMessage){
    Column({space:S.Sm}){
      if(item.text){
        Text(item.text).fontSize(T.Body).lineHeight(T.BodyLineHeight).fontColor($r('app.color.pang_text_primary'))
          .copyOption(CopyOptions.InApp).padding(S.Md).borderRadius(R.Md)
          .backgroundColor(item.kind==='user'?$r('app.color.pang_surface_sunken'):$r('app.color.pang_canvas'))
      }
      if(item.detail){
        Button($r('app.string.desktop_full_result_title')).fontSize(T.Footnote)
          .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_secondary'))
          .onClick(()=>{this.detail=this.detail===item.seq?-1:item.seq;})
        if(this.detail===item.seq){Text(item.detail).fontSize(T.Mono).copyOption(CopyOptions.InApp).fontColor($r('app.color.pang_text_secondary'))}
      }
      ForEach(item.images,(ref:string)=>{
        Button($r('app.string.desktop_image')).enabled(this.desk.online).onClick(()=>{void this.client?.image(ref);})
      },(ref:string)=>renderKey(item.seq,ref))
    }.width('100%').alignItems(item.kind==='user'?HorizontalAlign.End:HorizontalAlign.Start)
  }
  @Builder private approval(card:DeskApproval){
    Column({space:S.Sm}){
      Text($r('app.string.desktop_approval_title',card.tool)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      if(card.reason){Text(card.reason).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      Row({space:S.Md}){
        Button($r('app.string.desktop_approval_reject')).layoutWeight(1).backgroundColor($r('app.color.pang_surface_sunken'))
          .fontColor($r('app.color.pang_text_primary')).onClick(()=>{void this.client?.answer(card.id,false);})
        Button($r('app.string.desktop_approval_allow')).layoutWeight(1).onClick(()=>{void this.client?.answer(card.id,true);})
      }.width('100%').enabled(this.desk.online&&!this.desk.pending)
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
  }
  @Builder private chat(){
    Column(){
      Row({space:S.Md}){
        MiuixBackButton({onAction:()=>this.controller?.back()})
        Text(this.desk.title||$r('app.string.desktop_untitled')).layoutWeight(1).fontSize(T.Headline)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        if(this.desk.running){Text($r('app.string.desktop_running')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))}
      }.width('100%').padding(S.Sm)
      if(this.desk.error||!this.desk.online){this.status()}
      Scroll(this.scroller){
        Column({space:S.Md}){
          if(this.desk.online&&!this.desk.loaded&&!this.desk.error){Text($r('app.string.desktop_loading')).fontSize(T.Footnote)}
          if(this.desk.more){Button($r('app.string.desktop_load_older')).enabled(this.desk.online).onClick(()=>{void this.client?.older();})}
          ForEach(this.desk.items,(item:DeskMessage)=>{this.message(item)},(item:DeskMessage)=>renderKey(item.seq,item))
          if(this.desk.thinking){Text(this.desk.thinking).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))}
          if(this.desk.live){Text(this.desk.live).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))}
          ForEach(this.desk.approvals,(card:DeskApproval)=>{this.approval(card)},(card:DeskApproval)=>renderKey(card.id,card))
        }.width('100%').padding(S.Lg)
      }.width('100%').layoutWeight(1).align(Alignment.Top)
      Row({space:S.Sm}){
        TextArea({text:this.draft,placeholder:this.desk.running?$r('app.string.desktop_working_hint'):$r('app.string.desktop_idle_hint')})
          .layoutWeight(1).fontSize(T.Body).maxLines(5).onChange((text:string)=>{this.draft=text;}).id('desktop-composer')
        if(this.desk.running&&!this.draft.trim()){
          Button($r('app.string.action_stop')).enabled(this.desk.online&&!this.desk.pending).onClick(()=>{void this.client?.cancel();})
        }else{
          Button($r('app.string.chat_send')).enabled(this.desk.loaded&&this.desk.online&&!this.desk.pending&&!!this.draft.trim())
            .onClick(()=>{void this.send();})
        }
      }.width('100%').padding(S.Md)
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
  }
  build(){
    Stack(){
      if(this.name==='DesktopSessions'){
        MiuixScaffoldPage({title:$r('app.string.desktop_title'),pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),
          actions:()=>{this.actions()},content:()=>{this.sessions()}})
      }else if(this.name==='DesktopBridgeSettings'){
        MiuixScaffoldPage({title:$r('app.string.desktop_settings_title'),pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),
          content:()=>{this.settings()}})
      }else if(this.name==='DesktopChat'){
        this.chat()
        if(this.desk.image){
          Column(){
            Button($r('app.string.action_close')).onClick(()=>{void this.client?.image('');})
            Image(this.desk.image).objectFit(ImageFit.Contain).layoutWeight(1).width('100%')
          }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
        }
      }
    }.width('100%').height('100%')
  }
}
