import test from 'node:test';
import assert from 'node:assert/strict';
import { emptyShellState, ShellState } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { localArtifactCatalog } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { canReadGalleryFull, GalleryFullOwner, galleryPreviewBack } from '../../../entry/src/main/ets/core/pang/data/galleryFullOwner';
function ready():ShellState{return {...emptyShellState(),ready:true,screen:'gallery'};}
async function fixture(){let raw='',seq=0;const store={read:async()=>raw,write:async(v:string)=>{raw=v;}};const repo=new ConversationRepository(store,()=>String(++seq),()=>1000);await repo.load();const id=await repo.create('synthetic-profile','chat');const turn=await repo.begin(id,'Synthetic local table','fixed-model','synthetic-profile','chat','fixed-turn');const body='A,B,C,D\r\n1,2,3,4\r\n5,6,7,8\r\n9,10,11,12\r\n13,14,15,16\r\n17,18,19,20\r\n21,22,23,24\r\n25,26,27,28\r\n29,30,31,32\r\n33,34,35,36\r\n';await repo.finish(id,turn.turnId,'completed','```csv\r\n'+body+'```');const reopened=new ConversationRepository(store,()=>String(++seq),()=>2000);await reopened.load();const entry=localArtifactCatalog(reopened.snapshot()).entries[0];assert.equal(entry.reference.kind,'table');return{repo:reopened,entry,id,body};}
test('all gallery ownership, route, active run, busy and overlay facts fail closed',()=>{
 const state=ready();assert.equal(canReadGalleryFull(state,true,false),true);assert.equal(canReadGalleryFull(state,false,false),false);assert.equal(canReadGalleryFull(state,true,true),false);
 for(const patch of [{ready:false},{screen:'chat'},{busy:true},{drawer:true},{sheet:'models'},{sheet:'catalog'},{localPanel:{kind:'history'}},{mutation:{}},{paneMutation:{}}])assert.equal(canReadGalleryFull({...state,...patch} as ShellState,true,false),false);
});
test('real selected current reopened repository: exact item read only after gallery guard, stale/forged selection refuses',async()=>{
 const f=await fixture();const owner=new GalleryFullOwner();let allowed=false,reads=0;const access=owner.attach(()=>allowed,id=>{reads++;assert.equal(id,f.id);return f.repo.get(id)??null;},()=>false,()=>{});
 assert.equal(access.read(f.entry),null);assert.equal(reads,0);allowed=true;
 assert.equal(access.read({...f.entry,reference:{...f.entry.reference,kind:'chart'}}),null);assert.equal(reads,0);
 const view=access.read(f.entry);assert.equal(view?.body,f.body);assert.equal(view?.reference.conversationId,f.id);assert.equal(reads,1);
 assert.equal(access.read({...f.entry,title:'outside current selection'}),null);
 assert.equal(access.read({...f.entry,time:f.entry.time+1}),null);
 const before=reads;assert.equal(access.read({...f.entry,id:'forged-id'}),null);assert.equal(access.read({...f.entry,reference:{...f.entry.reference,conversationId:'forged-source'}}),null);assert.equal(reads,before);
 await f.repo.remove(f.id);assert.equal(access.read(f.entry),null);
});
test('old mount cannot read or consume back, stale release cannot clear new mount, guarded back order',async()=>{
 const f=await fixture(),owner=new GalleryFullOwner();let allowed=true,reads=0,oldSync=0,full=true,sample=true,backSteps:string[]=[];
 const old=owner.attach(()=>allowed,id=>{reads++;return f.repo.get(id)??null;},()=>{assert.fail('stale back');},()=>{oldSync++;});
 const current=owner.attach(()=>allowed,id=>{reads++;return f.repo.get(id)??null;},()=>{const step=galleryPreviewBack(full,sample);backSteps.push(step);if(step==='full'){full=false;return true;}if(step==='sample'){sample=false;return true;}return false;},()=>{});
 assert.equal(oldSync,1);assert.equal(old.allowed(),false);assert.equal(old.read(f.entry),null);assert.equal(reads,0);old.release();assert.equal(current.allowed(),true);
 allowed=false;assert.equal(owner.back(),false);assert.deepEqual(backSteps,[]);assert.equal(current.read(f.entry),null);assert.equal(reads,0);allowed=true;
 assert.equal(owner.back(),true);assert.equal(owner.back(),true);assert.equal(owner.back(),false);assert.deepEqual(backSteps,['full','sample','gallery']);current.release();assert.equal(current.read(f.entry),null);assert.equal(owner.back(),false);
});

test('only actual top registered ArtifactLibrary can own a nested route full preview',()=>{
  const state=ready(),gallery={name:'ArtifactLibrary',argument:''} as const,other={name:'ModelPresets',argument:''} as const;
  assert.equal(canReadGalleryFull({...state,screen:'chat',linePages:[gallery]},true,false),true);
  assert.equal(canReadGalleryFull({...state,linePages:[gallery,other]},true,false),false);
  assert.equal(canReadGalleryFull({...state,linePages:[other]},true,false),false);
  assert.equal(canReadGalleryFull({...state,screen:'chat',linePages:[gallery],localPanel:{kind:'history'}},true,false),false);
});
