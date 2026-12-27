import { Want,common } from '@kit.AbilityKit';
import { FoundationController } from '../core/foundation/controller';
import { sharedRecords } from '../../../default/ets/platform/ShareInput';

// Preserve launch order even if one system broker lookup completes late.
let tail:Promise<void>=Promise.resolve();
export function acceptShare(context:common.UIAbilityContext,controller:FoundationController,want:Want):void{
  const records=sharedRecords(want).catch(()=>[]);
  const self=context.applicationInfo.name;
  tail=tail.then(async():Promise<void>=>{
    await controller.receiveShare(await records,self);
  }).catch(()=>{});
}
