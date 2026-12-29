// DesktopScreensRenderTest.kt / workflowCards() @ bc970716, only for the Linux preview.
import { DeskFrame } from './desktopControls';
export const workflowExample:DeskFrame[]=[
  {"k":"turn_start","seq":1,"time":1,"turn":1},
  {"k":"workflow","seq":2,"time":1,"op":"run-start","runId":"run","name":"fix-local-6"},
  {"k":"workflow","seq":3,"time":1,"op":"agent-start","runId":"run","member":1,"label":"定位崩溃","phase":"执行","childId":"c9"},
  {"k":"workflow","seq":4,"time":1,"op":"agent-end","runId":"run","member":1,"outcome":"completed"},
  {"k":"workflow","seq":5,"time":1,"op":"agent-start","runId":"run","member":2,"label":"补单测","phase":"执行","childId":"c8"},
  {"k":"workflow","seq":6,"time":1,"op":"agent-start","runId":"run","member":3,"label":"复核改动","phase":"复核"},
  {"k":"workflow","seq":7,"time":1,"op":"run-start","runId":"done","name":"fix-local-round2"},
  {"k":"workflow","seq":8,"time":1,"op":"agent-start","runId":"done","member":1,"label":"回归测试","phase":"执行"},
  {"k":"workflow","seq":9,"time":1,"op":"agent-end","runId":"done","member":1,"outcome":"completed"},
  {"k":"workflow","seq":10,"time":1,"op":"run-end","runId":"done","stopReason":"completed"},
  {"k":"turn_start","seq":11,"time":1,"turn":2},
  {"k":"workflow","seq":12,"time":1,"op":"run-start","runId":"bad","name":"migrate-db"},
  {"k":"workflow","seq":13,"time":1,"op":"agent-start","runId":"bad","member":1,"label":"导出旧表"},
  {"k":"workflow","seq":14,"time":1,"op":"agent-end","runId":"bad","member":1,"outcome":"failed"},
  {"k":"workflow","seq":15,"time":1,"op":"agent-start","runId":"bad","member":2,"label":"写入新表"},
  {"k":"turn_end","seq":16,"time":1,"turn":2,"reason":"interrupted"}
];
