import { toolEnabled } from '../pang/tools/toolCapabilities';
import { ToolSettings, toolDefaults } from '../pang/tools/toolSettings';
import { HttpTransport, tool, field } from '../model';
import { RenderPage } from '../eta/web/renderedWeb';
import { WEB_TOOLS, WebTools } from '../webTools';
import { WorkspaceBackend, WorkspaceTools, WORKSPACE_TOOLS } from '../workspace';
import { InvalidCalendarDraft, SystemPort, SystemTools, SYSTEM_TOOLS } from '../systemTools';
import { ChatTools, chatToolNames, combineChatTools } from './chatTools';

export type ApproveTool = (label:string,args:Record<string,unknown>)=>Promise<boolean>;
const mutations = new Map([
  ['calendar_draft','打开系统日历编辑日程'],
  ['file_write','创建或覆盖工作区文件'],
  ['file_edit','修改工作区文件'],
  ['file_delete','删除工作区文件']
]);

export function productTools(http:HttpTransport,system:SystemPort,files:WorkspaceBackend,
  approve:ApproveTool, extra:ChatTools[]=[],settings:ToolSettings=toolDefaults(),render?:RenderPage):ChatTools {
  const workspace = new WorkspaceTools(files);
  const allowed = ['file_list','file_read','file_write','file_edit','file_search','time_now'];
  const browserRender=toolEnabled('browser_use',settings.disabled)?render:undefined;
  const local = combineChatTools([
    {definitions:WEB_TOOLS,device:new WebTools(http,settings,browserRender)},
    {definitions:SYSTEM_TOOLS.filter(d=>['system_status','calendar_draft'].includes(chatToolNames([d])[0])),device:new SystemTools(system,[])},
    {definitions:[...WORKSPACE_TOOLS.filter(d=>allowed.includes(chatToolNames([d])[0])),
      tool('file_delete','经用户确认删除工作区文件。',{name:field('string','文件名')},['name'])],device:workspace}
  ])!;
  const enabled=(d:Record<string,unknown>)=>toolEnabled(chatToolNames([d])[0],settings.disabled);
  const enabledExtras=extra.map(part=>({definitions:part.definitions.filter(enabled),device:part.device}));
  return combineChatTools([{definitions:local.definitions.filter(enabled),device:{
    invalidate:()=>local.device.invalidate(),
    async execute(name,args,control){
      const label = name==='file_write'&&args.append===true?'追加工作区文件内容':mutations.get(name);
      if(label){
        await control.checkpoint();
        if(!system.foreground() || !await approve(label,args) || !system.foreground())
          return {ok:false,code:'DENIED',message:'未获用户确认，未执行'};
        control.check();
      }
      try{return await local.device.execute(name,args,control);}
      catch(error){
        if(error instanceof InvalidCalendarDraft)return {ok:false,code:'INVALID_CALENDAR_DRAFT',message:error.message};
        throw error;
      }
    }
  }},...enabledExtras])||{definitions:[],device:{invalidate(){},execute:async()=>({ok:false,code:'UNKNOWN_TOOL'})}};
}
