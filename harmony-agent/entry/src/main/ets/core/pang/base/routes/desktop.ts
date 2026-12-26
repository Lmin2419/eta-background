import { PangRouteDeclaration } from '../routeContract';
// Reserved labels only. No connection, remote address, protocol or execution.
export const DESKTOP_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'DesktopSessions',line:'desktop',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'DesktopChat',line:'desktop',presentation:'page',argument:'reserved-typed',available:false,existingLocalCallback:null},
  {name:'DesktopBridgeSettings',line:'desktop',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'DesktopSchedules',line:'desktop',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
];
