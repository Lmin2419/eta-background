import { PersonalReminder,PersonalReminders } from '../../../core/pang/tasks/personalReminders';
import { dateLabel } from '../../../core/pang/tasks/schedule';
import { PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';

@Component
export struct PersonalReminderBox{
  service?:PersonalReminders;
  @State private items:PersonalReminder[]=[];
  @State private title:string='';
  @State private when:string=dateLabel(Date.now()+3600000);
  @State private expanded:boolean=false;
  @State private busy:boolean=false;
  @State private error:ResourceStr='';
  aboutToAppear():void{void this.refresh();}
  private async refresh():Promise<void>{
    this.error='';
    try{this.items=await this.service?.list()||[];}
    catch(_){this.error=$r('app.string.port_reminder_read');}
  }
  private async save():Promise<void>{
    if(!this.service||this.busy)return;
    this.busy=true;
    try{
      await this.service.create(this.title,this.when);
      this.title='';this.expanded=false;this.when=dateLabel(Date.now()+3600000);await this.refresh();
    }catch(e){this.error=(e as Error).message;}
    finally{this.busy=false;}
  }
  private async remove(item:PersonalReminder):Promise<void>{
    if(!this.service||this.busy)return;
    this.busy=true;
    try{await this.service.cancel(item);await this.refresh();}
    catch(_){this.error=$r('app.string.port_reminder_retry');}
    finally{this.busy=false;}
  }
  private confirm(item:PersonalReminder):void{
    this.getUIContext().showAlertDialog({title:$r('app.string.port_reminder_cancel'),message:item.title+'\n'+dateLabel(item.when),
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_confirm'),action:()=>{void this.remove(item);}}});
  }
  @Builder private item(row:PersonalReminder){
    Row({space:8}){
      Column({space:5}){
        Text(row.title).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).width('100%')
        Text(dateLabel(row.when)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      }.layoutWeight(1)
      Button($r('app.string.port_cancel')).fontColor($r('app.color.miuix_error')).backgroundColor(Color.Transparent)
        .enabled(!this.busy).onClick(()=>this.confirm(row))
    }.width('100%')
  }
  build(){
    Column({space:10}){
      Row(){
        Text($r('app.string.port_reminders')).layoutWeight(1).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        Button($r('app.string.port_refresh')).fontSize(T.Subhead).fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent)
          .enabled(!this.busy).onClick(()=>{void this.refresh();})
        Button(this.expanded?$r('app.string.action_cancel'):$r('app.string.port_add')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).fontSize(T.Subhead).id('reminder-new')
          .enabled(!this.busy).onClick(()=>{this.expanded=!this.expanded;this.error='';})
      }.width('100%')
      if(this.expanded){
        TextInput({text:this.title,placeholder:$r('app.string.port_reminder_text')}).maxLength(120).id('reminder-title').onChange((v:string)=>{this.title=v;})
        TextInput({text:this.when,placeholder:'YYYY-MM-DD HH:mm'}).id('reminder-time').onChange((v:string)=>{this.when=v;})
        Text($r('app.string.port_reminder_privacy'))
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
        Button($r('app.string.port_reminder_set')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).constraintSize({minHeight:48,minWidth:48}).id('reminder-save').width('100%').enabled(!this.busy&&this.title.trim().length>0)
          .onClick(()=>{void this.save();})
      }
      if(this.error){Text(this.error).fontSize(T.Subhead).fontColor($r('app.color.miuix_error')).width('100%')}
      if(!this.items.length&&!this.error&&!this.expanded){
        Text($r('app.string.port_reminders_empty')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      }
      ForEach(this.items,(row:PersonalReminder)=>{this.item(row)},(row:PersonalReminder)=>renderKey(String(row.id),row))
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
  }
}
