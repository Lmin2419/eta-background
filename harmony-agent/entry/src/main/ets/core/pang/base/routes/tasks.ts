import { PangRouteDeclaration } from '../routeContract';
export const TASK_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'EvidenceStorage',line:'tasks',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'task_evidence_storage'},
  {name:'Tasks',line:'tasks',presentation:'window',argument:'reserved-typed',available:true,existingLocalCallback:null,linePage:true},
  {name:'ScheduledTasks',line:'tasks',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'route_scheduled_tasks'},
  {name:'ScheduledTaskDetail',line:'tasks',presentation:'window',argument:'local-id',available:true,linePage:true,existingLocalCallback:null},
  {name:'ScheduledTaskEditor',line:'tasks',presentation:'window',argument:'reserved-typed',available:true,linePage:true,existingLocalCallback:null},
];
