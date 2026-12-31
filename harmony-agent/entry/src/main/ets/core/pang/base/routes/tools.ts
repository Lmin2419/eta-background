import { PangRouteDeclaration } from '../routeContract';
export const TOOL_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'Browser',line:'tools',presentation:'page',argument:'reserved-typed',available:false,existingLocalCallback:null},
  {name:'Workspace',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'capability_workspace'},
  {name:'Tools',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'settings_tools_list'},
  {name:'WebToolsSettings',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'web_tools_settings_title'},
  {name:'Skills',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'route_skills'},
  {name:'Subagents',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'ui_misc_route_subagents'},
  {name:'McpServers',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'route_mcp_servers'},
  {name:'McpServerDetail',line:'tools',presentation:'window',argument:'local-id',available:true,linePage:true,existingLocalCallback:null},
  {name:'McpServerHost',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,settingsRow:'mcp_host_title',existingLocalCallback:null},
  {name:'ActionSafety',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'safety_title'},
  {name:'ActionTimeline',line:'tools',presentation:'window',argument:'local-id-optional',available:true,linePage:true,existingLocalCallback:null},
  {name:'McpServerCalls',line:'tools',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
];
