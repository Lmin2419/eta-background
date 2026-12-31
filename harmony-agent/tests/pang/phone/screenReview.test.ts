// 逐步复盘：不泄漏内容、打码、保留上限、导出名单。
import test from 'node:test';
import assert from 'node:assert/strict';
import {byDay,daysAgo,exportReview,finalStatus,frameAllowed,maskPixels,phaseValues,ReviewArchive,ReviewFile,ReviewTask,REVIEW_AGE,ScreenReview,stepMap,stepReason,stepWhy} from '../../../entry/src/main/ets/core/pang/phone/screenReview';
import {defaultSafety} from '../../../entry/src/main/ets/core/pang/phone/actionSafety';
import {Json} from '../../../entry/src/main/ets/core/pang/phone/screenTable';
import {ScreenRow} from '../../../entry/src/main/ets/core/pang/phone/screenTable';

const node=(index:number,text:string,more:Json={}):Json=>({index,text,desc:'',bounds:`[0,${index*100}][500,${index*100+90}]`,clickable:true,enabled:true,package:'com.example.chat',...more});
const nodes=[node(0,'设置'),node(1,'小明的悄悄话'),node(2,'正在写的字',{editable:true}),node(3,'小明的悄悄话'),node(4,'123456',{password:true})];
function maker(keep:boolean){
  const saved:ReviewTask[]=[],masked:number[][][]=[];let clock=0;
  const review=new ScreenReview(keep,()=>defaultSafety().apps,async(_image,boxes)=>{masked.push(boxes);return 'data:image/jpeg;base64,x';},async task=>{saved.push(task);},()=>clock);
  return {review,saved,masked,tick:(ms:number)=>{clock+=ms;}};
}
const flush=():Promise<void>=>new Promise(resolve=>setImmediate(resolve));

