// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/roleplay/CharacterWorldbookTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { changeEntry, dialogueLines, editBook, emptyEntry, entryNumber, entryTokens, firstLine, resolveBook,
  unsupported, writeBook } from '../../../entry/src/main/ets/core/pang/library/worldbook';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { storyGuidance } from '../../../entry/src/main/ets/core/pang/library/story';
import { writeAndroidBackup, prepareAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';

function card(book:object):string{
  return JSON.stringify({spec:'chara_card_v2',data:{name:'角色',character_book:book,extensions:{extra:'saved'}}});
}
const length=(text:string)=>text.length;

test('Primary words, secondary conditions, recursion and duplicate entry IDs keep insertion order',()=>{
  const draft=editBook(card({recursive_scanning:true,scan_depth:2,entries:[
    {id:1,keys:['小镇'],content:'灯塔',enabled:true,insertion_order:2},
    {id:1,keys:['灯塔'],content:'小镇与海',enabled:true,insertion_order:1,position:'before_char'},
    {keys:['小镇'],secondary_keys:['夜晚'],selective:true,content:'夜景',enabled:true,insertion_order:3},
    {constant:true,content:'禁用',enabled:false},{keys:['不存在'],content:'不出现',enabled:true}]}));
  const result=resolveBook(draft,['我走进小镇','夜晚'],1000,length);
  assert.equal(result.beforeCharacter,'小镇与海');
  assert.equal(result.afterCharacter,'灯塔\n\n夜景');
  assert.equal(result.usedTokens,10);
  assert.equal(resolveBook(draft,['小镇','other','new'],1000).afterCharacter,'');
  assert.equal(resolveBook(draft,['小镇'],0).afterCharacter,'');
});
test('Disabled recursion and empty secondary keys never activate entries',()=>{
  const draft=editBook(card({entries:[{keys:['入口'],content:'暗号',enabled:true},
    {keys:['暗号'],content:'隐藏',enabled:true},
    {keys:['入口'],secondary_keys:[],selective:true,content:'空条件',enabled:true}]}));
  assert.equal(resolveBook(draft,['入口'],100,length).afterCharacter,'暗号');
});
test('Budget preserves complete constant entries, charges separators and honors explicit zero',()=>{
  const draft=editBook(card({token_budget:6,entries:[
    {constant:true,content:'常驻',enabled:true,insertion_order:9},
    {keys:['x'],content:'过长的完整条目',enabled:true,priority:100},
    {keys:['x'],content:'短句',enabled:true,insertion_order:1}]}));
  assert.equal(resolveBook(draft,['x'],100,length).afterCharacter,'短句\n\n常驻');
  assert.equal(resolveBook({...draft,tokenBudget:0},['x'],100,length).afterCharacter,'');
  assert.equal(resolveBook({...draft,tokenBudget:null},['x'],20,length).afterCharacter,'常驻');
  assert.equal(entryTokens('1234家🌘'),4);
});
test('Literal keywords, position aliases, case sensitivity, invalid and disabled regex',()=>{
  const draft=editBook(card({entries:[
    {keys:['A.B'],use_regex:true,content:'字面词',enabled:true,extensions:{position:0,case_sensitive:true}},
    {keys:['/hello/i'],content:'表达式',enabled:true},{keys:['/[bad/'],content:'无效',enabled:true},
    {keys:['/hello/i'],use_regex:false,content:'literal',enabled:true}]}));
  const result=resolveBook(draft,['A.B HELLO'],100,length);
  assert.equal(result.beforeCharacter,'字面词');assert.equal(result.afterCharacter,'');
  assert.deepEqual(draft.entries.map(unsupported),[[],['regex'],['regex'],[]]);
  assert.equal(resolveBook(draft,['a.b'],100,length).beforeCharacter,'');
  assert.equal(resolveBook(draft,['/hello/i'],100,length).afterCharacter,'literal');
});
test('Unsupported constant entries are never downgraded to unconditional prompts',()=>{
  const draft=editBook(card({entries:[
    {constant:true,content:'特殊位置',extensions:{position:4}},
    {constant:true,content:'条件逻辑',extensions:{selectiveLogic:2}},
    {constant:true,content:'概率',extensions:{useProbability:true,probability:30}},
    {constant:true,content:'分组',extensions:{group:'some-group'}},
    {constant:true,content:'冷却',extensions:{cooldown:2}},
    {constant:true,keys:['/(a+)+$/'],content:'表达式'},
    {constant:true,content:'正文',extensions:{position:1,selectiveLogic:0,probability:100,group:'',cooldown:null}},
    {constant:true,content:'@@stop',extensions:{triggers:['x'],match_whole_words:true,automation_id:'action'}}]}));
  assert.equal(resolveBook(draft,['a'.repeat(10000)+'!'],1000,length).afterCharacter,'正文');
  assert.deepEqual(draft.entries.map(unsupported),[['position'],['selective'],['probability'],['group'],['timing'],['regex'],[],
    ['decorator','extended','trigger','script']]);
});
test('Local edits preserve unknown fields, aliases, disabled entries, blank options and explicit zero',()=>{
  const source=card({token_budget:50,scan_depth:7,extra:['keep'],entries:[
    {comment:'Title',enabled:false,extensions:{position:1,probability:98},marker:'keep'},
    {keys:['x'],content:'x',insertion_order:1,position:'other'}]});
  const opened=editBook(source);
  assert.equal(writeBook(source,opened),source);
  const next=changeEntry(opened,0,entry=>{entry.position='before_char';entry.insertionOrder=9;entry.name='New';});
  next.tokenBudget=null;next.scanDepth=0;next.recursiveScanning=true;
  next.entries.push(emptyEntry(2));
  const saved=writeBook(source,next),body=JSON.parse(saved).data;
  assert.deepEqual(body.extensions,{extra:'saved'});
  assert.deepEqual(body.character_book.extra,['keep']);
  assert.deepEqual(body.character_book.entries[0],{name:'New',comment:'New',enabled:false,extensions:{position:0,probability:98},marker:'keep',
    insertion_order:9,position:'before_char'});
  assert.equal(opened.entries[0].name,'Title');assert.equal(opened.entries.length,2);
  assert.equal(body.character_book.entries[1].position,'other');
  assert.equal(body.character_book.entries[2].insertion_order,2);
  assert.equal('token_budget' in body.character_book,false);
  assert.equal(body.character_book.scan_depth,0);
  assert.equal(entryNumber('0'),0);assert.equal(entryNumber(''),null);
  assert.equal(entryNumber('-1'),null);assert.equal(entryNumber('2147483648'),null);
  assert.throws(()=>writeBook(source,{...next,scanDepth:-1}));
});
test('Request projection scans dialogue only and honors depth after macro expansion',()=>{
  const lines=dialogueLines([{role:'tool',content:'tool'},{role:'user',content:'transient',_eta_observation:true},
    {role:'assistant',content:'summary',_eta_context_summary:true},{role:'assistant',content:'step',tool_calls:[{id:'1',type:'function',function:{name:'test',arguments:''}}]},
    {role:'user',content:[{type:'text',text:'hello'}]},{role:'assistant',content:'yes'}],'followup');
  assert.deepEqual(lines,['hello','yes','followup']);
  const context={characterId:'id',characterName:'Alice',userDescription:'',userName:'Visitor',
    cardSnapshotJson:card({token_budget:1,entries:[{constant:true,content:'{{char}}'}]})};
  assert.doesNotMatch(storyGuidance(context,''),/补充世界设定/);
});
test('A failed local save cannot overwrite a previously opened or concurrently edited worldbook',async()=>{
  let raw='',failure=false;
  const storage={read:async()=>raw,write:async(s:string)=>{if(failure)throw Error('disk full');raw=s;}};
  const repo=new PangLocalRoleRepository(storage,()=> 'a');
  const before=await repo.save({name:'old',description:'',cardJson:card({name:'v1'})},null);
  failure=true;
  await assert.rejects(repo.save({name:'old',description:'',cardJson:card({name:'v2'})},before.record));
  const reopen=new PangLocalRoleRepository(storage,()=> 'b');
  assert.equal(editBook((await reopen.list())[0].cardJson).name,'v1');
  failure=false;
  await reopen.save({name:'old',description:'',cardJson:card({name:'v2'})},before.record);
  await assert.rejects(repo.save({name:'old',description:'',cardJson:card({name:'v3'})},before.record));
  assert.equal(editBook((await reopen.list())[0].cardJson).name,'v2');
});
test('Home chat requests use the frozen saved worldbook, backups retain it, unrelated chats stay clean',async()=>{
  const c=previewController(true);await c.initialize();
  const repo=c.ports.localRoles!;
  const {record}=await repo.save({name:'Orbit',description:'orbital',cardJson:card({scan_depth:1,entries:[
    {keys:['star'],content:'entry-{{char}}',position:'before_char'}]})},null);
  const requests:string[]=[];
  c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){requests.push(body);return JSON.stringify({choices:[
    {message:{role:'assistant',content:'done'},finish_reason:'stop'}]});}});
  c.ports.profiles.document.profiles[0].streaming=false;
  c.navigate('settings');c.openSettingsCategory('Tools');assert.ok(c.openLinePage('Characters'));
  assert.ok(c.openLinePage('CharacterDetail',record.id));assert.ok(await c.startCharacterChat(record,true));
  await repo.save({name:'Orbit',description:'orbital',cardJson:card({name:'later'})},record);
  async function send(text:string){c.runtime.start(c.snapshot().chat.id,text,'preview','示例模型');await c.runtime.idle();}
  await send('star');await send('moon');await c.newConversation();await send('star');
  assert.match(requests[0],/entry-Orbit/);assert.doesNotMatch(requests[1],/entry-Orbit/);assert.doesNotMatch(requests[2],/entry-Orbit/);
  const roles=await repo.list();roles[0].favorite=true;
  const raw=await writeAndroidBackup(c.ports.chats.snapshot(),c.ports.profiles.document,'',roles,
    {put:async()=>{},get:async()=>'',remove:async()=>{}},Date.now(),await repo.notes());
  const restored=prepareAndroidBackup(raw,()=> 'restored');
  assert.equal(editBook(restored.roles![0].cardJson).name,'later');
  assert.equal(restored.roles![0].favorite,true);
  const story=restored.chats.conversations.find(item=>item.story)?.story;
  assert.ok(story);
  assert.equal(editBook(story.cardSnapshotJson).entries[0].content,'entry-{{char}}');
});

test('editor rows summarize only the first nonblank line, keeping the saved body intact',()=>{
  const full='  \r\n'+'a'.repeat(79)+'星末\nsecond paragraph';
  assert.equal(firstLine(full),'a'.repeat(79)+'星');
  assert.equal(firstLine('\r \n\r\n'),'');
  assert.equal(firstLine('  keep this indentation\rnext'),'  keep this indentation');
  assert.equal(full.endsWith('星末\nsecond paragraph'),true);
});
