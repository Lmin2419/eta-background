import { PangRouteDeclaration } from '../routeContract';
// Metadata only; no tool or external operation is connected by this registry.
export const TOOL_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'Browser',line:'tools',presentation:'page',argument:'reserved-typed',available:false,existingLocalCallback:null},
  {name:'Tools',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'WebToolsSettings',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'Skills',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'Subagents',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'McpServers',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'McpServerDetail',line:'tools',presentation:'window',argument:'reserved-typed',available:false,existingLocalCallback:null},
  {name:'McpServerHost',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'McpServerCalls',line:'tools',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
];
