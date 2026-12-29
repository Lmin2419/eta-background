// DesktopToolDetail.kt & DesktopToolPresentation.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {DeskPeer} from './deskPeer';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {compareLines,detailFor,splitCard,unifiedLines} from '../../../entry/src/main/ets/core/pang/desktop/desktopToolDetail';
import {toolExample} from '../../../entry/src/main/ets/core/pang/desktop/desktopToolExample';

test('the Android tool detail fixture links a later result back to its call and extracts one recommendation',()=>{
 const pending=mergeDesktopMessages([],toolExample.slice(2,6));
 const rows=mergeDesktopMessages(pending,toolExample.slice(0,4));
 const find=(seq:number)=>rows.find(row=>row.seq===seq)!;
 assert.equal(find(3).exit,1);
 assert.equal(find(4).descriptions?.[0].files[0].added,2);
 assert.equal(find(4).descriptions?.[0].files[0].deleted,1);
 assert.deepEqual(find(5).descriptions?.[0].todos.map(t=>t.status),['completed','in_progress','pending']);
 assert.equal(find(6).text,'修好了。');
 assert.equal(find(6).card?.id,'m1');
 const pendingCard='~~~action-card\n{"title":"t","brief":"b"}\n~~~';
 assert.equal(splitCard('m',pendingCard).card?.title,'t');
 assert.equal(splitCard('m','~~~action-card\n{').card,undefined);
 const nested='~~~txt\n'+pendingCard.replaceAll('~~~',String.fromCharCode(96).repeat(3))+'\n~~~';
 assert.equal(splitCard('m',nested).text,nested);
});
test('intended edits, created files, background, source links and numbered changes survive projection',()=>{
 const fields={file_path:'work.ts',edit:{oldText:'one\nold',newText:'one\nnew'},run_in_background:true,lines:3};
 const edit=detailFor({id:'e',name:'edit',fields});
 assert.deepEqual(edit.files[0].lines.map(l=>l.kind),['context','removed','added']);
 assert.equal(edit.background,true);
 const created=detailFor({id:'w',name:'write',fields},{operation:'create',sources:[{url:'https://example.invalid/text',title:'Ref'}]});
 assert.equal(created.created,3);assert.deepEqual(created.files,[]);
 assert.equal(created.sources[0].title,'Ref');
 assert.deepEqual(unifiedLines([{oldStart:2,newStart:3,lines:[' next','-old','+new']},{oldStart:9,newStart:8,lines:['+line']}]),[
   {kind:'context',old:2,next:3,text:'next'},{kind:'removed',old:3,text:'old'},{kind:'added',next:4,text:'new'},
   {kind:'gap',text:''},{kind:'added',next:8,text:'line'}]);
 assert.deepEqual(compareLines('a\nb\nx\nd','a\nx\nc\nd').map(l=>l.kind),['context','removed','context','added','context']);
 assert.equal(compareLines('x\n'.repeat(800),'y\n'.repeat(800)).length,1601);
});
test('only a confirmed current official plugin recommendation can be enabled, no duplicate act or prompt',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 const proposal={cardId:'a',title:'Add-on',brief:'Details',action:'enable_official_plugin'};
 peer.snapshot={cursor:9,items:toolExample,cards:[proposal]};
 let reply={status:'unconfirmed',reason:'not ready',phase:''};
 peer.reply=r=>r.op==='actionCards.act'?reply:undefined;
 const client=await peer.open(['action-cards']);
 const card=client.snapshot().cards[0];
 assert.equal(await client.actOnCard(card,'enable'),null);
 assert.equal(await client.actOnCard({...card,title:'Other'},'enable',true),null);
 assert.equal(peer.all('actionCards.act').length,0);
 const running=client.actOnCard(card,'enable',true);
 assert.equal(await client.actOnCard(card,'enable',true),null);
 assert.equal((await running)?.phase,'unconfirmed');
 assert.equal(await client.actOnCard(card,'enable',true),null);
 reply={status:'settled',reason:'',phase:'restart_required'};
 await client.actOnCard(client.snapshot().cards[0],'enable',true);
 assert.equal(client.snapshot().cards[0].phase,'restart_required');
 assert.equal(await client.actOnCard(client.snapshot().cards[0],'dismiss'),null);
 peer.push({t:'projection',sessionId:'desk',cards:[{...proposal,phase:'enabled'}]});
 assert.equal(client.snapshot().cards[0].phase,'enabled');
 assert.equal(peer.all('sessions.prompt').length,0);
 peer.push({t:'projection',sessionId:'desk',cards:[]});
 assert.equal(client.snapshot().cards.length,0);
});