test('复盘只留代号：看不到屏幕上的字、输入的字和密码',async()=>{
  const {review,saved,tick}=maker(false);
  await review.measure('model',async()=>{tick(300);});
  review.decide({kind:'tap',spot:{index:1} as never},{index:1} as ScreenRow,nodes);review.called('tap_element');
  await review.measure('action',async()=>{tick(200);});review.result('RETURNED',500);
  review.decide({kind:'type',text:'绝密内容',enter:false},undefined,nodes);review.result('UNCHANGED',10);
  review.finish('LOOPING',nodes,900);await flush();
  const task=saved[0],raw=JSON.stringify(task);
  for(const word of ['小明','正在写','绝密','123456','com.example'])assert.ok(!raw.includes(word),word);
  assert.deepEqual(task.steps.map(step=>[step.decision,step.why,step.result]),[['tap','matched','RETURNED'],['type','fill','UNCHANGED'],['observe','inspect','LOOPING']]);
  assert.deepEqual(task.steps[0].nodes.map(item=>item.text),['设置','T1','','T1']);assert.deepEqual(task.steps[0].calls,['tap_element']);
  assert.equal(task.steps[0].phase_ms!.model,300);assert.equal(task.phase_ms!.action,200);assert.equal(task.detail,undefined);
});
test('多留一份画面：只在没做成时留，密码页和受保护的应用不留',async()=>{
  const plain=nodes.slice(0,3),bank=defaultSafety().apps[0].bundle;
  assert.equal(frameAllowed('com.example.chat',plain,defaultSafety().apps),true);
  assert.equal(frameAllowed('com.example.chat',nodes,defaultSafety().apps),false);
  assert.equal(frameAllowed(bank,plain,defaultSafety().apps),false);
  assert.equal(frameAllowed('com.example.chat',[node(0,'',{editable:true,hint:'请输入密码'})],[]),false);
  const failed=maker(true);
  failed.review.decide({kind:'back'},undefined,plain);failed.review.frame('com.example.chat',plain,'data:,',{width:500,height:1000});failed.review.result('UNCHANGED',5);
  failed.review.finish('LOOPING',plain,5);await flush();await flush();
  assert.equal(failed.masked[0].length,3);assert.equal(failed.saved[0].detail!.frames['0'].jpeg,'data:image/jpeg;base64,x');assert.deepEqual(failed.saved[0].detail!.frames['0'].labels,['设置']);
  const done=maker(true);
  done.review.decide({kind:'back'},undefined,plain);done.review.frame('com.example.chat',plain,'data:,',undefined);done.review.result('RETURNED',5);done.review.finish('DONE',plain,5);await flush();await flush();
  assert.equal(done.saved[0].detail,undefined);
});
test('打码：文字区一个原来的像素都不剩，别处只剩大块颜色',()=>{
  const width=36,height=60,data=new Uint8Array(width*height*4);
  for(let i=0;i<data.length;i++)data[i]=i*7%251;
  maskPixels(data,width,height,[[0,300,360,400]],360,600);
  const at=(x:number,y:number):number[]=>[...data.slice((y*width+x)*4,(y*width+x)*4+3)];
  assert.deepEqual(at(5,35),[116,124,136]);assert.deepEqual(at(5,1),[116,124,136]);assert.deepEqual(at(0,12),at(5,14));
});
test('归档：最多 20 次、14 天，先丢做成了的；做成的不带画面',async()=>{
  const files=new Map<string,{text:string;at:number}>();let clock=REVIEW_AGE*3;
  const archive=new ReviewArchive({list:async()=>[...files].map(([name,file]):ReviewFile=>({name,bytes:file.text.length,at:file.at})),read:async name=>files.get(name)!.text,
    write:async(name,text)=>{files.set(name,{text,at:clock});},remove:async name=>{files.delete(name);}},()=>clock);
  const task=(stop:string):ReviewTask=>({format:1,elapsed:1,stop,steps:[],detail:{labels:[],frames:{}}});
  await archive.save(task('DONE'));assert.ok(!([...files.values()][0].text.includes('detail')));
  for(let i=0;i<20;i++){clock+=1000;await archive.save(task('LOOPING'));}
  assert.equal(files.size,20);assert.ok(![...files.keys()].some(name=>name.startsWith('done-')));
  const recent=await archive.recent();assert.ok(recent[0].at>recent[19].at);assert.equal((await archive.open(recent[0].name))!.stop,'LOOPING');
  clock+=REVIEW_AGE+1;assert.equal((await archive.recent()).length,0);
  await archive.save(task('LIMIT'));await archive.clear();assert.equal(files.size,0);assert.equal(await archive.open('没有'),undefined);
});
test('导出和显示只认名单里的东西',()=>{
  const step={decision:'tap',why:'matched',target:1,x:-1,y:-1,calls:[],ms:5,result:'RETURNED',nodes:[{i:1,kind:'button',box:[100,200,300,400],click:true,text:'T1',class:'mixed',length:2}],phase_ms:{observe:1,model:2,action:3,wait:0,recheck:0,secret:'x'}};
  const task={format:1,elapsed:9,stop:'LIMIT',steps:[step],secret:'不该出去',detail:{labels:[],frames:{}}} as unknown as ReviewTask;
  assert.ok(!exportReview(task,false).includes('secret'));assert.ok(!exportReview(task,false).includes('detail'));assert.ok(exportReview(task,true).includes('detail'));
  assert.deepEqual(finalStatus('LIMIT'),{key:'review_final_limit',code:'LIMIT'});assert.deepEqual(finalStatus('随便写的'),{key:'review_final_unknown',code:''});assert.deepEqual(finalStatus('constructor'),{key:'review_final_unknown',code:''});
  assert.equal(stepReason('UNCHANGED'),'review_nochange');assert.equal(stepWhy('visual'),'review_point');assert.equal(stepWhy('没有'),'review_inspect');
  assert.deepEqual(phaseValues(step.phase_ms),[1,2,3,0,0]);assert.equal(phaseValues({observe:1}),undefined);
  assert.deepEqual(stepMap(step as never,undefined).point,{x:200,y:300});assert.deepEqual(stepMap({...step,x:999,y:0} as never,{labels:[],width:1080,height:2000}).point,{x:1080,y:0});
});
test('操作记录按日历分天，新的在前',()=>{
  const at=(day:number,hour:number):number=>new Date(2026,0,day,hour).getTime();
  const groups=byDay([{at:at(1,23)},{at:at(2,1)},{at:at(2,9)}]);
  assert.deepEqual(groups.map(group=>group.items.length),[2,1]);assert.equal(groups[0].items[0].at,at(2,9));
  assert.equal(daysAgo(at(1,23),at(2,1)),1);assert.equal(daysAgo(at(2,1),at(2,9)),0);
});
