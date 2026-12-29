// DesktopScreensRenderTest.kt / renderToolDetails @ bc970716, only for the Linux Previewer.
import {DeskFrame} from './desktopControls';
export const toolExample:DeskFrame[]=[
  {"k":"turn_start","seq":1,"time":1,"turn":1},
  {"k":"assistant","seq":2,"time":1,"id":"a1","turn":1,"step":1,"blocks":[{"type":"tool","id":"c1","name":"bash","args":"{}","summary":{"command":"npm test -- --watch=false","description":"跑一遍单元测试"}},{"type":"tool","id":"c2","name":"edit","args":"{}","summary":{"file_path":"/repo/web/src/login/Form.tsx"}},{"type":"tool","id":"c3","name":"todo_write","args":"{}","summary":{"todos":[{"content":"定位空指针","status":"completed"},{"content":"补单元测试","status":"in_progress"},{"content":"提交修复","status":"pending"}]}}]},
  {"k":"tool_result","seq":3,"time":2,"callId":"c1","isError":true,"text":"1 failing\n  login › submits","exitCode":1},
  {"k":"tool_result","seq":4,"time":2,"callId":"c2","isError":false,"text":"ok","meta":{"diffs":[{"path":"/repo/web/src/login/Form.tsx","oldText":"const result = validate(form)\nif (result.ok) submit()","newText":"const result = validate(form)\nif (result?.ok) submit()\nelse showError(result)"}]}},
  {"k":"tool_result","seq":5,"time":2,"callId":"c3","isError":false,"text":"ok"},
  {"k":"assistant","seq":6,"time":3,"id":"m1","turn":1,"step":2,"blocks":[{"type":"text","text":"修好了。\n\n```action-card\n{\"action\":\"enable_official_plugin\",\"title\":\"浏览器测试插件\",\"brief\":\"让我在真实浏览器里点一遍登录流程。\"}\n```"}]},
  {"k":"turn_end","seq":7,"time":3,"turn":1,"reason":"completed"}
];
