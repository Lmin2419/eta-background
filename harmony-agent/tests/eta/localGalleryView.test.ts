import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../entry/src/main/ets/core/conversations';
import { readLocalGallery, localGalleryView, localGallerySourceId } from '../../entry/src/main/ets/core/eta/presentation/localGalleryView';
import { CatalogEntry } from '../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';

test('gallery reads existing repository snapshot, checks latest local identity, no writes or reads',async()=>{
  let raw=''; let reads=0; let writes=0; let sequence=0;
  const storage={read:async()=>{reads++;return raw;},write:async(value:string)=>{raw=value;writes++;}};
  const repo=new ConversationRepository(storage,()=>String(++sequence),()=>sequence+1);
  await repo.load(); const id=await repo.create();
  const turn=await repo.begin(id,'synthetic prompt','fixture','','chat');
  const reply='```html\n<html><title>Local fixture</title><script>throw Error("not executed")</script></html>\n```';
  await repo.progress(id,turn.turnId,reply);
  assert.equal(readLocalGallery(repo).entries.length,0);
  await repo.finish(id,turn.turnId,'completed',reply);
  const beforeReads=reads,beforeWrites=writes;
  const projected=readLocalGallery(repo);
  const selected=localGalleryView(projected,'LOCAL','page',1).entries[0];
  assert.equal(localGallerySourceId(repo.snapshot(),selected),id);
  assert.equal(localGalleryView(projected,'not executed',null,1).total,0);
  assert.equal(reads,beforeReads); assert.equal(writes,beforeWrites);
  await repo.remove(id);
  assert.equal(localGallerySourceId(repo.snapshot(),selected),null);
  assert.equal(readLocalGallery(repo).entries.length,0);
});

test('bounded visible rows, title/type search, full or partial catalog preserved',()=>{
  const entries:CatalogEntry[]=Array.from({length:85},(_,i)=>({id:String(i),reference:{
    conversationId:'fixture',turnId:'fixture',offset:i,kind:i%2===0?'page':'chart'},title:'Fixture '+i,time:i}));
  const catalog={entries,complete:false};
  const first=localGalleryView(catalog,'',null,1);
  assert.equal(first.entries.length,40);assert.equal(first.total,85);assert.equal(first.more,true);assert.equal(first.complete,false);
  assert.equal(localGalleryView(catalog,'',null,2).entries.length,80);
  assert.equal(localGalleryView(catalog,'',null,3).more,false);
  assert.equal(localGalleryView(catalog,'',null,NaN).entries.length,40);
  assert.equal(localGalleryView(catalog,'',null,-1).entries.length,40);
  assert.equal(localGalleryView(catalog,'fixture 1','chart',1).total,6);
  assert.equal(localGalleryView(catalog,'hidden',null,1).total,0);
  assert.equal(localGalleryView({entries,complete:true},'',null,1).complete,true);
});
