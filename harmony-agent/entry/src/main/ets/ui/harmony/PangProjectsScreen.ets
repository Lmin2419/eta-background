// Local PANG theme projects: explicit organization only, never workspace or model binding.
import { ConversationDocument } from '../../core/conversations';
import { LocalProjectSummary, LocalProjectConversation, localProjectSummaries, localProjectConversations } from '../../core/eta/presentation/localProjects';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

@Component
export struct PangProjectsScreen {
  readSnapshot: () => ConversationDocument | null = () => null;
  onCreate: (name:string) => Promise<boolean> = async (_name:string) => false;
  onRename: (id:string,name:string) => Promise<boolean> = async (_id:string,_name:string) => false;
  onMove: (id:string,projectId:string|null) => Promise<boolean> = async (_id:string,_projectId:string|null) => false;
  onOpenSource: (id:string) => Promise<boolean> = async (_id:string) => false;
  onBack: () => void = () => {};
  @State private items:LocalProjectSummary[]=[];
  @State private chats:LocalProjectConversation[]=[];
  @State private selected:string='';
  @State private query:string='';
  @State private name:string='';
  @State private available:boolean=false;
  @State private busy:boolean=false;
  @State private failed:boolean=false;
  private generation:number=0;

  aboutToAppear():void {this.generation++;this.busy=false;this.refresh();}
  aboutToDisappear():void {this.generation++;this.items=[];this.chats=[];this.name='';this.query='';}
  private refresh():void {
    const document=this.readSnapshot();
    this.available=document!==null;this.items=document?localProjectSummaries(document):[];
    if(!this.items.some(item=>item.id===this.selected)){this.selected='';this.name='';}
    this.chats=document&&this.selected?localProjectConversations(document,this.selected):[];
  }
  private select(item:LocalProjectSummary):void {this.selected=item.id;this.name=item.name;this.failed=false;this.refresh();}
  private back():void {
    if(this.selected){this.selected='';this.name='';this.failed=false;this.refresh();} else this.onBack();
  }
  private visible():LocalProjectSummary[] {
    const term=this.query.trim().toLocaleLowerCase();return this.items.filter(item=>!term||item.name.toLocaleLowerCase().includes(term));
  }
  private projectName(id:string|null):ResourceStr {
    return this.items.find(item=>item.id===id)?.name||$r('app.string.pang_project_unassigned');
  }
  private async perform(action:()=>Promise<boolean>,clearName:boolean=false):Promise<void>{
    if(this.busy||!this.available)return;const generation=this.generation;
    this.busy=true;this.failed=false;
    try{
      const success=await action();if(generation!==this.generation)return;
      this.failed=!success;
      if(success){if(clearName)this.name='';this.refresh();}
    }catch(_){if(generation===this.generation)this.failed=true;}
    finally{if(generation===this.generation)this.busy=false;}
  }
  @Builder private action(label:Resource,enabled:boolean,action:()=>void){
    Button(label).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_raised'))
      .borderRadius(R.Md).constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget}).enabled(enabled&&!this.busy).onClick(action)
  }
  @Builder private nameInput(){
    TextInput({placeholder:$r('app.string.pang_project_name'),text:this.name}).fontSize(T.Body)
      .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface')).constraintSize({minHeight:S.MinTouchTarget})
      .borderRadius(R.Lg).maxLength(80).enabled(!this.busy).onChange((value:string)=>{this.name=value})
  }
  @Builder private projectRow(item:LocalProjectSummary){
    Button({type:ButtonType.Normal}){
      Column({space:S.Xs}){
        Text(item.name).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).width('100%')
        Text($r('app.string.pang_project_count',item.conversationCount)).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      }.width('100%').alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({minHeight:S.RowMinHeight}).padding(S.Lg).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
      .enabled(!this.busy).onClick(()=>this.select(item))
  }
  @Builder private chatRow(item:LocalProjectConversation,inProject:boolean){
    Column({space:S.Sm}){
      Text(item.title).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
      Text(this.projectName(item.projectId)).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      if(inProject){
        this.action($r('app.string.pang_project_open'),true,()=>{void this.perform(()=>this.onOpenSource(item.id));})
        this.action($r('app.string.pang_project_move_out'),!item.running,()=>{void this.perform(()=>this.onMove(item.id,null));})
      }else{
        this.action($r('app.string.pang_project_move_in'),!item.running,()=>{void this.perform(()=>this.onMove(item.id,this.selected));})
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
  }
  @Builder private content(){
    Column({space:S.Md}){
      Text($r('app.string.pang_project_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      if(this.failed){Text($r('app.string.pang_project_failed')).fontSize(T.Body).fontColor($r('app.color.pang_danger'))}
      if(!this.available){
        Text($r('app.string.pang_project_unavailable')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      }else if(!this.selected){
        this.nameInput()
        // Keep the observable name read inside the Button's own update closure.
        // A primitive enabled argument to @Builder is evaluated only on first branch render.
        Button($r('app.string.pang_project_create')).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Md)
          .constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget})
          .enabled(this.name.trim().length>0&&!this.busy)
          .onClick(()=>{if(this.name.trim().length>0&&!this.busy){void this.perform(()=>this.onCreate(this.name),true);}})
        TextInput({placeholder:$r('app.string.pang_project_search'),text:this.query}).fontSize(T.Body)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface')).constraintSize({minHeight:S.MinTouchTarget})
          .borderRadius(R.Lg).onChange((value:string)=>{this.query=value})
        if(this.visible().length===0){Text($r('app.string.pang_project_empty')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))}
        ForEach(this.visible(),(item:LocalProjectSummary)=>{this.projectRow(item)},(item:LocalProjectSummary)=>JSON.stringify(item))
      }else{
        Text(this.projectName(this.selected)).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        this.nameInput()
        // Keep the observable name read inside the Button's own update closure.
        // A primitive enabled argument to @Builder is evaluated only on first branch render.
        Button($r('app.string.pang_project_rename')).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Md)
          .constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget})
          .enabled(this.name.trim().length>0&&!this.busy)
          .onClick(()=>{if(this.name.trim().length>0&&!this.busy){void this.perform(()=>this.onRename(this.selected,this.name));}})
        Text($r('app.string.pang_project_members')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        if(!this.chats.some(item=>item.projectId===this.selected)){Text($r('app.string.pang_project_no_members')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
        ForEach(this.chats.filter(item=>item.projectId===this.selected),(item:LocalProjectConversation)=>{this.chatRow(item,true)},(item:LocalProjectConversation)=>JSON.stringify(item))
        Text($r('app.string.pang_project_other')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        ForEach(this.chats.filter(item=>item.projectId!==this.selected),(item:LocalProjectConversation)=>{this.chatRow(item,false)},(item:LocalProjectConversation)=>JSON.stringify(item))
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
  }
  build(){MiuixScaffoldPage({title:$r('app.string.pang_project_title'),alignContentTop:true,onBack:():void=>{this.back();},content:():void=>{this.content();}})}
}
