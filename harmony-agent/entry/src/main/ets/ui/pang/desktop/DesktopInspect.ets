// Ported from Android DesktopDesk.kt and DesktopDeskSheets.kt @ bc97071.
import { DesktopRead } from '../../../core/pang/desktop/desktopRead';
import { DesktopFailure } from '../../../core/pang/desktop/desktopFailure';
import { DesktopWait } from './DesktopWait';
import { DesktopFailureDetails } from './DesktopFailureDetails';
import { util } from '@kit.ArkTS';
import { fileIo as fs } from '@kit.CoreFileKit';
import { pdfAttachment } from '../../../platform/PdfDevice';
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskFile, DeskTurn, DeskUsage, emptyUsage, sessionTokens, cacheHit } from '../../../core/pang/desktop/desktopInspect';
import { PangShapes as R, PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { sessionElapsed } from './DesktopUsageDetails';
import { renderKey } from '../../../core/eta/renderKey';

interface InspectorNote {message:ResourceStr}
interface SessionStatistic {id:string;label:Resource;value:ResourceStr}
interface InspectorValue {label:ResourceStr;value:string}
@Component
export struct DesktopInspect {
  client:DesktopClient|undefined=undefined;
  @Prop usage:DeskUsage=emptyUsage();
  @Prop features:string[]=[];
  @Prop @Watch('runningChanged') running:boolean=false;
  selectTab:(part:string)=>void=()=>{};
  private runningChanged():void{
    if(!this.running&&this.mode==='ledger'){
      this.clear();this.turns=[];this.older=-1;void this.ledger();
    }
  }
  @State private mode:string='';
  @State private busy:boolean=false;
  @State private failed:string='';
  @State private files:DeskFile[]=[];
  @State private folder:string='';
  @State private query:string='';
  @State private searched:boolean=false;
  @State private completedQuery:string='';
  @State private clipped:boolean=false;
  @State private selected:string='';
  @State private content:string='';
  @State private image:string='';
  @State private truncated:boolean=false;
  @State private next:number=0;
  @State private turns:DeskTurn[]=[];
  @State private older:number=-1;
  @State private page:number=0;
  @State private count:number=0;
  private pdf:string='';
  @State private generation:number=0;
  private read?:DesktopRead;
  @State private issue:DesktopFailure|undefined=undefined;
  aboutToDisappear():void{this.generation++;this.read?.cancel();this.pdf='';}
  private cancelRead():void{
    if(this.selected&&this.next>0){
      this.generation++;this.read?.cancel();this.busy=false;
    }else if(this.selected){this.clear();}
    else if(this.searched){void this.browse(this.folder);}
    else{this.show('browse');}
  }
  private editQuery(value:string):void{
    if(this.busy&&this.searched&&value!==this.query){
      this.generation++;this.read?.cancel();this.busy=false;
    }
    this.query=value;
  }
  private clear():void{
    this.read?.cancel();this.issue=undefined;this.generation++;this.busy=false;this.failed='';this.selected='';this.content='';this.image='';
    this.pdf='';this.page=0;this.count=0;this.next=0;this.truncated=false;
  }
  private show(mode:string):void{
    this.clear();this.mode=this.mode===mode?'':mode;
    this.selectTab(this.mode);
    if(this.mode==='browse'){this.query='';void this.browse('');}
    if(this.mode==='ledger'){this.turns=[];void this.ledger();}
  }
  private async browse(folder:string,query:string=''):Promise<void>{
    this.clear();this.busy=true;
    const version=this.generation;
    this.clipped=false;this.files=[];this.folder=folder;this.searched=!!query.trim();this.query=query;
    const read=new DesktopRead();this.read=read;
    const list=await this.client?.files(folder,query,read);
    if(version!==this.generation)return;
    this.busy=false;
    if(!list){this.failed=read.code||'request';this.issue=read.issue;return;}
    this.completedQuery=query;this.files=list.items;this.clipped=list.truncated;
  }
  private up():void{
    const parts=this.folder.split('/');parts.pop();void this.browse(parts.join('/'));
  }
  private async view(path:string,offset:number=1):Promise<void>{
    if(offset===1)this.clear();
    else{this.generation++;this.read?.cancel();this.issue=undefined;}
    this.selected=path;this.busy=true;this.failed='';
    const version=this.generation;
    const read=new DesktopRead();this.read=read;
    const preview=await this.client?.previewFile(path,offset,read);
    if(version!==this.generation)return;
    this.busy=false;
    if(!preview){this.failed=read.code||'request';this.issue=read.issue;return;}
    if(preview.pdf){this.pdf=preview.pdf;await this.pdfPage(1);return;}
    this.image=preview.image;
    this.content+=(this.content&&!this.content.endsWith('\n')?'\n':'')+preview.text;
    this.next=preview.next;this.truncated=this.truncated||preview.truncated;
  }
  private async pdfPage(page:number):Promise<void>{
    const dir=this.getUIContext().getHostContext()?.cacheDir;
    if(!dir){this.failed='unreadable';return;}
    const version=this.generation;
    const path=dir+'/'+util.generateRandomUUID()+'.pdf';
    this.busy=true;
    try{
      const bytes=await new util.Base64Helper().decode(this.pdf);
      if(version!==this.generation)return;
      const file=await fs.open(path,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW|fs.OpenMode.TRUNC);
      try{
        let at=0;
        while(at<bytes.byteLength){
          if(version!==this.generation)return;
          const n=await fs.write(file.fd,bytes.slice(at).buffer);
          if(n<1)throw Error('PDF');
          at+=n;
        }
      }finally{await fs.close(file);}
      if(version!==this.generation)return;
      const result=await pdfAttachment(path,bytes.byteLength,{page:page},0,4096,-1);
      if(version!==this.generation)return;
      if(!result.image)throw Error('PDF');
      this.image=result.image;this.count=result.count||1;this.page=page;
    }catch(_){if(version===this.generation){this.image='';this.failed='unreadable';}}
    finally{
      if(version===this.generation)this.busy=false;
      await fs.unlink(path).catch(()=>{});
    }
  }
  private async ledger(before?:number):Promise<void>{
    const version=this.generation;this.busy=true;
    const data=await this.client?.ledger(before);
    if(version!==this.generation)return;
    this.busy=false;
    if(!data){this.failed='request';return;}
    this.turns=this.turns.concat(data.items);this.older=data.next;
  }
  private duration(ms:number):string{
    if(ms<1000)return ms+' ms';
    return (ms/1000).toFixed(2)+' s';
  }
  private total():number{return this.usage.system+this.usage.messages+this.usage.tools;}
  private used():number{return this.usage.used||this.total();}
  @Builder private note(model:InspectorNote){
    Text(model.message).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
  }
  @Builder private value(model:InspectorValue){
    Row({space:S.Sm}){
      Text(model.label).layoutWeight(1).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      Text(model.value).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary'))
    }.width('100%')
  }
  @Builder private contextPanel(){
    if(!this.used()&&!this.usage.breakdown){this.note({message:$r('app.string.desktop_context_none')})}
    if(this.usage.window>0){
      this.note({message:$r('app.string.desktop_context_used_of',this.used().toString(),this.usage.window.toString(),Math.floor(this.used()*100/this.usage.window))})
      Progress({value:this.used(),total:this.usage.window,type:ProgressType.Linear}).width('100%')
    }
    if(this.usage.breakdown){
      this.value({label:$r('app.string.desktop_context_system'),value:this.usage.system.toString()})
      this.value({label:$r('app.string.desktop_context_tools'),value:this.usage.tools.toString()})
      this.value({label:$r('app.string.desktop_context_messages'),value:this.usage.messages.toString()})
      if(this.usage.window>0){this.value({label:$r('app.string.desktop_context_free'),value:Math.max(0,this.usage.window-this.total()).toString()})}
    }else{this.note({message:$r('app.string.desktop_context_breakdown_missing')})}
    this.note({message:$r('app.string.desktop_context_session_total')})
    this.value({label:$r('app.string.desktop_stats_input'),value:this.usage.uncached.toString()})
    this.value({label:$r('app.string.desktop_stats_cache_read'),value:this.usage.cacheRead.toString()})
    this.value({label:$r('app.string.desktop_stats_cache_write'),value:this.usage.cacheWrite.toString()})
    this.value({label:$r('app.string.desktop_stats_output'),value:this.usage.output.toString()})
    this.note({message:$r('app.string.desktop_context_note')})
  }
  @Builder private turnRows(){
    this.note({message:$r('app.string.desktop_ledger_summary')})
    this.note({message:$r('app.string.desktop_stats_counts',this.usage.turns,this.usage.steps)})
    this.note({message:$r('app.string.desktop_ledger_total_time',this.duration(this.usage.totalMs))})
    if(!this.turns.length&&!this.busy&&!this.failed){
      this.note({message:this.running?$r('app.string.desktop_ledger_running'):$r('app.string.desktop_ledger_empty')})
    }
    ForEach(this.turns,(turn:DeskTurn)=>{
      Divider().margin({top:S.Md,bottom:S.Sm})
      this.note({message:$r('app.string.desktop_ledger_turn',turn.turn)})
      if(turn.scheduled){this.note({message:$r('app.string.desktop_ledger_scheduled')})}
      if(turn.prompt){this.note({message:turn.prompt})}
      if(turn.wall<0){this.note({message:$r('app.string.desktop_ledger_unfinished')})}
      else{this.note({message:$r('app.string.desktop_ledger_wall',this.duration(turn.wall))})}
      if(turn.model>0||turn.tools>0||turn.calls>0||turn.first>=0){
        Text(){
          if(turn.model>0){
            Span($r('app.string.desktop_ledger_model',''))
            Span(sessionElapsed(turn.model))
          }
          if(turn.tools>0||turn.calls>0){
            if(turn.model>0){Span(' · ')}
            Span($r('app.plural.desktop_ledger_tools',turn.calls,this.duration(turn.tools),turn.calls))
          }
          if(turn.first>=0){
            if(turn.model>0||turn.tools>0||turn.calls>0){Span(' · ')}
            Span($r('app.string.desktop_ledger_ttft',''))
            Span(sessionElapsed(turn.first))
          }
        }.width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).id('desktop-turn-facts-'+turn.seq)
      }
      this.value({label:$r('app.string.desktop_stats_llm'),value:this.duration(turn.model)})
      this.value({label:$r('app.string.desktop_stats_tool'),value:this.duration(turn.tools)})
      if(turn.first>=0){this.value({label:$r('app.string.desktop_stats_ttft'),value:this.duration(turn.first)})}
      if(turn.speed>0){this.value({label:$r('app.string.desktop_stats_tps'),value:turn.speed.toFixed(1)})}
      this.note({message:$r('app.string.desktop_ledger_input',turn.input.toString())})
      this.value({label:$r('app.string.desktop_stats_output'),value:turn.output.toString()})
      if(turn.hit>=0){this.note({message:$r('app.string.desktop_ledger_hit',turn.hit)})}
      this.value({label:$r('app.string.desktop_stats_context'),value:turn.peak.toString()})
    },(turn:DeskTurn)=>renderKey(turn.seq,turn))
    if(this.older>=0){Button($r('app.string.desktop_load_older'))
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(!this.busy).onClick(()=>{void this.ledger(this.older);})}
  }
  @Builder private directory(){
    this.note({message:$r('app.string.desktop_files_summary')})
    TextInput({text:this.query,placeholder:$r('app.string.desktop_files_search')})
      .id('desktop-file-query').accessibilityText($r('app.string.desktop_files_search'))
      .constraintSize({minHeight:S.MinTouchTarget})
      .onChange((value:string)=>{this.editQuery(value);}).onSubmit(()=>{void this.browse(this.folder,this.query);})
    Button($r('app.string.desktop_files_search')).id('desktop-file-go')
      .backgroundColor($r('app.color.pang_accent')).fontColor($r('app.color.pang_on_accent')).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(!this.busy).onClick(()=>{void this.browse(this.folder,this.query);})
    if(this.searched){Button($r('app.string.desktop_files_back'))
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .onClick(()=>{void this.browse(this.folder);})}
    else if(this.folder){Button($r('app.string.desktop_files_up'))
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .onClick(()=>this.up())}
    this.note({message:this.folder||$r('app.string.desktop_files_root')})
    if(!this.files.length&&!this.busy&&!this.failed&&this.query===this.completedQuery){this.note({message:this.searched?$r('app.string.desktop_files_no_match'):$r('app.string.desktop_files_empty')})}
    ForEach(this.files,(file:DeskFile)=>{
      Text(file.name+(file.folder?'/':file.size<0?'':'  ·  '+file.size+' B')).width('100%').fontSize(T.Body)
        .fontColor(file.folder?$r('app.color.pang_accent'):$r('app.color.pang_text_primary')).padding(S.Md)
        .constraintSize({minHeight:S.MinTouchTarget}).accessibilityText(file.name)
        .onClick(()=>{if(file.folder)void this.browse(file.path);else void this.view(file.path);})
    },(file:DeskFile)=>renderKey(file.path,file))
    if(this.clipped){this.note({message:this.searched?$r('app.string.desktop_files_more_matches'):$r('app.string.desktop_files_truncated')})}
  }
  @Builder private previewImage(source:string,version:number){
    Image(source).objectFit(ImageFit.Contain).width('100%').aspectRatio(0.8)
      .onError(()=>{
        if(this.generation!==version||this.image!==source)return;
        this.image='';this.failed='unreadable';
      })
  }
  @Builder private preview(){
    Button($r('app.string.desktop_files_back'))
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .onClick(()=>this.clear())
    this.note({message:this.selected})
    if(this.image){
      this.previewImage(this.image,this.generation)
      if(this.count){
        Row({space:S.Sm}){
          Button('‹')
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget}).width(S.MinTouchTarget).accessibilityText($r('app.string.doc_previous'))
            .enabled(!this.busy&&this.page>1).onClick(()=>{void this.pdfPage(this.page-1);})
          this.note({message:$r('app.string.desktop_files_pdf_page',this.page)})
          Button('›')
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget}).width(S.MinTouchTarget).accessibilityText($r('app.string.doc_next'))
            .enabled(!this.busy&&this.page<this.count).onClick(()=>{void this.pdfPage(this.page+1);})
        }
      }
    }else if(this.content){
      Text(this.content).fontSize(T.Mono).fontColor($r('app.color.pang_text_primary')).copyOption(CopyOptions.InApp)
    }else if(!this.busy&&!this.failed){this.note({message:$r('app.string.desktop_files_empty_file')})}
    if(this.truncated){this.note({message:$r('app.string.desktop_preview_too_large')})}
    if(this.next>0&&!this.busy&&!this.failed&&!this.truncated){Button($r('app.string.desktop_files_more_lines'))
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(!this.busy).onClick(()=>{void this.view(this.selected,this.next);})}
  }
  @Builder private statistic(item:SessionStatistic){
    Column({space:2}){
      Text(item.value).maxLines(1).minFontSize('12vp').maxFontSize(T.Headline)
        .textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_primary')).id('desktop-stat-'+item.id)
      Text(item.label).maxLines(1).minFontSize('10vp').maxFontSize(T.Caption)
        .textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_tertiary'))
    }.layoutWeight(1).alignItems(HorizontalAlign.Start).padding({left:S.Md,right:S.Xs,top:10,bottom:10})
      .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).accessibilityGroup(true)
  }
  private olderPlugin():boolean{
    const snapshot=this.client?.snapshot();
    return !!snapshot?.online&&/^v?0\./.test(snapshot.server?.version||'')&&
      (!this.features.includes('browse')||!this.features.includes('ledger')||!this.features.includes('context-breakdown'));
  }
  @Builder private tab(mode:string,title:Resource,a11y:Resource){
    Text(title).layoutWeight(1).textAlign(TextAlign.Center).fontSize(T.Footnote)
      .fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .backgroundColor(this.mode===mode||!this.mode&&mode==='team'?$r('app.color.pang_surface_raised'):Color.Transparent)
      .borderRadius(R.Md).accessibilityText(a11y).accessibilitySelected(this.mode===mode||!this.mode&&mode==='team')
      .id('desktop-'+(mode==='browse'?'files':mode)).onClick(()=>this.show(mode))
  }
  build(){
    Column({space:S.Sm}){
      Row({space:S.Sm}){
        this.statistic({id:'time',label:$r('app.string.desktop_stat_time'),value:this.usage.totalMs>0?sessionElapsed(this.usage.totalMs):'—'})
        this.statistic({id:'tokens',label:$r('app.string.desktop_token'),value:sessionTokens(this.usage)})
        this.statistic({id:'hit',label:$r('app.string.desktop_stats_cache_hit_label'),value:cacheHit(this.usage)})
      }.width('100%').alignItems(VerticalAlign.Top)
      if(this.features.includes('browse')||this.features.includes('team')||this.features.includes('context-breakdown')||this.features.includes('ledger')){
        Text($r('app.string.hig_desktop_workbench')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        Row({space:S.Xs}){
          if(this.features.includes('team')){this.tab('team',$r('app.string.hig_desk_team'),$r('app.string.desktop_team_title'))}
          if(this.features.includes('context-breakdown')){this.tab('context',$r('app.string.hig_desk_context'),$r('app.string.desktop_context_title'))}
          if(this.features.includes('ledger')){this.tab('ledger',$r('app.string.hig_desk_timing'),$r('app.string.desktop_ledger_title'))}
          if(this.features.includes('browse')){this.tab('browse',$r('app.string.desktop_files_title'),$r('app.string.desktop_files_title'))}
        }.width('100%').backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md).padding(2)
      }
      if(this.olderPlugin()){this.note({message:$r('app.string.desktop_failure_plugin')})}
      if(this.mode==='browse'){
        if(this.selected){this.preview()}else{this.directory()}
      }
      if(this.mode==='context'){this.contextPanel()}
      if(this.mode==='ledger'){this.turnRows()}
      if(this.busy&&this.mode==='browse'){
        DesktopWait({request:this.generation,onCancel:()=>this.cancelRead()})
      }else if(this.busy){this.note({message:$r('app.string.desktop_loading')})}
      if(this.failed&&this.issue&&!['unreadable','too-large','binary'].includes(this.failed)){
        DesktopFailureDetails({failure:this.issue,code:this.failed})
      }else if(this.failed){
        this.note({message:this.failed==='unreadable'?$r('app.string.desktop_files_unreadable'):this.failed==='binary'?$r('app.string.desktop_files_binary'):this.failed==='too-large'?
          $r('app.string.desktop_preview_too_large'):$r('app.string.desktop_err_request_failed')})
      }
      if(this.selected&&this.next>0&&this.failed&&!this.truncated){
        Button($r('app.string.desktop_retry')).id('desktop-read-retry')
          .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary'))
          .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{void this.view(this.selected,this.next);})
      }
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
}
