// Ported from ui/components/AgentToolActivity.kt and FileActivityPresentation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ToolActivityMessageUi } from '../../eta/model/conversation';
const terminalTools=new Set(['terminal','terminal_job','terminal_daemon','run_command','bash','pwsh']);

// A badge on an existing result is read-only. It never executes a command.
export function exitCodeBadge(tool:ToolActivityMessageUi):number|undefined{
  if(tool.status!=='Failed'||!terminalTools.has(tool.toolName))return undefined;
  const first=tool.resultSummary?.split(/[\r\n]/,1)[0]||'';
  const match=/(?:退出码|退出碼|結束代碼|exit\s+code)\s*(-?\d+)/i.exec(first);
  if(!match)return undefined;
  const code=Number(match[1]);
  return Number.isInteger(code)&&code>=-2147483648&&code<=2147483647?code:undefined;
}
export function browserAction(tool:string):boolean{
  return tool==='browser_use'||tool==='browser_open'||tool==='browser_snapshot'||tool==='browser_click'||
    tool==='browser_input'||tool==='browser_scroll'||tool==='browser_back'||tool==='browser_read'||
    tool==='browser_readable'||tool==='browser_batch';
}
export function activeSubagents(calls:ToolActivityMessageUi[]):number{
  return calls.filter(item=>item.toolName==='subagent'&&item.status==='Running').length;
}
