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
  constructor(private settings:ScreenQuestionPreferences,
    private save:(next:ScreenQuestionPreferences)=>boolean|void,private update:(next:ShotPrompt)=>void,
    private schedule:(f:()=>void,delay:number)=>ReturnType<typeof setTimeout>=setTimeout){}
  private commit(next:ScreenQuestionPreferences):void{
    if(this.save(next)===false)return;
    this.settings=next;
  }
  configure(on:boolean):void{
    this.commit(shotPreferences(on,0,this.settings.hinted));
    this.dismiss();
  }
  show(eligible:boolean):void{
    if(!eligible||!this.settings.enabled||this.settings.ignored>=5)return;
    this.dismiss();
    const token=this.epoch;
    const prompt=this.settings.hinted?'ask':'hint';
    if(!this.settings.hinted)this.commit({...this.settings,hinted:true});
    this.prompt=prompt;
    this.update(prompt);
    this.timer=this.schedule(()=>{
      if(this.epoch!==token||!this.prompt)return;
      this.dismiss();
      const ignored=this.settings.ignored+1;
      this.commit(shotPreferences(this.settings.enabled,ignored,true));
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
    this.commit(shotPreferences(true,0,true));
    return true;
  }
}
