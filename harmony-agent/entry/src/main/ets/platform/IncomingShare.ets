import { Want,common } from '@kit.AbilityKit';
import { FoundationController } from '../core/foundation/controller';
import { sharedRecords } from '../../../default/ets/platform/ShareInput';

// Preserve launch order even if one system broker lookup completes late.
let tail:Promise<void>=Promise.resolve();
export function acceptShare(context:common.UIAbilityContext,controller:FoundationController,want:Want):void{
  const records=sharedRecords(want).catch(()=>[]);
  let self='';
  // No application identity means no external file can be verified.
  try{self=context.applicationInfo.name||'';}catch(_){self='';}
  tail=tail.then(async():Promise<void>=>{
    await controller.askShared(await records,self);
  }).catch(()=>{});
}
