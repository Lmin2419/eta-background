import { planSummary } from './pang/chat/planTool';
import { OPERATE, phoneStepSummary } from './pang/phone/phoneTools';
export function toolSummary(name:string,raw:string):string{
 let a:any;try{a=JSON.parse(raw);}catch(_){return '参数格式待校验';}if(!a||typeof a!=='object')return '参数格式待校验';
 if(name==='update_plan')return planSummary(a);
 const phone=phoneStepSummary(name,a);if(phone!==undefined)return phone;
 if(name==='input_text'||name==='browser_input')return '控件 '+String(a.node_id??'')+' · 输入 '+(typeof a.text==='string'?a.text.length:0)+' 字符';
 if(['tap','long_press','drag','swipe'].includes(name))return ['x','y','x1','y1','x2','y2'].filter(k=>typeof a[k]==='number').map(k=>k+'='+a[k]).join('，');
 if(name==='tap_element'||name==='browser_click'||name==='scroll')return '控件 '+String(a.node_id??'自动匹配')+(a.direction?' · '+String(a.direction):'');
 if(name==='launch_app')return String(a.bundle||'')+' / '+String(a.ability||'');
 if(name==='web_search')return typeof a.query==='string'?a.query.trim().slice(0,300):'';
 // A validated workspace name may span 255 UTF-8 bytes. Preserve the full
 // identity of successful writes and edits so distinct long names never merge.
 if(name==='file_write'||name==='file_edit')return typeof a.name==='string'?a.name.slice(0,255):'';
 if(name.startsWith('file_'))return typeof a.name==='string'?a.name.slice(0,128):'工作区';
 if(name.startsWith('skills_'))return typeof a.skillId==='string'?a.skillId.slice(0,64):'';
 if(name.startsWith('mcp_'))return '远程工具；结果需核对';
 if(name.startsWith('browser_')||name==='web_fetch')return typeof a.url==='string'?a.url.split('?')[0].slice(0,160):'助手内网页';
 return '';
}

/** Keep titles only. Never add raw responses, file contents or remote payloads to a card. */
export function toolOutcome(name:string,result:import('./types').ToolResult):string {
  if(name==='web_search' && result.ok && Array.isArray(result.data?.results)){
    const titles:string[]=[];
    for(const item of result.data.results.slice(0,5)){
      if(item && typeof item.title==='string' && item.title.trim()) titles.push(item.title.trim().replace(/\s+/g,' ').slice(0,250));
    }
    if(titles.length)return titles.join('\n');
  }
  return result.message||result.code||'执行器已返回；仍需核对目标';
}

const chatTools = new Set([OPERATE,'observe_screen','search_apps','launch_app','open_uri','open_system_panel','tap','tap_area','tap_element','long_press','long_press_element',
  'swipe','scroll','scroll_element','type_text','press_key','wait','wait_for_text','wait_for_package','update_plan','memory_get','memory_write','character_memory_get','character_memory_write','read_file','web_fetch','web_search','calendar_draft','system_status','file_list',
  'skills_list_curated','skills_inspect_github','skills_install_from_github',
  'skills_list','skills_read','skills_read_resource',
  'time_now','set_reminder','list_reminders','cancel_reminder','generate_image','subagent',
  'browser_batch','browser_readable','browser_scroll',
  'browser_open','browser_read','browser_snapshot','browser_input','browser_click',
  'file_search','file_read','file_write','file_edit','file_delete','mcp_call']);
export function chatStepName(name:string):string {
  // Only the two fixed catalog functions are stable across runs.
  // Never persist the dynamically generated per-server alias.
  if (name==='mcp_search_tools'||name==='mcp_call_tool') return name;
  if (name.startsWith('mcp_')) return 'mcp_call';
  return chatTools.has(name) ? name : '';
}
