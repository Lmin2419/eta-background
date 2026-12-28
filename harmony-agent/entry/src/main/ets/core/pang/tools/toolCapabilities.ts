// Ported from AgentToolsScreen.kt, AgentToolsCatalogUi.kt and ToolCapabilityProjection.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type ToolGroupId='web'|'app'|'device_direct'|'file_vision'|'memory'|'terminal';
export interface ToolAvailability {
  reminders:boolean;
  images:boolean;
  memory:boolean;
  roles:boolean;
  workspace:boolean;
}
export interface ToolEntry {name:string; available:boolean;}
export interface ToolGroup {id:ToolGroupId;entries:ToolEntry[];}
export interface ToolSection {general:boolean;count:number;groups:ToolGroup[];}

// Only settings wired to a Harmony executor belong here. The count is the
// number of visible cards, independent of switches, keys and current grants.
export function projectToolSections(device:ToolAvailability,showAll:boolean):ToolSection[]{
  const groups:ToolGroup[]=[];
  function options(names:string[],available=true):ToolEntry[]{
    return available||showAll?names.map(name=>({name,available})):[];
  }
  function group(id:ToolGroupId,...sets:ToolEntry[][]):void{
    const entries=sets.flat();
    if(entries.length)groups.push({id,entries});
  }
  group('web',options(['web_search','web_fetch','browser_use']));
  group('app',options(['time_now']));
  group('device_direct',options(['system_status','calendar_draft']),
    options(['set_reminder','list_reminders','cancel_reminder'],device.reminders));
  group('file_vision',options(['generate_image'],device.images));
  group('memory',options(['memory_get','memory_write'],device.memory),
    options(['character_memory_get','character_memory_write'],device.memory&&device.roles));
  group('terminal',options(['file_list','file_read','file_write','file_edit','file_search','file_delete'],device.workspace));
  return [true,false].map(general=>{
    const section=groups.filter(group=>general===(group.id==='web'||group.id==='app'));
    return {general,count:section.reduce((n,g)=>n+g.entries.length,0),groups:section};
  }).filter(s=>s.count>0);
}

// Android exposes a single browser card. The embedded browser has separate
// operations but must obey one preference, including batched actions.
export function toolEnabled(name:string,disabled:readonly string[]):boolean{
  return !disabled.includes(name)&&!(name.startsWith('browser_')&&disabled.includes('browser_use'));
}
