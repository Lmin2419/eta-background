import { PangRouteDeclaration } from '../routeContract';
export const DATA_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'LocalDiagnostics',line:'data',presentation:'window',argument:'none',available:true,existingLocalCallback:null,linePage:true},
  {name:'DataBackup',line:'data',presentation:'window',argument:'none',available:true,existingLocalCallback:null,linePage:true,settingsRow:'data_backup_title'},
  {name:'ArtifactLibrary',line:'data',presentation:'page',argument:'none',available:true,existingLocalCallback:null,linePage:true},
];
