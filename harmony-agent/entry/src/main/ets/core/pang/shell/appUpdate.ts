// Ported from data/update/AppUpdateChecker.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const PANG_SOURCE_URL='https://github.com/Lmin2419/eta-background';
export const PANG_RELEASES_URL='https://api.github.com/repos/Lmin2419/eta-background/releases?per_page=10';
export interface AppUpdateSource {
  installedCode():number;
  releases():Promise<string>;
}
export interface AppRelease {versionCode:number;url:string;}
export interface AppUpdate {
  kind:'available'|'latest'|'noHarmonyPackage';
  current:number;
  release?:AppRelease;
}
interface Asset {name?:string;state?:string;}
interface Release {draft?:boolean;tag_name?:string;html_url?:string;assets?:Asset[];}

// The repository also ships Android APKs and bridge plugins. A newer Android
// version must never trigger a Harmony download prompt. Include prereleases.
export function latestHarmonyRelease(body:string):AppRelease|undefined{
  const entries=JSON.parse(body) as Release[];
  if(!Array.isArray(entries))throw Error('INVALID_RELEASE_LIST');
  let latest:AppRelease|undefined;
  for(const entry of entries){
    if(!entry||entry.draft||typeof entry.tag_name!=='string'||!Array.isArray(entry.assets))continue;
    const match=/^etax-(\d{10})-[0-9a-f]+$/.exec(entry.tag_name);
    if(!match||!entry.assets.some(asset=>asset&&asset.state==='uploaded'&&typeof asset.name==='string'&&
      /^(?:pang(?:xiaopang)?|com\.example\.harmonyagent|etax)(?:[-_.+][a-z0-9_.+-]+)?\.hap$/i.test(asset.name)))continue;
    const url=PANG_SOURCE_URL+'/releases/tag/'+entry.tag_name;
    if(entry.html_url!==url)continue;
    const versionCode=Number(match[1]);
    if(!latest||versionCode>latest.versionCode)latest={versionCode,url};
  }
  return latest;
}
export async function checkForUpdate(source:AppUpdateSource):Promise<AppUpdate>{
  const current=source.installedCode();
  if(!Number.isSafeInteger(current)||current<=0)throw Error('INVALID_INSTALLED_VERSION');
  const release=latestHarmonyRelease(await source.releases());
  if(!release)return {kind:'noHarmonyPackage',current};
  return {kind:release.versionCode>current?'available':'latest',current,release};
}
