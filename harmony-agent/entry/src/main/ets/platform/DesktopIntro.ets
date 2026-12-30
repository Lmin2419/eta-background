// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { DesktopIntroStore } from '../core/foundation/controller';

// Read only when entering the session list. The marker is independent of the
// paired computer and of notification permission, so forgetting a link keeps it.
export class DesktopIntro implements DesktopIntroStore {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  seen():boolean{
    const value=preferences.getPreferencesSync(this.context,{name:'pang-first-use'}).getSync('desktop',false);
    if(typeof value!=='boolean')throw Error('invalid desktop intro flag');
    return value;
  }
  async markSeen():Promise<void>{
    const hints=preferences.getPreferencesSync(this.context,{name:'pang-first-use'});
    hints.putSync('desktop',true);
    await hints.flush();
  }
}
