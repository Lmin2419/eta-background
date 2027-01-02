// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { DesktopIntroStore } from '../core/foundation/controller';

// Load asynchronously at startup, mark only when entering the session list. The marker is independent of the
// paired computer and of notification permission, so forgetting a link keeps it.
export class DesktopIntro implements DesktopIntroStore {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private visited:boolean|undefined;
  async prepare():Promise<void>{
    const hints=await preferences.getPreferences(this.context,{name:'pang-first-use'});
    const value=await hints.get('desktop',false);
    if(typeof value!=='boolean')throw Error('invalid desktop intro flag');
    this.visited=value;
  }
  seen():boolean|undefined{
    return this.visited;
  }
  async markSeen():Promise<void>{
    const hints=await preferences.getPreferences(this.context,{name:'pang-first-use'});
    await hints.put('desktop',true);
    this.visited=true;
    await hints.flush();
  }
}
