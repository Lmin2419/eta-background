// Native system-browser OAuth for the Android MCP login flow @ bc970716.
import { utf8Bytes } from './Utf8';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { http } from '@kit.NetworkKit';
import { deviceInfo } from '@kit.BasicServicesKit';
import { McpOAuthClient,OAuthPort } from '../core/eta/mcp/mcpOAuth';

function base64Url(bytes:Uint8Array):string {
  return new util.Base64Helper().encodeToStringSync(bytes).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
}
class BrowserAuthorization implements OAuthPort {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  random():string{
    return base64Url(cryptoFramework.createRandom().generateRandomSync(32).data);
  }
  async challenge(verifier:string):Promise<string>{
    const md=cryptoFramework.createMd('SHA256');
    await md.update({data:utf8Bytes(verifier)});
    return base64Url((await md.digest()).data);
  }
  async open(url:string):Promise<void>{
    await this.context.startAbility({action:'ohos.want.action.viewData',uri:url});
  }
  async json(url:string,body?:string,form:boolean=false):Promise<string>{
    if(deviceInfo.sdkApiVersion<23||!url.startsWith('https://'))throw Error('MCP_OAUTH_UNAVAILABLE');
    const request=http.createHttp();
    try{
      const headers:Record<string,string>={'Accept':'application/json'};
      if(body!==undefined)headers['Content-Type']=form?'application/x-www-form-urlencoded':'application/json';
      const options:http.HttpRequestOptions={method:body===undefined?http.RequestMethod.GET:http.RequestMethod.POST,
        header:headers,expectDataType:http.HttpDataType.STRING,usingCache:false,maxRedirects:0,
        connectTimeout:15000,readTimeout:60000};
      if(body!==undefined)options.extraData=body;
      const response=await request.request(url,options);
      if(response.responseCode<200||response.responseCode>=300)throw Error('MCP_OAUTH_FAILED');
      return response.result as string;
    }finally{request.destroy();}
  }
}
let current:McpOAuthClient|undefined;
export function systemMcpAuthorization(context:common.UIAbilityContext):McpOAuthClient{
  if(!current)current=new McpOAuthClient(new BrowserAuthorization(context));
  return current;
}
export function receiveMcpAuthorization(uri:string):boolean{
  return current?.handle(uri)===true;
}
