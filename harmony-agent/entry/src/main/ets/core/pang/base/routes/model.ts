import { PangRouteDeclaration } from '../routeContract';
export const MODEL_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'ModelProviders',line:'model',presentation:'window',argument:'none',available:true,existingLocalCallback:'providers'},
  {name:'ModelProviderDetail',line:'model',presentation:'window',argument:'local-id',available:true,existingLocalCallback:'providerDetail'},
  {name:'Usage',line:'model',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'ModelProviderNew',line:'model',presentation:'window',argument:'reserved-typed',available:true,linePage:true,existingLocalCallback:null},
  {name:'ModelPresets',line:'model',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'model_presets_title'},
  {name:'CommunityCatalog',line:'model',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'CommunityCatalogProvider',line:'model',presentation:'window',argument:'local-id',available:true,linePage:true,existingLocalCallback:null},
];
