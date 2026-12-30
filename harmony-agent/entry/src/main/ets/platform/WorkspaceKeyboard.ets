// PANG native window lifecycle. A keyboard notification is optional on cover screens.
import { common } from '@kit.AbilityKit';
import { KeyboardAvoidMode, UIContext, window } from '@kit.ArkUI';

export class WorkspaceKeyboard {
  private generation:number=0;
  private unsubscribe:(()=>void)|undefined;

  async attach(context:common.UIAbilityContext,ui:UIContext,render:(visible:boolean)=>void):Promise<void>{
    this.detach();
    const generation=this.generation;
    try{ui.setKeyboardAvoidMode(KeyboardAvoidMode.RESIZE);}catch(_){
      console.warn('Keyboard resize mode unavailable');
    }
    try{
      const main=await window.getLastWindow(context);
      if(generation!==this.generation||!main)return;
      const changed=(height:number):void=>{
        if(generation===this.generation&&Number.isFinite(height)&&height>=0)render(height>0);
      };
      main.on('keyboardHeightChange',changed);
      this.unsubscribe=():void=>{main.off('keyboardHeightChange',changed);};
    }catch(_){
      console.warn('Keyboard height unavailable');
    }
  }

  detach():void{
    this.generation++;
    const stop=this.unsubscribe;
    this.unsubscribe=undefined;
    // A destroyed window can reject off(). Never interrupt the caller's save on close.
    try{stop?.();}catch(_){console.warn('Keyboard window already closed');}
  }
}
