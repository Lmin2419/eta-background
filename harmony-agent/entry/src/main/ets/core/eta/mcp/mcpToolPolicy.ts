// Ported from agent/mcp/server/{McpServerToolPolicy,McpServerToolBridge}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The loopback server has only two read-only tools. Unknown additions require
// an explicit choice and never inherit the permissions of chat tools.
const publicTools=[{name:'device_status',setting:'system_status',description:'Battery, network and time'},
  {name:'time_now',setting:'time_now',description:'Local time'}];
const chatOnly=new Set([
  'web_search','web_fetch','browser_use','browser_open','browser_snapshot','browser_read','browser_readable',
  'browser_input','browser_click','browser_scroll','browser_batch','calendar_draft','set_reminder','list_reminders','cancel_reminder',
  'file_list','file_read','file_write','file_edit','file_search','file_delete',
  'memory_get','memory_write','character_memory_get','character_memory_write','generate_image',
  'skills_list','skills_read','skills_read_resource','skills_list_curated','skills_inspect_github','skills_install_from_github',
  'mcp_call_tool','mcp_search_tools','subagent','read_file'
]);
export function exposure(name:string):'read'|'private'|undefined{
  if(publicTools.some(t=>t.setting===name))return 'read';
  if(chatOnly.has(name))return 'private';
  return undefined;
}
export function localTools(disabled:readonly string[]){
  return publicTools.filter(t=>exposure(t.setting)==='read'&&!disabled.includes(t.setting))
    .map(({name,description})=>({name,description,inputSchema:{type:'object',properties:{},additionalProperties:false}}));
}
export interface McpImage {reference:string;bytes:number;}
export type McpBlock={type:'text';text:string}|{type:'image';mimeType:string;data:string};
const imageBytes=4*1024*1024;
export function toCallToolResult(text:string,images:readonly McpImage[]=[],failed=false):{isError:boolean;content:McpBlock[]}{
  let isError=failed;
  try{if((JSON.parse(text) as {ok?:boolean})?.ok===false)isError=true;}catch{/* Plain text is valid MCP output. */}
  const content:McpBlock[]=[{type:'text',text}];
  let used=0,omitted=0;
  for(const image of images){
    const ref=image.reference,comma=ref.indexOf(',');
    const header=comma>0?ref.slice(0,comma):'';
    if(!/^data:image\/[a-z0-9.+-]+;base64$/i.test(header)||!Number.isSafeInteger(image.bytes)||
      image.bytes<=0||image.bytes>imageBytes-used){omitted++;continue;}
    const data=ref.slice(comma+1);
    if(data.length!==4*Math.ceil(image.bytes/3)||!/^[A-Za-z0-9+/]+={0,2}$/.test(data)||
      data.length*3/4-(data.endsWith('==')?2:data.endsWith('=')?1:0)!==image.bytes){omitted++;continue;}
    used+=image.bytes;
    content.push({type:'image',mimeType:header.slice(5,-7),data});
  }
  if(omitted)content.push({type:'text',text:'['+omitted+' image(s) omitted]'});
  return {isError,content};
}
