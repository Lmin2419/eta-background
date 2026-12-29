import { PersonalReminder,PersonalReminders,ReminderError } from '../../../core/pang/tasks/personalReminders';
import { dateLabel } from '../../../core/pang/tasks/schedule';
import { PangShapes as R,PangSpacing as G,PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';

@Component
export struct PersonalReminderBox{
  service?:PersonalReminders;
  @State private items:PersonalReminder[]=[];
  @State private title:string='';
  @State private when:string=dateLabel(Date.now()+3600000);
  @State private expanded:boolean=false;
  @State private busy:boolean=false;
  @State private listLoaded:boolean=false;
  onWarning:(message:ResourceStr)=>void=()=>{};
  @State private confirming:boolean=false;
  @State private removing:boolean=false;
  @State private pending:PersonalReminder={id:-1,title:'',when:0};
  aboutToAppear():void{void this.refresh();}
  private async read():Promise<void>{
    this.onWarning('');
    try{this.items=await this.service?.list()||[];this.listLoaded=true;}
    catch(_){this.listLoaded=false;this.onWarning($r('app.string.port_reminder_read'));}
  }
  private async refresh():Promise<void>{
    if(this.busy)return;
    this.busy=true;
    try{await this.read();}
    finally{this.busy=false;}
  }
  private edit(expanded:boolean):void{
    this.title='';this.when=dateLabel(Date.now()+3600000);this.onWarning('');this.expanded=expanded;
  }
  private failure(cause:Error):ResourceStr{
    if(cause instanceof ReminderError){
      switch(cause.reason){
        case 'title':return $r('app.string.pang_reminder_invalid_title');
        case 'time':return $r('app.string.pang_reminder_invalid_time');
        case 'past':return $r('app.string.pang_reminder_past');
        case 'service':return $r('app.string.pang_schedule_notification_service');
        case 'disabled':return $r('app.string.pang_reminder_disabled');
      }
    }
    return $r('app.string.pang_reminder_rejected');
  }
  private review(row?:PersonalReminder):void{
    if(!this.service||this.busy||this.confirming)return;
    this.onWarning('');
    try{
      this.pending=row||this.service.prepare(this.title,this.when);
      this.removing=!!row;
      this.confirming=true;
    }catch(e){this.onWarning(this.failure(e as Error));}
  }
  private async commit():Promise<void>{
    if(!this.service||this.busy||!this.confirming)return;
    this.busy=true;
    try{
      if(this.removing)await this.service.cancel(this.pending);
      else{
        await this.service.create(this.pending.title,dateLabel(this.pending.when));
        this.listLoaded=false;
        this.edit(false);
      }
      await this.read();
    }catch(e){this.onWarning(this.removing?$r('app.string.port_reminder_retry'):this.failure(e as Error));}
    finally{this.confirming=false;this.busy=false;}
  }
  @Builder private confirmation(){
    Column({space:G.Md}){
      Text(this.removing?$r('app.string.port_reminder_cancel'):$r('app.string.port_reminder_create'))
        .fontSize(T.Title3).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).id('reminder-review')
      Text(this.pending.title).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%').id('reminder-review-title')
      Text(dateLabel(this.pending.when)).fontSize(T.Callout).fontColor($r('app.color.pang_text_secondary')).width('100%')
      MiuixDialogActions({
        confirmId:'reminder-confirm',cancelId:'reminder-dismiss',destructive:this.removing,
        cancelEnabled:!this.busy,confirmEnabled:!this.busy,
        onCancel:()=>{this.confirming=false;},onConfirm:()=>{void this.commit();}
      })
    }.width('100%').padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Lg})
  }
  @Builder private item(row:PersonalReminder){
    Row({space:G.Sm}){
      Column({space:G.Xs}){
        Text(row.title).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).width('100%')
        Text(dateLabel(row.when)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      }.layoutWeight(1)
      Button($r('app.string.port_cancel')).fontColor($r('app.color.miuix_error')).backgroundColor(Color.Transparent)
        .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).fontSize(T.Subhead)
        .id('reminder-cancel-'+String(row.id)).accessibilityText($r('app.string.pang_reminder_cancel_named',row.title))
        .enabled(!this.busy).onClick(()=>this.review(row))
    }.width('100%')
  }
  @Builder private editor(){
    TextInput({text:this.title,placeholder:$r('app.string.port_reminder_text')})
      .id('reminder-title').accessibilityText($r('app.string.port_reminder_text')).constraintSize({minHeight:G.MinTouchTarget})
      .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).borderRadius(R.Sm)
      .onChange((v:string)=>{this.title=v;this.onWarning('');})
    TextInput({text:this.when,placeholder:'YYYY-MM-DD HH:mm'})
      .id('reminder-time').accessibilityText($r('app.string.pang_reminder_time')).constraintSize({minHeight:G.MinTouchTarget})
      .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).borderRadius(R.Sm)
      .onChange((v:string)=>{this.when=v;this.onWarning('');})
    Text($r('app.string.port_reminder_privacy'))
      .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
    Button($r('app.string.port_reminder_set')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
      .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).id('reminder-save').width('100%').enabled(!this.busy&&this.title.trim().length>0)
      .onClick(()=>this.review())
  }
  build(){
    Column({space:G.Sm}){
      Row(){
        Text($r('app.string.port_reminders')).layoutWeight(1).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_refresh')).width(G.Xxl).height(G.Xxl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
        }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
          .id('reminder-refresh').accessibilityText($r('app.string.pang_reminder_refresh')).enabled(!this.busy)
          .onClick(()=>{void this.refresh();})
        Button(this.expanded?$r('app.string.action_cancel'):$r('app.string.port_add')).fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget})
          .fontSize(T.Subhead).id('reminder-new').accessibilityText(this.expanded?$r('app.string.action_cancel'):$r('app.string.port_reminder_create'))
          .enabled(!this.busy).onClick(()=>this.edit(!this.expanded))
      }.width('100%')
      if(this.expanded){this.editor()}
      if(!this.items.length&&this.listLoaded&&!this.expanded){
        Text($r('app.string.port_reminders_empty')).id('reminder-empty').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      }
      ForEach(this.items,(row:PersonalReminder)=>{this.item(row)},(row:PersonalReminder)=>renderKey(String(row.id),row))
    }.padding(G.Lg).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
      .bindSheet($$this.confirming,this.confirmation,{
        height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface'),
        keyboardAvoidMode:SheetKeyboardAvoidMode.TRANSLATE_AND_SCROLL,
        onWillDismiss:(action:DismissSheetAction)=>{if(!this.busy)action.dismiss();}
      })
  }
}
