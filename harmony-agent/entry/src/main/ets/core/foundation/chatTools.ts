// 聊天里能用的工具从这里进来：各条线只管实现自己的 DeviceTools，不改聊天运行那几份文件。
import { DeviceTools, RunControl, ToolResult } from '../types';
export interface ChatTools {
  /** 发给模型的工具说明，写法见 core/toolCatalog.ts 的 tool()。 */
  definitions:Record<string,unknown>[];
  device:DeviceTools;
}
export function chatToolNames(definitions:readonly Record<string,unknown>[]):string[]{
  return definitions.map(item=>(item.function as {name?:string}|undefined)?.name||'').filter(name=>name!=='');
}
/** 几条线的工具合成一份；重名直接报错，不悄悄盖掉别人的。 */
export function combineChatTools(parts:readonly ChatTools[]):ChatTools|undefined{
  const owners=new Map<string,DeviceTools>(),definitions:Record<string,unknown>[]=[];
  for(const part of parts)for(const definition of part.definitions){
    const name=chatToolNames([definition])[0];
    if(!name)throw new Error('工具说明缺少名字');
    if(owners.has(name))throw new Error('工具重名：'+name);
    owners.set(name,part.device);definitions.push(definition);
  }
  if(!definitions.length)return undefined;
  const devices=[...new Set(owners.values())];
  return {definitions,device:{
    invalidate:():void=>{for(const device of devices)device.invalidate();},
    execute:async(name:string,args:Record<string,unknown>,control:RunControl):Promise<ToolResult>=>{
      const owner=owners.get(name);
      if(!owner)return {ok:false,code:'UNKNOWN_TOOL',message:'没有这个工具：'+name};
      return owner.execute(name,args,control);
    }
  }};
}
