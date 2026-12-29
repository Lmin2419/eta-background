// OpenHarmony has no Share Kit. Use the platform action resolver and a single read grant.
import { common, wantConstant } from '@kit.AbilityKit';
export async function showPngShare(context:common.UIAbilityContext,uri:string):Promise<void>{
  await context.startAbility({action:'ohos.want.action.sendData',uri:uri,type:'image/png',
    flags:wantConstant.Flags.FLAG_AUTH_READ_URI_PERMISSION});
}

export async function showTextShare(context:common.UIAbilityContext,text:string):Promise<void>{
  await context.startAbility({action:'ohos.want.action.sendData',type:'text/plain',
    parameters:{'ohos.want.params.text':text}});
}

export async function showMarkdownShare(context:common.UIAbilityContext,uri:string):Promise<void>{
  await context.startAbility({action:'ohos.want.action.sendData',uri:uri,type:'text/markdown',
    flags:wantConstant.Flags.FLAG_AUTH_READ_URI_PERMISSION});
}
