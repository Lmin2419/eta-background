import { PangRouteDeclaration } from '../routeContract';
export const DESKTOP_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'DesktopSessions',line:'desktop',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'DesktopChat',line:'desktop',presentation:'page',argument:'local-id',available:true,linePage:true,existingLocalCallback:null},
  {name:'DesktopBridgeSettings',settingsRow:'desktop_title',line:'desktop',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'DesktopSchedules',line:'desktop',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
];
