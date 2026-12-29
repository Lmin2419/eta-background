// Ported from data/update/AppUpdateChecker.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { bundleManager } from '@kit.AbilityKit';
import { http } from '@kit.NetworkKit';
import { AppUpdateSource, PANG_RELEASES_URL } from '../core/pang/shell/appUpdate';

export class HarmonyAppUpdates implements AppUpdateSource {
  installedCode():number{
    return bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).versionCode;
  }
  async releases():Promise<string>{
    // A user-initiated, anonymous public request. No model transport or model headers.
    const request=http.createHttp();
    try{
      const response=await request.request(PANG_RELEASES_URL,{
        method:http.RequestMethod.GET,header:{'Accept':'application/vnd.github+json','User-Agent':'PANG-Update-Checker'},
        expectDataType:http.HttpDataType.STRING,connectTimeout:8000,readTimeout:8000,usingCache:false
      });
      if(response.responseCode!==200||typeof response.result!=='string')throw Error('RELEASE_LIST_UNAVAILABLE');
      return response.result;
    }finally{request.destroy();}
  }
}
