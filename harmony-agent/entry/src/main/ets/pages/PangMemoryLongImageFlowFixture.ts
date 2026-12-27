// Test-only fabricated ordinary selected messages. No repository, storage,
// files, credentials, network, tools, or product registration.
import type { ChatTurn,Conversation } from '../core/conversations';
function turn(id:string,request:string,reply:string):ChatTurn{
  return {id,request,reply,status:'completed',mode:'chat',modelLabel:'NOT SELECTED MODEL METADATA',startedAt:1000,steps:[],notice:'',reasoning:'DO NOT RENDER REASONING'};
}
export function memoryLongImageFixture():Conversation{
  return {id:'long-image-own',title:'Preview fixture',createdAt:1000,updatedAt:1000,profileId:'',mode:'chat',turns:[
    turn('first','Selected question: 中文问候','Selected answer: 中文和日本語。\nThis sentence is deliberately long enough to wrap across native measured lines without losing a word.'),
    turn('second','DO NOT RENDER UNSELECTED QUESTION','Selected closing answer: END OF BITMAP')
  ]};
}
