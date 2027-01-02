// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface ScreenQuestionPreferences { enabled:boolean; ignored:number; hinted:boolean }
export type ShotPrompt='hint'|'ask'|'';
export function shotPreferences(enabled:boolean=true,ignored:number=0,hinted:boolean=false):ScreenQuestionPreferences{
  const count=Number.isInteger(ignored)&&ignored>=0?ignored:0;
  return {enabled:enabled&&count<5,ignored:count,hinted};
}
/** Events never contain image data. The only route to a picker is explicit accept. */
export class ScreenQuestion49{
  private epoch=0;
  private prompt:ShotPrompt='';
  private timer:ReturnType<typeof setTimeout>|undefined;
  private revision=0;
  private durable:ScreenQuestionPreferences;
  private switching=false;
  onCommit?:(enabled:boolean,ok:boolean)=>void;
  constructor(private settings:ScreenQuestionPreferences,
    private save:(next:ScreenQuestionPreferences)=>boolean|void|Promise<void>,private update:(next:ShotPrompt)=>void,
    private schedule:(f:()=>void,delay:number)=>ReturnType<typeof setTimeout>=setTimeout){
    this.durable=settings;
  }
  get enabled():boolean{return this.settings.enabled;}
  // Calls are submitted immediately to the shared storage queue, including on
  // page exit. Only the most recent intent may publish a switch value.
  private async commit(next:ScreenQuestionPreferences):Promise<void>{
    const revision=++this.revision;
    this.settings=next;
    let ok=false;
    try{
      const result=this.save(next);
      if(result instanceof Promise)await result;
      ok=result!==false;
    }catch(_){}
    if(ok)this.durable=next;
    if(revision!==this.revision)return;
    this.switching=false;
    if(!ok)this.settings=this.durable;
    this.onCommit?.(this.settings.enabled,ok);
  }
  configure(on:boolean):Promise<void>{
    this.dismiss();this.switching=true;
    return this.commit(shotPreferences(on,0,this.settings.hinted));
  }
  show(eligible:boolean):void{
    if(!eligible||this.switching||!this.settings.enabled||this.settings.ignored>=5)return;
    this.dismiss();
    const token=this.epoch;
    const prompt=this.settings.hinted?'ask':'hint';
    if(!this.settings.hinted)void this.commit({...this.settings,hinted:true});
    this.prompt=prompt;
    this.update(prompt);
    this.timer=this.schedule(()=>{
      if(this.epoch!==token||!this.prompt)return;
      this.dismiss();
      const ignored=this.settings.ignored+1;
      void this.commit(shotPreferences(this.settings.enabled,ignored,true));
    },5000);
  }
  dismiss():void{
    this.epoch++;
    if(this.timer!==undefined)clearTimeout(this.timer);
    this.timer=undefined;
    if(this.prompt){this.prompt='';this.update('');}
  }
  accept():boolean{
    if(!this.prompt)return false;
    this.dismiss();
    void this.commit(shotPreferences(true,0,true));
    return true;
  }
}

export type ShotFault=''|'read'|'write';
export interface ShotStorage49 {
  read():Promise<ScreenQuestionPreferences>;
  save(next:ScreenQuestionPreferences):Promise<void>;
  configure(on:boolean):Promise<ScreenQuestionPreferences>;
}

/** One mounted pill. Storage outlives it, callbacks and timers do not. */
export class ScreenQuestionOwner49{
  private revision=0;
  private closed=false;
  model?:ScreenQuestion49;
  constructor(private prefs:ShotStorage49|undefined,private publish:(enabled:boolean,error:ShotFault)=>void,
    private prompt:(value:ShotPrompt)=>void){}
  start(initial:boolean):Promise<void>{return this.restore(initial,false);}
  async toggle(on:boolean):Promise<void>{
    if(this.closed)return;
    if(!this.model)await this.restore(on,true);
    else if(this.model.enabled!==on)await this.model.configure(on);
  }
  private async restore(on:boolean,save:boolean):Promise<void>{
    const revision=++this.revision,prefs=this.prefs;
    let settings=shotPreferences(on),error:ShotFault='';
    if(prefs){
      try{settings=save?await prefs.configure(on):await prefs.read();}
      catch(_){
        settings=shotPreferences(false);
        error=save?'write':'read';
        if(save&&this.revision===revision){
          try{settings=await prefs.read();}catch(_){}
        }
      }
    }
    if(this.closed||revision!==this.revision)return;
    const model=new ScreenQuestion49(settings,next=>prefs?.save(next),this.prompt);
    model.onCommit=(enabled,ok)=>{
      if(!this.closed&&revision===this.revision)this.publish(enabled,ok?'':'write');
    };
    this.model=model;
    this.publish(settings.enabled,error);
  }
  dispose():void{
    this.closed=true;this.revision++;
    this.model?.dismiss();this.model=undefined;
  }
}
