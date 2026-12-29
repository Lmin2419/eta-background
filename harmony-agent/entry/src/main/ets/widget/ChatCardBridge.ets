import { preferences } from '@kit.ArkData';
import { formBindingData,formProvider,formInfo } from '@kit.FormKit';
import { common,shortcutManager } from '@kit.AbilityKit';
import { ConversationRepository } from '../core/conversations';
import { WidgetState } from '../core/pang/shell/chatWidget';

const CARD_STORE='pang_chat_card';
function binding(snapshot:WidgetState,voice:boolean,dimension:number):formBindingData.FormBindingData{
  const chats=snapshot.recent;
  return formBindingData.createFormBindingData({
    large:dimension===formInfo.FormDimension.Dimension_4_4,active:snapshot.active,task:snapshot.task,voice,
    taskTitle:snapshot.taskTitle||'',finished:snapshot.finished||'',needsSetup:!!snapshot.needsSetup,
    step:snapshot.step||0,total:snapshot.total||0,
    firstId:chats[0]?.id||'',firstTitle:chats[0]?.title||'',
    secondId:chats[1]?.id||'',secondTitle:chats[1]?.title||'',
    thirdId:chats[2]?.id||'',thirdTitle:chats[2]?.title||''
  });
}
export function cachedCard(context:common.Context,dimension:number):formBindingData.FormBindingData{
  try{
    const data=preferences.getPreferencesSync(context,{name:CARD_STORE});
    const state=JSON.parse(String(data.getSync('state',''))) as WidgetState;
    return binding(state,data.getSync('voice',false)===true,dimension);
  }catch(_){return binding({active:0,task:'',recent:[]},false,dimension);}
}

export class ChatCardPublisher {
  private revision:number=-1;
  private visible:boolean|undefined=undefined;
  private timer:number=-1;
  private configured:boolean=false;
  private running:boolean=false;
  private committed:string='';
  private pending:Promise<void>=Promise.resolve();
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  refresh(chats:ConversationRepository,active:(id:string)=>boolean,voice:boolean,configured:boolean,running:boolean):void{
    if(chats.contentRevision===this.revision&&this.visible===voice&&this.configured===configured&&this.running===running)return;
    this.configured=configured;this.running=running;
    this.revision=chats.contentRevision;
    if(this.visible!==voice){
      this.visible=voice;
      try{void shortcutManager.setShortcutVisibleForSelf('voice',voice).catch(()=>{});}catch(_){}
    }
    if(this.timer!==-1)return;
    this.timer=setTimeout(()=>{
      this.timer=-1;
      const state=chats.widgetState(active,this.configured);
      this.pending=this.pending.then(()=>this.publish(state,!!this.visible)).catch(()=>{this.committed='';});
    },180);
  }
  private async publish(state:WidgetState,voice:boolean):Promise<void>{
    const raw=JSON.stringify(state),stamp=String(voice)+raw;
    if(this.committed===stamp)return;
    const store=preferences.getPreferencesSync(this.context,{name:CARD_STORE});
    store.putSync('state',raw);store.putSync('voice',voice);
    await store.flush();
    const cards=await formProvider.getPublishedRunningFormInfos();
    for(const card of cards){
      if(card.formName==='PangChat')await formProvider.updateForm(card.formId,binding(state,voice,card.dimension));
    }
    this.committed=stamp;
  }
}
