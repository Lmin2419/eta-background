// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/CommunityCatalogRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BusinessError } from '@kit.BasicServicesKit';
import { common } from '@kit.AbilityKit';
import { http } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { RuntimeDatabase } from './RuntimeStorage';
import { CommunityCatalogPort, CatalogCache, completeCatalogSnapshot, CATALOG_JSON_BYTES, CatalogFailure, catalogNetworkFailure } from '../core/eta/communityCatalog';
export class EtaCommunityCatalog implements CommunityCatalogPort {
  private context:common.UIAbilityContext;private database:RuntimeDatabase;private request:http.HttpRequest|undefined;
  constructor(context:common.UIAbilityContext,database:RuntimeDatabase){this.context=context;this.database=database;}
  async readCache():Promise<CatalogCache|null>{
    const raw=await this.database.read('eta_community_catalog');
    if(!raw)return null;
    const cached=JSON.parse(raw) as CatalogCache;
    if(!cached||typeof cached.raw!=='string'||!cached.raw||!Number.isSafeInteger(cached.fetchedAt)||cached.fetchedAt<0){
      throw new CatalogFailure('format');
    }
    return cached;
  }
  async writeCache(cache:CatalogCache):Promise<void>{await this.database.write('eta_community_catalog',JSON.stringify(cache));}
  private async asset(name:string):Promise<string>{
    return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(await this.context.resourceManager.getRawFileContent('catalog/'+name));
  }
  async readSnapshot():Promise<string>{
    return completeCatalogSnapshot(await this.asset('models-dev-api.json'),await this.asset('models-dev-pang.json'));
  }
  cancel():void{
    const active=this.request;
    this.request=undefined;
    try{active?.destroy();}catch(_){}
  }
  async fetch():Promise<string>{
    this.cancel();
    let request:http.HttpRequest|undefined=undefined;
    try{
      request=http.createHttp();
      this.request=request;
      const response=await request.request('https://models.dev/api.json',{method:http.RequestMethod.GET,header:{'Accept':'application/json','User-Agent':'Harmony-Agent-Model-Catalog (+https://github.com/Lmin2419/eta-background)'},expectDataType:http.HttpDataType.STRING,connectTimeout:10000,readTimeout:30000,usingCache:false,maxRedirects:0,maxLimit:CATALOG_JSON_BYTES});
      if(this.request!==request)throw new CatalogFailure('io');
      if(!response||!Number.isInteger(response.responseCode))throw new CatalogFailure('format');
      if(response.responseCode<200||response.responseCode>=300)throw new CatalogFailure('http',response.responseCode);
      if(!response.header||!response.result)throw new CatalogFailure('format');
      const headers=response.header as Record<string,Object>;let json=false;
      for(const key of Object.keys(headers))if(key.toLowerCase()==='content-type')json=String(headers[key]).toLowerCase().startsWith('application/json');
      if(!json||typeof response.result!=='string')throw new CatalogFailure('format');
      return response.result;
    }catch(e){
      if(e instanceof CatalogFailure)throw e as Error;
      throw catalogNetworkFailure((e as BusinessError)?.code??0);
    }finally{if(request&&this.request===request)this.cancel();}
  }
}
