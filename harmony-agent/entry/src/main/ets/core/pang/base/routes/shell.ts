import { PangRouteDeclaration } from '../routeContract';
export const SHELL_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'Home',line:'shell',presentation:'page',argument:'none',available:true,existingLocalCallback:'home'},
  {name:'Settings',line:'shell',presentation:'window',argument:'none',available:true,existingLocalCallback:'settings'},
  {name:'AppearanceSettings',line:'shell',presentation:'window',argument:'none',available:true,existingLocalCallback:'appearance'},
  {name:'SettingsCategory',line:'shell',presentation:'window',argument:'category',available:false,existingLocalCallback:null},
  {name:'SettingsSearch',line:'shell',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
  {name:'Permissions',line:'shell',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'ui_permission_health_3048bb'},
  {name:'Onboarding',line:'shell',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'onboarding_title'},
  {name:'AssistantOverlaySettings',line:'shell',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'assistant_overlay_settings_title'},
  {name:'AssistantSettings',line:'shell',presentation:'window',argument:'none',available:false,existingLocalCallback:null},
];
