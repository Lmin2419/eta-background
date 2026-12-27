// Synthetic own-app Previewer fixture only. Real ConversationRepository persistence,
// deterministic clock and fixed local source identities. No model/file/network activity.
import { ConversationRepository, ConversationStorage } from '../core/conversations';
import { selectedCsvFixtureReply } from './PangSelectedCsvFixture';
export class LibraryFixtureStore implements ConversationStorage {
  private raw:string='';
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}
export interface LibraryFixtureSource {store:LibraryFixtureStore;repository:ConversationRepository;}
export interface LibraryFixture extends LibraryFixtureSource {tableId:string;webId:string;archiveId:string;}
export interface NumberLibraryFixture extends LibraryFixtureSource {numberId:string;}
export async function createLocalLibraryFixture():Promise<LibraryFixture>{
  const store=new LibraryFixtureStore();let sequence=0;let now=new Date(2026,0,1,12).getTime();const next=():string=>'gallery-own-'+String(++sequence);
  const repo=new ConversationRepository(store,next,()=>now);await repo.load();
  const archiveId=await repo.create('fixture-profile','chat');let turn=await repo.begin(archiveId,'Synthetic archive source','fixed-model','fixture-profile','chat','archive-run');
  await repo.finish(archiveId,turn.turnId,'completed','```chart\n{"kind":"bar","title":"Gallery archive chart","data":[["A",-5],["B",10]]}\n```\n```chart\n{"kind":"number","title":"Unclosed forbidden chart","data":[["A",3]]}');
  await repo.setListFlag(archiveId,'archived',true);
  now=new Date(2026,0,2,12).getTime();const tableId=await repo.create('fixture-profile','chat');turn=await repo.begin(tableId,'Synthetic table source','fixed-model','fixture-profile','chat','table-run');
  await repo.finish(tableId,turn.turnId,'completed',selectedCsvFixtureReply());
  const webId=await repo.create('fixture-profile','chat');turn=await repo.begin(webId,'Synthetic web source','fixed-model','fixture-profile','chat','web-run');
  await repo.finish(webId,turn.turnId,'completed','```html\n<html><title>Gallery local web</title><body>Only inert source</body></html>\n```\n```svg\n<svg><text>Gallery graphic inert source</text></svg>\n```');
  now=new Date(2026,0,3,12).getTime();const removed=await repo.create('fixture-profile','chat');turn=await repo.begin(removed,'Synthetic deleted source','fixed-model','fixture-profile','chat','removed-run');
  await repo.finish(removed,turn.turnId,'completed','```chart\n{"kind":"number","title":"Deleted forbidden chart","data":[["A",9]]}\n```');await repo.remove(removed);
  const interrupted=await repo.create('fixture-profile','chat');turn=await repo.begin(interrupted,'Synthetic interrupted source','fixed-model','fixture-profile','chat','interrupted-run');
  await repo.progress(interrupted,turn.turnId,'```chart\n{"kind":"number","title":"Interrupted forbidden chart","data":[["A",8]]}\n```');await repo.select(webId);
  const reopened=new ConversationRepository(store,next,()=>now);await reopened.load();
  return {store,repository:reopened,tableId,webId,archiveId};
}
/** Real selected local ID persistence witness. It does not render or impersonate chat. */
export async function selectFixtureSource(fixture:LibraryFixtureSource,id:string):Promise<boolean>{
  if(!fixture.repository.get(id))return false;
  await fixture.repository.select(id);
  const reopened=new ConversationRepository(fixture.store,()=> 'unused-repeat-fixture-id');await reopened.load();
  if(reopened.selectedId!==id||!reopened.get(id))return false;
  fixture.repository=reopened;return true;
}

/** Separate one-artifact fixture. The existing five-item gallery and its forbidden
 * chart examples stay unchanged; this data is never part of the normal fixture.
 */
export async function createNumberLibraryFixture():Promise<NumberLibraryFixture>{
  const store=new LibraryFixtureStore();let sequence=0;
  const next=():string=>'number-own-'+String(++sequence);
  const now=()=>new Date(2026,0,2,12).getTime();
  const repo=new ConversationRepository(store,next,now);await repo.load();
  const numberId=await repo.create('fixture-profile','chat');
  const turn=await repo.begin(numberId,'Synthetic one-number source','fixed-model','fixture-profile','chat','number-run');
  await repo.finish(numberId,turn.turnId,'completed','```chart\n{"kind":"number","title":"Gallery number chart","data":[["Exact number label",999999999999999]]}\n```');
  const reopened=new ConversationRepository(store,next,now);await reopened.load();
  return {store,repository:reopened,numberId};
}
