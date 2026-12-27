import { Want } from '@kit.AbilityKit';
import { FormExtensionAbility,formBindingData,formInfo,formProvider } from '@kit.FormKit';
import { cachedCard } from './ChatCardBridge';
export default class ChatCardAbility extends FormExtensionAbility {
  onAddForm(want:Want):formBindingData.FormBindingData{
    const dimension=Number(want.parameters?.[formInfo.FormParam.DIMENSION_KEY]);
    return cachedCard(this.context,dimension);
  }
  onUpdateForm(formId:string):void{
    void formProvider.getPublishedRunningFormInfoById(formId).then(info=>
      formProvider.updateForm(formId,cachedCard(this.context,info.dimension))).catch(()=>{});
  }
}
