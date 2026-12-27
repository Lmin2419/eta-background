// Test-only own-app app-shell gallery fixture. Reuses the existing five-item
// fabricated catalog; no file/URL, model request, tool dispatch or web rendering
// is involved in the gallery filter/preview checks. Start with ordinary text chat.
import { FoundationController } from '../core/foundation/controller';
import { DraftRepository } from '../core/drafts';
import { ProfileRepository } from '../core/profiles';
import { createLocalLibraryFixture } from './PangLocalLibraryFixture';

export interface ProductGalleryFlowFixture {
  controller:FoundationController;
  rejectedRequests:()=>number;
  tableId:string;
  webId:string;
}
export async function createProductGalleryFlowFixture():Promise<ProductGalleryFlowFixture>{
  const fixture=await createLocalLibraryFixture(),chats=fixture.repository;
  let seq=0,requests=0;
  const next=():string=>'product-gallery-'+(++seq);
  const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const profiles=new ProfileRepository(memory(),{put:async()=>{throw Error('No fixture credentials');},
    get:async()=>{throw Error('No fixture credentials');},remove:async()=>{throw Error('No fixture credentials');}},next);
  const drafts=new DraftRepository(memory());
  const home=await chats.create('','chat'),turn=await chats.begin(home,'Synthetic gallery route question','','','chat');
  await chats.finish(home,turn.turnId,'completed','Synthetic gallery route answer');
  await chats.rename(home,'Synthetic gallery route');
  const now=new Date(2026,0,3,12).getTime();
  const controller=new FoundationController({chats,profiles,drafts,uuid:next,
    transport:()=>({post:async()=>{requests++;throw Error('No fixture requests');},cancel:()=>{}}),
    paneDate:()=>({now,locale:'zh',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'昨天',recentLabel:'最近',
      formatter:{calendarDate:(ms:number)=>{const d=new Date(ms);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},
      format:(ms:number)=>new Date(ms).toISOString().slice(11,16),mediumDate:(ms:number)=>new Date(ms).toISOString().slice(0,10)}}),
    load:async()=>{await profiles.load();await drafts.load();}});
  return {controller,rejectedRequests:()=>requests,tableId:fixture.tableId,webId:fixture.webId};
}
