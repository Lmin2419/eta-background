// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/hub/OnboardingScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ModelProfile } from '../../profiles';

export function onboardingModelReady(profiles:ModelProfile[]):boolean{
  return profiles.some(profile=>profile.isEnabled!==false&&
    !!(profile.model.trim()||profile.models?.some(model=>model.trim()))&&
    (profile.hasApiKey===true||!!profile.secretRef?.trim()));
}

export interface GuideDecision {remember:boolean;show:boolean}
export function firstGuide(seen:boolean,plainLaunch:boolean,ready:boolean,profiles:ModelProfile[]):GuideDecision{
  const remember=plainLaunch&&ready&&!seen;
  return {remember,show:remember&&!onboardingModelReady(profiles)};
}
