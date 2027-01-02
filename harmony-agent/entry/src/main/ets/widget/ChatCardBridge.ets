import { preferences } from '@kit.ArkData';
import { formBindingData,formProvider,formInfo } from '@kit.FormKit';
import { common,shortcutManager } from '@kit.AbilityKit';
import { ConversationRepository } from '../core/conversations';
import { readCachedWidget,WidgetState } from '../core/pang/shell/chatWidget';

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
    const state=readCachedWidget(String(data.getSync('state','')));
    if(state)return binding(state,data.getSync('voice',false)===true,dimension);
  }catch(_){}
  return binding({active:0,task:'',recent:[]},false,dimension);
}

export class ChatCardPublisher {
  private revision:number=-1;
  private visible:boolean|undefined=undefined;
  private timer:number=-1;
  private configured:boolean=false;
  private running:boolean=false;
  private committed:string='';
  private shortcutRetry:boolean=false;
  private shortcutPending:Promise<void>=Promise.resolve();
  private cardRetry:boolean=false;
  private pending:Promise<void>=Promise.resolve();
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  refresh(chats:ConversationRepository,active:(id:string)=>boolean,voice:boolean,configured:boolean,running:boolean):void{
    const changed=chats.contentRevision!==this.revision||this.visible!==voice||this.configured!==configured||this.running!==running;
    if(this.visible!==voice||this.shortcutRetry){
      this.visible=voice;
      this.shortcutRetry=false;
      this.shortcutPending=this.shortcutPending.then(async()=>{
        if(this.visible===voice)await shortcutManager.setShortcutVisibleForSelf('voice',voice);
      }).catch(()=>{if(this.visible===voice)this.shortcutRetry=true;});
    }
    if(!changed&&!this.cardRetry)return;
    this.cardRetry=false;
    this.configured=configured;this.running=running;
    this.revision=chats.contentRevision;
    if(this.timer!==-1)return;
    this.timer=setTimeout(()=>{
      this.timer=-1;
      const state=chats.widgetState(active,this.configured);
      const enabled=!!this.visible;
      this.pending=this.pending.then(()=>this.publish(state,enabled)).catch(()=>{
        this.committed='';
        this.cardRetry=true;
      });
    },180);
  }
  private async publish(state:WidgetState,voice:boolean):Promise<void>{
    const raw=JSON.stringify(state),stamp=String(voice)+raw;
    if(this.committed===stamp)return;
    const store=await preferences.getPreferences(this.context,{name:CARD_STORE});
    await store.put('state',raw);await store.put('voice',voice);
    await store.flush();
    const cards=await formProvider.getPublishedRunningFormInfos();
    let failed=false;
    for(const card of cards){
      if(!card||card.formName!=='PangChat'||!card.formId)continue;
      try{await formProvider.updateForm(card.formId,binding(state,voice,card.dimension));}
      catch(_){failed=true;}
    }
    // Retry on the next app change, without a background timer or blocking other cards.
    this.cardRetry=failed;
    this.committed=failed?'':stamp;
  }
}
