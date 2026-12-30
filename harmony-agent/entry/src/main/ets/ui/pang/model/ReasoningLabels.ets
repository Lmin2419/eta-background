// Ported from ui/components/EtaEffortSlider.kt and AgentChatInputBar.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { SliderChoice } from '../../../core/pang/model/modelPickerPresentation';

// A slider names a single selectable level, including auto and each high level.
export function reasoningEffortName(value:SliderChoice):Resource{
  switch(value){
    case null:return $r('app.string.pang_reasoning_inherit');
    case 'off':return $r('app.string.eta_effort_off');
    case 'default':return $r('app.string.eta_effort_auto');
    case 'minimal':return $r('app.string.eta_effort_minimal');
    case 'low':return $r('app.string.eta_effort_low');
    case 'medium':return $r('app.string.eta_effort_medium');
    case 'high':return $r('app.string.eta_effort_high');
    case 'xhigh':return $r('app.string.eta_effort_xhigh');
    case 'max':return $r('app.string.eta_effort_max');
  }
}

// Preset summaries use Android's broader level, without changing what is stored.
export function reasoningEffortLevel(value:SliderChoice):Resource{
  switch(value){
    case null:return $r('app.string.pang_reasoning_inherit');
    case 'off':return $r('app.string.eta_effort_off');
    case 'minimal':case 'low':return $r('app.string.eta_effort_quick');
    case 'high':case 'xhigh':case 'max':return $r('app.string.eta_effort_deep');
    default:return $r('app.string.eta_effort_standard');
  }
}
