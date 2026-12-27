import { PangRouteDeclaration } from '../routeContract';
export const LIBRARY_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'Memory',line:'library',presentation:'window',argument:'none',available:true,existingLocalCallback:'memory'},
  {name:'Characters',line:'library',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'eta_characters'},
  {name:'CharacterDetail',line:'library',presentation:'page',argument:'local-id',available:true,linePage:true,existingLocalCallback:null},
  {name:'CharacterEditor',line:'library',presentation:'page',argument:'local-id-optional',available:true,linePage:true,existingLocalCallback:null},
  {name:'CharacterPersona',line:'library',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'CharacterMemory',line:'library',presentation:'window',argument:'local-id',available:true,linePage:true,existingLocalCallback:null},
];
