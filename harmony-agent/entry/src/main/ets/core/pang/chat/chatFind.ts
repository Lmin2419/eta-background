// Ported from ui/components/ChatFind.kt and data/repository/ConversationSearchRepository.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Conversation } from '../../conversations';

const PAGE=40;
interface Hit {id:string;offset:number}
export interface ChatFindView {
  query:string;current:number;size:number;more:boolean;loading:boolean;failed:boolean;
  target:string;sequence:number;
}
export function emptyChatFind():ChatFindView{
  return {query:'',current:0,size:0,more:false,loading:false,failed:false,target:'',sequence:0};
}
/** Session-local, newest first. Hits hold opaque row IDs and offsets only.
 * The next page is loaded on demand and the source includes older turns. */
export class ChatFindSession{
  private view:ChatFindView=emptyChatFind();
  private hits:Hit[]=[];
  private limit=PAGE;
  private timer?:ReturnType<typeof setTimeout>;
  private generation=0;
  private revision=-1;
  constructor(readonly owner:string,private read:()=>Conversation|undefined,
    private reveal:(turns:number)=>void,private publish:()=>void){}
  snapshot():ChatFindView{return {...this.view};}
  close():void{clearTimeout(this.timer);this.generation++;this.hits=[];this.view=emptyChatFind();}
  edit(value:string):void{
    this.close();this.limit=PAGE;this.view.query=value;this.schedule();this.publish();
  }
  /** A row can disappear while a frame is pending. A stale scroll must not cancel the next result. */
  unavailable(target:string,sequence:number):boolean{
    if(!target||this.view.target!==target||this.view.sequence!==sequence||this.view.loading)return false;
    this.view.target='';this.view.failed=true;this.publish();return true;
  }
  retry():void{this.schedule();this.publish();}
  invalidate(revision:number):void{
    if(this.revision===revision)return;
    this.revision=revision;
    if(this.view.query.trim()&&!this.view.loading)this.schedule();
  }
  private schedule():void{
    clearTimeout(this.timer);
    const generation=++this.generation,query=this.view.query.trim().toLowerCase();
    this.view.failed=false;this.view.loading=!!query;
    if(!query)return;
    this.timer=setTimeout(()=>{
      if(this.generation!==generation)return;
      try{
        const conversation=this.read();
        if(!conversation||conversation.id!==this.owner)throw Error('CHAT_CHANGED');
        const hits:Hit[]=[],turns=conversation.turns;
        for(let i=turns.length-1;i>=0&&hits.length<=this.limit;i--){
          const t=turns[i],offset=turns.length-i;
          if(!t.deletedAssistant&&t.reply.toLowerCase().includes(query))hits.push({id:t.id+'-assistant',offset});
          if(!t.deletedUser&&t.request.toLowerCase().includes(query))hits.push({id:t.id+'-user',offset});
        }
        this.view.more=hits.length>this.limit;
        this.hits=hits.slice(0,this.limit);
        this.view.size=this.hits.length;
        this.view.current=Math.min(Math.max(0,this.hits.length-1),this.view.current);
        this.view.loading=false;
        const hit=this.hits[this.view.current];
        if(hit?.id!==this.view.target)this.show();
      }catch(_){this.view.loading=false;this.view.failed=true;}
      this.publish();
    },180);
  }
  private show():void{
    const hit=this.hits[this.view.current];
    this.view.target=hit?.id||'';this.view.sequence++;
    if(hit)this.reveal(hit.offset);
  }
  move(step:number):void{
    if(!this.hits.length||this.view.loading)return;
    if(step>0&&this.view.more&&this.view.current===this.hits.length-1){
      this.limit+=PAGE;this.view.current++;this.schedule();
    }else{
      this.view.current=(this.view.current+(step>0?1:-1)+this.hits.length)%this.hits.length;
      this.show();
    }
    this.publish();
  }
}
