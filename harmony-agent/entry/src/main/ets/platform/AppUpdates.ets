// Ported from data/update/AppUpdateChecker.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { bundleManager } from '@kit.AbilityKit';
import { http } from '@kit.NetworkKit';
import { AppUpdateSource, PANG_RELEASES_URL } from '../core/pang/shell/appUpdate';

export class HarmonyAppUpdates implements AppUpdateSource {
  private report:(stage:string)=>void;
  constructor(report:(stage:string)=>void=()=>{}){this.report=report;}
  installedCode():number{
    try{
      const info=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
      if(info&&Number.isSafeInteger(info.versionCode)&&info.versionCode>0)return info.versionCode;
    }catch(_){this.report('update.version');}
    throw Error('INVALID_INSTALLED_VERSION');
  }
  async releases():Promise<string>{
    // A user-initiated, anonymous public request. No model transport or model headers.
    let request:http.HttpRequest|undefined;
    try{
      request=http.createHttp();
      if(!request)throw Error('RELEASE_LIST_UNAVAILABLE');
      const response=await request.request(PANG_RELEASES_URL,{
        method:http.RequestMethod.GET,header:{'Accept':'application/vnd.github+json','User-Agent':'PANG-Update-Checker'},
        expectDataType:http.HttpDataType.STRING,connectTimeout:8000,readTimeout:8000,usingCache:false
      });
      if(!response||response.responseCode!==200||typeof response.result!=='string'||!response.result.trim())throw Error('RELEASE_LIST_UNAVAILABLE');
      return response.result;
    }catch(_){
      this.report('update.releases');
      throw Error('RELEASE_LIST_UNAVAILABLE');
    }finally{
      try{request?.destroy();}catch(_){this.report('update.release');}
    }
  }
}
