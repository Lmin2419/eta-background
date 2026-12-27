import { PangRouteDeclaration } from '../routeContract';
export const MEDIA_ROUTES:readonly PangRouteDeclaration[] = [
  {name:'ImageGenSettings',line:'media',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'image_gen_settings_title'},
  {name:'ImageGenGallery',line:'media',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'SpeechSettings',line:'media',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null,settingsRow:'speech_settings_title'},
  {name:'SpeechRecognition',line:'media',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'SpeechSynthesis',line:'media',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
  {name:'SpeechOss',line:'media',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null},
];
