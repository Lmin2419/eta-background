import { UIContext } from '@kit.ArkUI';
import { previewSettingLabels } from '../../../core/pang/shell/previewSettingLabels';

// The Linux Previewer has no working ability ResourceManager. Its staged
// module contains the actual strings packed by restool, keyed by name.
export function settingText(ui:UIContext,key:string):string {
  if(previewSettingLabels[key]!==undefined)return previewSettingLabels[key];
  try{return ui.getHostContext()?.resourceManager.getStringByNameSync(key)||'';}
  catch(_){return '';}
}
