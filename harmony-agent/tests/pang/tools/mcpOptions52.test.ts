// Exercise only the native request options against a local NetworkKit double.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';

test('MCP metadata reads omit extraData, a supplied empty POST remains distinct',async()=>{
 const input=readFileSync('entry/src/main/ets/platform/McpAuthorization.ets','utf8');
 const code=transpileModule(input,{compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
 type Options={method:string;header:Record<string,string>;extraData?:string;maxRedirects:number};
 const options:Options[]=[];
 let closed=0;
 const http={RequestMethod:{GET:'GET',POST:'POST'},HttpDataType:{STRING:'string'},
   createHttp:()=>({request:async(_:string,request:Options)=>{
     options.push(request);return {responseCode:200,result:'{}'};
   },destroy:()=>{closed++;}})};
 const modules:Record<string,object>={'@kit.NetworkKit':{http},'@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:26}},
   '@kit.ArkTS':{},'@kit.CryptoArchitectureKit':{},'./Utf8':{},'../core/eta/mcp/mcpOAuth':{}};
 const adapter=runInNewContext(code+'\nnew BrowserAuthorization({})',{exports:{},require:(id:string)=>{assert.ok(modules[id],id);return modules[id];}}) as {
   json(url:string,body?:string,form?:boolean):Promise<string>
 };
 await adapter.json('https://example.invalid/');
 await adapter.json('https://example.invalid/','',true);
 await adapter.json('https://example.invalid/','{}');
 assert.equal(closed,3);
 assert.deepEqual(options.map(v=>v.method),['GET','POST','POST']);
 assert.equal(Object.hasOwn(options[0],'extraData'),false);assert.equal(Object.hasOwn(options[0].header,'Content-Type'),false);
 assert.equal(options[1].extraData,'');assert.equal(options[1].header['Content-Type'],'application/x-www-form-urlencoded');
 assert.equal(options[2].extraData,'{}');assert.equal(options[2].header['Content-Type'],'application/json');
 for(const request of options)assert.equal(request.maxRedirects,0);
});
