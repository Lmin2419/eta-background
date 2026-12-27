// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentModelPicker.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaChatDefaults as C, EtaModelPickerDefaults as M } from '../../../core/eta/tokens';
import { modelBrandResource } from './ModelBrandResources';

@Component
export struct ModelBrandMark {
  @Prop modelId: string = '';
  @Prop sourceType: string = 'custom';
  build() {
    if (modelBrandResource(this.modelId,this.sourceType) !== null) {
      Image(modelBrandResource(this.modelId,this.sourceType)!).width(C.ActionIconSize).height(C.ActionIconSize)
        .objectFit(ImageFit.Contain).borderRadius(C.ActionIconSize).accessibilityLevel('no')
    } else {
      Stack() {
        Image($r('app.media.pang_native_dns')).width(C.ActionIconSize*M.FallbackIconFraction).height(C.ActionIconSize*M.FallbackIconFraction).fillColor($r('app.color.miuix_primary'))
      }.width(C.ActionIconSize).height(C.ActionIconSize).borderRadius(C.ActionIconSize).backgroundColor($r('app.color.miuix_primary_container')).accessibilityLevel('no')
    }
  }
}
