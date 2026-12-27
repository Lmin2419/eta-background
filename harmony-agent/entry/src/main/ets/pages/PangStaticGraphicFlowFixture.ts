// Test-only standalone app-shell fixture, committed synthetic local sources.
// No real model, file, URL, browser, credentials or execution.
import { FoundationController } from '../core/foundation/controller';
import { ConversationRepository,ConversationStorage } from '../core/conversations';
import { DraftRepository } from '../core/drafts';
import { ProfileRepository } from '../core/profiles';
import type { ProductGalleryFlowFixture } from './PangProductGalleryFlowFixture';

export const SAFE_GRAPHIC='<svg viewBox="0 0 200 100"><rect x="20" y="10" width="60" height="32" fill="#C62828"/><circle cx="140" cy="60" r="20" fill="#1565C0"/></svg>';
const UNSUPPORTED_GRAPHIC='<svg><text>Inert unsupported source</text></svg>';
function memory():ConversationStorage {let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};}
export async function createStaticGraphicFlowFixture():Promise<ProductGalleryFlowFixture>{
  let seq=0,requests=0,now=new Date(2026,0,3,8).getTime();
  const next=():string=>'graphic-own-'+(++seq);
  const storage=memory();
  const chats=new ConversationRepository(storage,next,()=>now);await chats.load();
  const inert=await chats.create('','chat');
  let turn=await chats.begin(inert,'Synthetic unsupported vector source','','','chat','static-inert-run');
  await chats.finish(inert,turn.turnId,'completed','\x60\x60\x60svg\n'+UNSUPPORTED_GRAPHIC+'\n\x60\x60\x60');
  now+=1000;
  const safe=await chats.create('','chat');
  turn=await chats.begin(safe,'Synthetic supported vector source','','','chat','static-safe-run');
  await chats.finish(safe,turn.turnId,'completed','\x60\x60\x60svg\n'+SAFE_GRAPHIC+'\n\x60\x60\x60');
  now+=1000;
  const home=await chats.create('','chat');
  turn=await chats.begin(home,'Synthetic vector gallery route question','','','chat');
  await chats.finish(home,turn.turnId,'completed','Synthetic vector gallery route answer');
  await chats.select(home);
  const reopened=new ConversationRepository(storage,next,()=>now);await reopened.load();
  const profiles=new ProfileRepository(memory(),{put:async()=>{throw Error('No fixture credentials');},
    get:async()=>{throw Error('No fixture credentials');},remove:async()=>{throw Error('No fixture credentials');}},next);
  const drafts=new DraftRepository(memory());
  const controller=new FoundationController({chats:reopened,profiles,drafts,uuid:next,
    transport:()=>({post:async()=>{requests++;throw Error('No fixture requests');},cancel:()=>{}}),
    paneDate:()=>({now,locale:'zh',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'昨天',recentLabel:'最近',
      formatter:{calendarDate:(ms:number)=>{const d=new Date(ms);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},
      format:(ms:number)=>new Date(ms).toISOString().slice(11,16),mediumDate:(ms:number)=>new Date(ms).toISOString().slice(0,10)}}),
    load:async()=>{await profiles.load();await drafts.load();}});
  return {controller,rejectedRequests:()=>requests,tableId:'',webId:inert};
}
