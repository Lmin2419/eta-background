// Ported from agent/terminal/FileActivityPayload.kt and ui/components/FileActivityPresentation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { productTools } from '../../../entry/src/main/ets/core/foundation/productTools';
import { TaskEvidence } from '../../../entry/src/main/ets/core/pang/tasks/taskEvidence';
import { copyFileActivity,showFullFileActivity,activitySnapshot, fileChanges, fileRows, identifyToolStep, inlineFileRows, workspaceGlob } from '../../../entry/src/main/ets/core/pang/chat/fileActivity';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { toolOutcome, toolSummary } from '../../../entry/src/main/ets/core/toolSummary';

function fixture(){
  let index='',serial=0,granted=true,number=0;
  const files=new Map([['notes.md','one\ntwo\nthree'],['MEMORY.md','never read'],['other.txt','two\nTwo']]);
  const copies=new Map<string,string>();
  const open=()=>new TaskEvidence({read:async()=>index,write:async text=>{index=text;}},{
    select:async()=>undefined,open:async()=> 'unavailable',photo:async()=>'',
    write:async(id,data)=>{copies.set(id,String(data));},
    read:async id=>copies.get(id)||'',discard:async id=>{copies.delete(id);}
  },()=> '00000000-0000-4000-8000-'+String(++serial).padStart(12,'0'));
  const store=open(),approvals:string[]=[];
  const tools=productTools({cancel(){},get:async()=>'',post:async()=>''},{
    foreground:()=>true,calendar:async()=>1,status:async()=>'',contact:async()=>'',location:async()=>''
  },{
    list:async()=>Array.from(files,([name,text])=>({name,size:text.length,modifiedAt:1})),
    read:async name=>{assert.notEqual(name,'MEMORY.md');return files.get(name)!;},
    write:async(name,body)=>{files.set(name,body);},remove:async()=>assert.fail()
  },async label=>{approvals.push(label);return granted;});
  const attached=store.attach(tools,'chat',()=> 'turn',()=>[],()=>assert.fail('evidence write failed'));
  async function call(name:string,args:Record<string,unknown>){
    const ref={owner:'chat',turn:'turn',step:'step_0_'+ ++number};
    identifyToolStep(args,ref.step);
    const result=await attached.device.execute(name,args,new RunControl());
    const row=await open().activity(ref);
    return {result,row,ref};
  }
  return {call,open,store,copies,files,approvals,index:()=>index,deny:()=>{granted=false;}};
}

test('workspace reads, true line matches, listing, single-file metadata and globs retain only private local receipts',async()=>{
  const f=fixture(),read=await f.call('file_read',{name:'notes.md'});
  assert.equal(read.row?.text,'one\ntwo\nthree');
  assert.doesNotMatch(f.index(),/three|one|notes.md/);
  assert.doesNotMatch(toolOutcome('file_read',read.result),/three/);
  assert.equal(await f.open().activity({...read.ref,owner:'different'}),undefined);
  assert.equal(await f.open().activity({...read.ref,turn:'different'}),undefined);
  const search=(await f.call('file_search',{query:'two'})).row!;
  assert.equal(search.matches?.length,3);
  assert.deepEqual(search.matches?.map(m=>m.line),[2,1,2]);
  assert.equal((await f.call('file_list',{})).row?.entries?.length,2);
  assert.equal((await f.call('file_list',{name:'notes.md'})).row?.bytes,13);
  assert.equal((await f.call('file_list',{pattern:'*es.?d'})).row?.entries?.[0].name,'notes.md');
  assert.equal((await f.call('file_list',{pattern:'*.pdf'})).row?.entries?.length,0);
  for(const name of ['.hidden','../x','MEMORY.md'])await assert.rejects(f.call('file_list',{name}));
  assert.equal(await f.open().activity(read.ref).then(x=>x?.text),read.row?.text);
  await f.store.clear(async()=>{f.copies.clear();});
  assert.equal(await f.open().activity(read.ref),undefined);
});
test('append, edit and overwrite share foreground approval and capture exact write-time state',async()=>{
  const f=fixture(),args={name:'notes.md',append:true,text:'\nfour'};
  const added=await f.call('file_write',args);
  assert.equal(added.row?.kind,'append');
  assert.equal(f.files.get('notes.md'),'one\ntwo\nthree\nfour');
  assert.ok(f.approvals[0].includes('追加'));
  assert.doesNotMatch(toolSummary('file_write',JSON.stringify(args)),/four/);
  const edited=await f.call('file_edit',{name:'notes.md',old_text:'two',new_text:'next'});
  assert.equal(edited.row?.kind,'edit');
  assert.deepEqual(fileRows(edited.row!).map(r=>r.mark+r.text),[' one','-two','+next',' three',' four']);
  const overwritten=await f.call('file_write',{name:'notes.md',text:'replacement'});
  assert.equal(overwritten.row?.text,'replacement');
  assert.equal((await f.open().activity(edited.ref))?.text,'one\nnext\nthree\nfour');
  assert.doesNotMatch(f.index(),/replacement|next|four/);
  f.deny();
  assert.equal((await f.call('file_write',args)).row,undefined);
  assert.equal(f.files.get('notes.md'),'replacement');
  assert.equal(f.approvals.length,4);
});
test('preview folds preserve both ends while private full content and first/last diff lines stay available',()=>{
  const body={kind:'read' as const,path:'log.txt',text:Array.from({length:22},(_,i)=>'line '+i).join('\n')};
  const rows=inlineFileRows(body);
  assert.equal(rows.length,11);assert.equal(rows[0].text,'line 0');assert.equal(rows.at(-1)?.text,'line 21');
  assert.equal(fileRows(body).length,22);
  const large=JSON.parse(activitySnapshot(body,120));
  assert.equal(large.truncated,true);assert.match(large.text,/^line 0.*line 21$/s);
  assert.equal(workspaceGlob('*a?','🪴a木'),true);
  assert.equal(workspaceGlob('../*','../notes'),false);
  const diff=fileChanges('one\na\nb\nc','one\nx\nb\ny');
  assert.deepEqual(diff.filter(row=>row.mark!== ' ').map(row=>row.mark+row.text),['-a','+x','-c','+y']);
});

test('copy preserves full content, original names and diff signs without annotated UI line numbers',()=>{
  const raw=Array.from({length:8},(_,i)=>'line '+i).join('\n');
  const read={kind:'read' as const,path:'notes',text:raw};
  assert.equal(copyFileActivity(read),raw);
  assert.ok(showFullFileActivity(read,fileRows(read)));
  assert.equal(copyFileActivity({kind:'edit',path:'x',before:'start\nold',text:'start\nnew'}),'  start\n- old\n+ new');
  assert.equal(copyFileActivity({kind:'glob',path:'',entries:[{name:'A',size:1},{name:'B',size:2}]}),'A\nB');
  assert.equal(copyFileActivity({kind:'grep',path:'',matches:[{name:'notes',line:9,text:'word'}]}),'notes:9: word');
  const short={...read,text:'123'};
  assert.equal(showFullFileActivity(short,fileRows(short)),false);
  assert.equal(showFullFileActivity({...short,truncated:true},fileRows(short)),true);
  const long={...read,text:'a'.repeat(47)};
  assert.equal(showFullFileActivity(long,fileRows(long)),true);
});
