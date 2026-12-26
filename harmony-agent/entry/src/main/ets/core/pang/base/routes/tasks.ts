import { PangRouteDeclaration } from '../routeContract';
export const TASK_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'Tasks',line:'tasks',presentation:'window',argument:'reserved-typed',available:false,existingLocalCallback:null},
  {name:'ScheduledTasks',line:'tasks',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'ScheduledTaskDetail',line:'tasks',presentation:'window',argument:'local-id',available:false,existingLocalCallback:null},
  {name:'ScheduledTaskEditor',line:'tasks',presentation:'window',argument:'reserved-typed',available:false,existingLocalCallback:null},
];
