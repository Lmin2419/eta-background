import { LocalRole, PangLocalRoleRepository, validLocalRoleDraft } from '../../core/role/localRoleLibrary';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

@Component
export struct PangLocalRoleScreen {
  repository:PangLocalRoleRepository|null=null;
  onBack:()=>void=()=>{};
  @State private records:LocalRole[]=[];
  @State private selected:LocalRole|null=null;
  @State private editing:boolean=false;
  @State private name:string='';
  @State private description:string='';
  @State private busy:boolean=false;
  @State private available:boolean=false;
  @State private confirmingDelete:boolean=false;
  @State private notice:Resource|null=null;
  private generation:number=0;

  aboutToAppear():void {this.generation++;void this.load();}
  aboutToDisappear():void {
    this.generation++;this.records=[];this.selected=null;this.name='';this.description='';
    this.editing=false;this.confirmingDelete=false;this.available=false;this.notice=null;this.busy=false;
  }
  private async load():Promise<void>{
    if(this.busy)return;
    const repository=this.repository,token=this.generation;
    this.busy=true;this.notice=null;this.available=false;
    try{
      if(!repository)throw Error('not available');
      const records=await repository.list();
      if(token!==this.generation)return;
      this.records=records;this.available=true;
    }catch(_){if(token===this.generation)this.notice=$r('app.string.pang_role_unavailable');}
    finally{if(token===this.generation)this.busy=false;}
  }
  private startEdit(record:LocalRole|null):void{
    if(!this.available||this.busy)return;
    this.selected=record?{id:record.id,name:record.name,description:record.description}:null;
    this.name=record?.name??'';this.description=record?.description??'';
    this.confirmingDelete=false;this.editing=true;this.notice=null;
  }
  private cancelEdit():void{
    if(this.busy)return;
    this.name='';this.description='';this.editing=false;this.notice=null;
  }
  private back():void{
    if(this.busy)return;
    if(this.confirmingDelete){this.confirmingDelete=false;return;}
    if(this.editing){this.cancelEdit();return;}
    if(this.selected){this.selected=null;this.notice=null;return;}
    this.onBack();
  }
  private async save():Promise<void>{
    if(this.busy||!this.repository||!this.editing||!validLocalRoleDraft({name:this.name,description:this.description}))return;
    const token=this.generation;
    this.busy=true;this.notice=null;
    try{
      const saved=await this.repository.save({name:this.name,description:this.description},this.selected);
      if(token!==this.generation)return;
      this.records=saved.records;this.selected=saved.record;this.name='';this.description='';this.editing=false;
      this.notice=$r('app.string.pang_role_saved');
    }catch(_){if(token===this.generation)this.notice=$r('app.string.pang_role_failed');}
    finally{if(token===this.generation)this.busy=false;}
  }
  private async remove():Promise<void>{
    if(!this.confirmingDelete||this.busy||!this.selected||!this.repository)return;
    const token=this.generation;
    this.busy=true;this.notice=null;
    try{
      const records=await this.repository.remove(this.selected,true);
      if(token!==this.generation)return;
      this.records=records;this.selected=null;this.confirmingDelete=false;
      this.notice=$r('app.string.pang_role_removed');
    }catch(_){if(token===this.generation)this.notice=$r('app.string.pang_role_failed');}
    finally{if(token===this.generation)this.busy=false;}
  }
  @Builder private button(label:Resource,action:()=>void,primary:boolean,enabled:boolean,destructive:boolean=false){
    Button({type:ButtonType.Normal}){
      Text(label).fontSize(T.Body).fontColor(primary?$r('app.color.pang_on_primary_button'):destructive?$r('app.color.pang_danger'):$r('app.color.pang_text_primary'))
    }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Md)
      .backgroundColor(primary?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_raised'))
      .enabled(enabled).opacity(enabled?1:0.5).onClick(action)
  }
  @Builder private item(record:LocalRole){
    Button({type:ButtonType.Normal}){
      Column({space:S.Xs}){
        Text(record.name).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
        if(record.description){Text(record.description).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})}
      }.width('100%').alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).padding(S.Lg).borderRadius(R.Lg)
      .backgroundColor($r('app.color.pang_surface')).enabled(!this.busy).onClick(()=>{this.selected={id:record.id,name:record.name,description:record.description};this.notice=null;})
  }
  @Builder private editor(){
    Text($r('app.string.pang_role_name')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
    TextInput({placeholder:$r('app.string.pang_role_name'),text:this.name})
      .id('pang-role-name').fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
      .constraintSize({minHeight:S.MinTouchTarget}).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md)
      .maxLength(80).enabled(!this.busy).onChange((value:string)=>{this.name=value;})
    Text($r('app.string.pang_role_description')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
    TextArea({placeholder:$r('app.string.pang_role_description'),text:this.description})
      .id('pang-role-description').fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
      .constraintSize({minHeight:160}).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md)
      .maxLength(2000).enabled(!this.busy).onChange((value:string)=>{this.description=value;})
    // Read editor state from the actual Button, not a value captured by a
    // nested @Builder argument. Previewer proved the captured Boolean stayed
    // disabled after both fields changed. The save() guard remains identical.
    Button({type:ButtonType.Normal}){
      Text($r('app.string.pang_role_save')).fontSize(T.Body).fontColor($r('app.color.pang_on_primary_button'))
    }.id('pang-role-save').width('100%').constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Md)
      .backgroundColor($r('app.color.pang_primary_button'))
      .enabled(!this.busy&&validLocalRoleDraft({name:this.name,description:this.description}))
      .opacity(!this.busy&&validLocalRoleDraft({name:this.name,description:this.description})?1:0.5)
      .onClick(()=>{void this.save();})
    this.button($r('app.string.pang_role_cancel'),():void=>{this.cancelEdit();},false,!this.busy)
  }
  @Builder private detail(){
    if(this.selected){
      Column({space:S.Sm}){
        Text(this.selected.name).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
        if(this.selected.description){Text(this.selected.description).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')}
        else{Text($r('app.string.pang_role_no_description')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')}
      }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      if(this.confirmingDelete){
        Column({space:S.Md}){
          Text($r('app.string.pang_role_delete_confirm')).fontSize(T.Body).fontWeight(FontWeight.Medium).width('100%')
            .fontColor($r('app.color.pang_text_primary'))
          Text(this.selected.name).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
          this.button($r('app.string.pang_role_cancel_delete'),():void=>{this.confirmingDelete=false;},false,!this.busy)
          this.button($r('app.string.pang_role_confirm_delete'),():void=>{void this.remove();},false,!this.busy,true)
        }.width('100%').padding(S.Md).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
      }else{
        this.button($r('app.string.pang_role_edit'),():void=>{this.startEdit(this.selected);},true,!this.busy)
        this.button($r('app.string.pang_role_delete'),():void=>{this.confirmingDelete=true;this.notice=null;},false,!this.busy,true)
        this.button($r('app.string.pang_role_list'),():void=>{this.selected=null;this.notice=null;},false,!this.busy)
      }
    }
  }
  @Builder private content(){
    Column({space:S.Md}){
      Text($r('app.string.pang_role_scope')).width('100%').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      if(this.notice){Text(this.notice).width('100%').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      if(!this.available){
        this.button($r('app.string.pang_role_retry'),():void=>{void this.load();},false,!this.busy)
      }else if(this.editing){this.editor()}
      else if(this.selected){this.detail()}
      else{
        this.button($r('app.string.pang_role_create'),():void=>{this.startEdit(null);},true,!this.busy)
        if(!this.records.length){Text($r('app.string.pang_role_empty')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).width('100%')}
        ForEach(this.records,(record:LocalRole)=>{this.item(record)},(record:LocalRole)=>record.id)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.pang_role_title'),alignContentTop:true,content:():void=>{this.content();},onBack:():void=>{this.back();}})
  }
}
