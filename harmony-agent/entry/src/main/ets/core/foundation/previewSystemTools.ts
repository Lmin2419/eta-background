// In-memory system integration for the home preview. Production supplies
// HarmonySystemPort and the app's normal confirmation dialog in FoundationHost.
import { FoundationController } from './controller';
import { productTools, ApproveTool } from './productTools';
import { combineChatTools, chatToolNames } from './chatTools';
import { SystemPort } from '../systemTools';

export function previewSystemCall(text:string):string{
  const status=text==='status-check-48';
  if(!status&&text!=='calendar-cancel-48'&&text!=='calendar-invalid-48')return '';
  const calendar={title:'Planning 48',start_time:'2030-05-10T08:00:00Z',
    end_time:text==='calendar-invalid-48'?'2030-05-10T07:00:00Z':'2030-05-10T09:00:00Z'};
  const call={index:0,id:'check-'+text,type:'function',function:{name:status?'system_status':'calendar_draft',
    arguments:status?'{}':JSON.stringify(calendar)}};
  return 'data: '+JSON.stringify({choices:[{delta:{tool_calls:[call]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n';
}

export function installPreviewSystemTools(controller:FoundationController,confirm:ApproveTool):void{
  const ports=controller.ports;
  const previous=ports.chatTools;
  ports.chatTools=async(id:string)=>{
    const original=await previous?.(id);
    const unavailable=async():Promise<never>=>{throw Error('Unavailable in preview');};
    const port:SystemPort={
      batteryLabel:'Fixture battery',
      status:async()=>JSON.stringify({batteryPercent:81,networkBearerTypes:'fixture-private'}),
      foreground:()=>controller.canConfirmTool(id),
      calendar:async()=>-1,
      contact:unavailable,location:unavailable
    };
    const tools=productTools(ports.transport(),port,{list:unavailable,read:unavailable,write:unavailable,remove:unavailable},
      confirm,[],ports.toolSettings?.runtime());
    const definitions=tools.definitions.filter(row=>['system_status','calendar_draft'].includes(chatToolNames([row])[0]));
    return combineChatTools([...(original?[original]:[]),{definitions,device:tools.device}]);
  };
}
