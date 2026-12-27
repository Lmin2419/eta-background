import { PangRouteDeclaration } from '../routeContract';
export const DATA_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'LocalDiagnostics',line:'data',presentation:'window',argument:'none',available:true,existingLocalCallback:'localDiagnostics'},
  {name:'DataBackup',line:'data',presentation:'window',argument:'none',available:false,existingLocalCallback:null,settingsRow:'data_backup_title'},
  {name:'ArtifactLibrary',line:'data',presentation:'page',argument:'reserved-typed',available:false,existingLocalCallback:null},
];
