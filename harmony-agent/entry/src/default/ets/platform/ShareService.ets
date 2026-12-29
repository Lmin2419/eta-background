// HarmonyOS system share sheet. Showing the sheet does not imply a share completed.
import { common } from '@kit.AbilityKit';
import { systemShare } from '@kit.ShareKit';
import { uniformTypeDescriptor } from '@kit.ArkData';

export async function showPngShare(context:common.UIAbilityContext,uri:string):Promise<void>{
  const data=new systemShare.SharedData({utd:uniformTypeDescriptor.UniformDataType.PNG,uri:uri});
  const sheet=new systemShare.ShareController(data);
  await sheet.show(context,{selectionMode:systemShare.SelectionMode.SINGLE,previewMode:systemShare.SharePreviewMode.DETAIL});
}

export async function showTextShare(context:common.UIAbilityContext,text:string):Promise<void>{
  const data=new systemShare.SharedData({utd:uniformTypeDescriptor.UniformDataType.PLAIN_TEXT,content:text});
  const sheet=new systemShare.ShareController(data);
  await sheet.show(context,{selectionMode:systemShare.SelectionMode.SINGLE,previewMode:systemShare.SharePreviewMode.DETAIL});
}

export async function showMarkdownShare(context:common.UIAbilityContext,uri:string):Promise<void>{
  const data=new systemShare.SharedData({utd:uniformTypeDescriptor.UniformDataType.MARKDOWN,uri:uri});
  const sheet=new systemShare.ShareController(data);
  await sheet.show(context,{selectionMode:systemShare.SelectionMode.SINGLE,previewMode:systemShare.SharePreviewMode.DETAIL});
}
