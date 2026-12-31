// 连接、单步工具、安全闸、排队和接管，走假手机的真实命令。
import test from 'node:test';
import assert from 'node:assert/strict';
import {parseLayout,parseLabels,mainAbility,checkedSaid,PhoneLayout} from '../../../entry/src/main/ets/core/pang/phone/harmonyScreen';
import {parseEndpoint,PhoneLink} from '../../../entry/src/main/ets/core/pang/phone/phoneLink';
import {PhoneWork,QuickModel} from '../../../entry/src/main/ets/core/pang/phone/phoneWork';
import {classifyCritical,readSafety} from '../../../entry/src/main/ets/core/pang/phone/actionSafety';
import {Json} from '../../../entry/src/main/ets/core/pang/phone/screenTable';
import {halfTurned} from '../../../entry/src/main/ets/core/pang/phone/phoneDevice';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {borrowViewer,quickModel,seesPictures} from '../../../entry/src/main/ets/core/pang/phone/quickModel';
import type {ModelProfile} from '../../../entry/src/main/ets/core/profiles';
import type {HttpTransport} from '../../../entry/src/main/ets/core/model';
import {defaultRuntimePreferences} from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import {readFileSync} from 'node:fs';
import {BANK,CHAT,FakeHarmony,PANG,SETTINGS,SHOP} from './fakeHarmony';

function bench(saved='127.0.0.1:40001'){
  const phone=new FakeHarmony(),store:Record<string,unknown>={},said:string[]=[],keep:string[]=[];let clock=0,endpoint=saved,turn=1;
  const sleep=async(ms:number):Promise<void>=>{clock+=ms;await new Promise(resolve=>setImmediate(resolve));};
  const link=new PhoneLink(phone,{read:async()=>endpoint,write:async value=>{endpoint=value;}},()=>{},sleep,()=>clock);
  const work=new PhoneWork({link,ownBundle:PANG,sleep,now:()=>clock,store:{read:async name=>store[name],write:async(name,value)=>{store[name]=value;}},
    keep:{start:async()=>{keep.push('start');},say:text=>said.push(text),stop:async()=>{keep.push('stop');}}});
  const quick=(more:Partial<QuickModel>={}):QuickModel=>({runId:'run-'+turn,sees:false,ownEyes:false,interrupted:()=>false,ask:async()=>{throw Error('没有准备回复');},...more});
  const call=async(name:string,args:Json={},chat='甲',more:Partial<QuickModel>={},control=new RunControl()):Promise<Json>=>
    await work.tools(chat,quick(more))!.device.execute(name,args,control) as unknown as Json;
  return {phone,link,work,store,said,keep,call,sleep,endpoint:()=>endpoint,tick:(ms:number)=>{clock+=ms;},next:()=>{turn++;}};
}
const rows=(json:Json):Json[]=>((json.ui_nodes||(json.after as Json).ui_nodes) as Json[]);
const pick=(json:Json,text:string):Json=>({index:rows(json).find(row=>row.text===text||row.hint===text)!.index,observation_id:json.observation_id||(json.after as Json).observation_id});

test('界面树：状态栏不进表，键盘单独说，密码框认得出',()=>{
  const phone=new FakeHarmony();phone.front=CHAT;phone.keyboard=true;phone.draft='你好';
  const layout=parseLayout('saved\n'+JSON.stringify(phone.tree()),100)!;
  assert.equal(layout.front,CHAT);assert.equal(layout.nodes[0].text,'小明');assert.ok(!layout.nodes.some(node=>node.text==='08:00'));
  assert.ok(!layout.nodes.some(node=>node.text==='q'));assert.deepEqual(layout.keyboard,{known:true,visible:true,bounds:'[0,1500][1080,1790]'});
  phone.front=BANK;phone.keyboard=false;
  const secret=parseLayout(JSON.stringify(phone.tree()),100)!.nodes.find(node=>node.editable)!;assert.equal(secret.password,true);
  assert.equal(parseLayout('没有权限',10),undefined);assert.equal(parseLayout(JSON.stringify(phone.tree()),2)!.truncated,true);
  assert.equal(mainAbility('x:\n{"hapModuleInfos":[{"name":"a","abilityInfos":[{"name":"Main"}]}]}'),'Main');
  assert.equal(checkedSaid({code:0,text:'No Error'}).code,0);assert.equal(checkedSaid({code:0,text:'error: failed'}).code,1);
  assert.equal(parseLabels('com.demo.a  演示\ncom.demo.b $string:app').get('com.demo.a'),'演示');assert.equal(parseLabels('com.demo.b $string:app').size,0);
});
test('地址只收本机和局域网',()=>{
  assert.deepEqual(parseEndpoint(' 192.168.1.5：43210 '),{host:'192.168.1.5',port:43210});assert.deepEqual(parseEndpoint('43210'),{host:'',port:43210});
  for(const bad of ['8.8.8.8:43210','0','70000','abc','1.2.3:44'])assert.equal(parseEndpoint(bad),undefined,bad);
});
test('连接：先试本机，端口变了自己找；五项逐个试；拒绝、超时、没端口说得清',async()=>{
  const {phone,link,endpoint}=bench('');
  assert.equal(await link.connect('192.168.1.5:40001'),true);
  assert.equal(link.state.phase,'ready');assert.deepEqual(link.state.checks.map(check=>check.ok),[true,true,true,true,true]);assert.equal(endpoint(),'127.0.0.1:40001');
  phone.port=40002;phone.alive=false;assert.equal(await link.ensure(),true,'刚用过的连接不重复探');
  assert.equal((await link.screen.tap(1,1)).code,null);assert.equal(link.state.problem,'lost');
  phone.alive=true;phone.found=40002;assert.equal(await link.ensure(),true);assert.equal(endpoint(),'127.0.0.1:40002');
  phone.trust='no';assert.equal(await link.connect(),false);assert.equal(link.state.problem,'denied');
  phone.trust='ask';assert.equal(await link.connect(),false);assert.equal(link.state.problem,'timeout');
  phone.trust='yes';phone.port=1;phone.found=0;assert.equal(await link.connect('40002'),false);assert.equal(link.state.problem,'refused');
  await link.forget();assert.equal(link.paired,false);assert.equal(await link.connect(),false);assert.equal(link.state.problem,'port');
  phone.available=false;assert.equal(await link.connect('1'),false);assert.equal(link.state.problem,'unavailable');
});
test('没连过就不给工具；断了连不回来直说',async()=>{
  const none=bench('');await none.work.load();assert.equal(none.work.tools('甲',{} as QuickModel),undefined);
  const {phone,work,call}=bench();await work.load();phone.alive=false;
  const lost=await call('observe_screen');assert.equal(lost.code,'PHONE_LINK_LOST');assert.match(String(lost.message),/权限与安全/);
});
test('看、点、返回：点完带回新的一屏；旧编号不能用',async()=>{
  const {phone,work,call,tick}=bench();await work.load();
  const seen=await call('observe_screen');assert.equal(seen.package,SETTINGS);
  const row=rows(seen).find(item=>item.clickable)!,opened=await call('tap_element',{index:row.index,observation_id:seen.observation_id});
  assert.equal(phone.page,'蓝牙');assert.ok(rows(opened).some(item=>item.checked===true));
  assert.equal((await call('tap_element',{index:row.index,observation_id:seen.observation_id})).code,'OBSERVATION_STALE');
  phone.front=CHAT;tick(5000);const toggle=rows(opened).find(item=>item.checked===true)!;
  assert.equal((await call('tap_element',{index:toggle.index,observation_id:(opened.after as Json).observation_id})).code,'STALE_SCREEN');assert.equal(phone.bluetooth,true);
});
test('打字读回来核对，密码框不写，没有输入框不乱打',async()=>{
  const {phone,work,call}=bench();await work.load();phone.front=CHAT;phone.draft='旧的';
  const typed=await call('type_text',{text:"晚上 it's ok"});assert.equal(typed.verified,true);assert.equal(phone.draft,"晚上 it's ok");
  phone.front=SETTINGS;phone.keyboard=false;assert.equal((await call('type_text',{text:'x'})).code,'NO_INPUT_FOCUS');
  phone.apps[BANK]='演示页';phone.front=BANK;assert.equal((await call('type_text',{text:'123456'})).code,'PASSWORD_FIELD');
});
test('搜索框点一下就换到搜索页：写进新页面的输入框；换出来的是密码框就停下',async()=>{
  const {phone,work,call}=bench();await work.load();phone.apps[SHOP]='演示商店';phone.front=SHOP;
  const box=rows(await call('observe_screen')).find(item=>item.editable===true)!;assert.match(String(box.bounds),/300/);
  const typed=await call('type_text',{text:'拖鞋'});assert.equal(typed.ok,true);assert.equal(typed.verified,true);assert.equal(phone.page,'搜索');assert.equal(phone.draft,'拖鞋');
  phone.page='';phone.keyboard=false;phone.draft='';phone.shopLogin=true;phone.commands=[];
  assert.equal((await call('type_text',{text:'拖鞋'})).code,'PASSWORD_FIELD');assert.equal(phone.draft,'');assert.ok(!phone.commands.some(command=>command.includes('inputText')));
});
test('发送先问；同一轮再试不放行，用户回复后的下一轮放行一次；记录里没有写的字',async()=>{
  const {phone,work,call,next,store}=bench();await work.load();phone.front=CHAT;phone.draft='在吗';
  const seen=await call('observe_screen'),send=pick(seen,'发送');
  assert.equal((await call('tap_element',send)).code,'USER_CONFIRMATION_REQUIRED');assert.equal((await call('tap_element',send)).code,'USER_CONFIRMATION_REQUIRED');
  await work.settled('甲','run-1');next();
  assert.equal((await call('tap_element',pick(await call('observe_screen'),'发送'))).ok,true);assert.deepEqual(phone.sent,['在吗']);
  await call('type_text',{text:'这句不该留下'});
  assert.ok(!JSON.stringify(store.timeline).includes('这句不该留下'));assert.deepEqual(work.timeline.map(entry=>entry.outcome),['confirm','confirm','done','done']);
  await work.saveSettings({...work.settings,confirm:[]});phone.draft='再发';await work.settled('甲','run-2');next();
  assert.equal((await call('tap_element',pick(await call('observe_screen'),'发送'))).ok,true);
});
test('名单里的应用：包名没见过，按手机报的名字也认得；PANG 自己不能操作',async()=>{
  const {phone,work,call}=bench();await work.load();
  assert.equal((await call('launch_app',{package_name:BANK})).code,'APP_PROTECTED');assert.equal((await call('launch_app',{app_name:'支付宝'})).code,'APP_PROTECTED');
  phone.front=BANK;const hidden=await call('observe_screen');assert.equal(hidden.code,'APP_PROTECTED');assert.equal(hidden.ui_nodes,undefined);
  assert.equal((await call('press_key',{button:'BACK'})).code,'APP_PROTECTED');
  phone.front=PANG;assert.equal((await call('observe_screen')).code,'OWN_APP');assert.equal((await call('tap',{x:5,y:5,coordinate_space:'screen'})).code,'OWN_APP');
  assert.equal((await call('launch_app',{app_name:'设置'})).package_name,SETTINGS);
});
test('搜应用报名字；手机不报名字时列出包名',async()=>{
  const {phone,work,call}=bench();await work.load();
  assert.deepEqual((await call('search_apps',{query:'聊天'})).apps,[{package_name:CHAT,name:'演示聊天'}]);
  phone.names=false;const other=bench();other.phone.names=false;await other.work.load();
  assert.equal(((await other.call('search_apps',{query:'微信'})).apps as Json[]).length,4);
});
test('边看边点走完整件事，进度不写输入的字',async()=>{
  const {phone,work,call,said}=bench();await work.load();phone.front=PANG;const replies=['{"do":[{"tap":"蓝牙"},{"off":"蓝牙"},{"done":"蓝牙已关"}]}'];
  const done=await call('operate_screen',{goal:'关掉蓝牙',app:'设置'},'甲',{ask:async()=>replies.shift()!});
  assert.equal(done.completed,true,JSON.stringify(done));assert.equal(phone.bluetooth,false);assert.deepEqual(said,['第 1 步 · 打开「设置」','第 2 步 · 点「蓝牙」','第 3 步 · 点「蓝牙」']);
});
test('在 PANG 里开口又没写应用：先回桌面再开始，不停在自己身上',async()=>{
  const {phone,work,call}=bench();await work.load();phone.front=PANG;const replies=['{"open":"设置"}','{"done":"到设置了"}'];
  const done=await call('operate_screen',{goal:'打开设置'},'甲',{ask:async()=>replies.shift()!});
  assert.equal(done.completed,true,JSON.stringify(done));assert.equal(phone.front,SETTINGS);assert.ok(phone.commands.some(command=>command.endsWith('keyEvent Home')));
});
test('同时只有一个任务动手机，前一个结束才轮到下一个',async()=>{
  const {work,call,keep,sleep}=bench();await work.load();await call('observe_screen');
  const order:string[]=[],other=call('observe_screen',{},'乙').then(()=>order.push('乙'));
  for(let i=0;i<5;i++)await sleep(1);
  assert.deepEqual(work.state.waiting,['乙']);assert.deepEqual(order,[]);assert.equal(work.holds('甲'),true);
  await work.settled('甲','别的一轮');assert.equal(work.holds('甲'),true);
  await work.settled('甲','run-1');await other;assert.equal(work.holds('乙'),true);assert.deepEqual(keep,['start','stop','start']);
  const control=new RunControl(),stopped=assert.rejects(call('observe_screen',{},'丙',{},control),/CANCELLED/);await sleep(1);control.stop();await stopped;assert.deepEqual(work.state.waiting,[]);
});
test('用户回到 PANG 就停在原地，点继续先回到那个应用再做',async()=>{
  const {phone,work,call,sleep}=bench();await work.load();const control=new RunControl();
  await call('observe_screen',{},'甲',{},control);work.foreground(false);work.foreground(true);
  assert.equal(work.state.phase,'paused');assert.equal(work.state.byReturn,true);phone.front=PANG;
  let done=false;const next=call('observe_screen',{},'甲',{},control).then(result=>{done=true;return result;});
  for(let i=0;i<5;i++)await sleep(1);assert.equal(done,false);
  await work.resume();assert.equal((await next).package,SETTINGS);assert.equal(work.state.phase,'operating');
});
test('点继续以后等 PANG 退到后面才接着做；做着做着再回来，照样停下',async()=>{
  const {work,call,sleep}=bench();await work.load();const control=new RunControl();
  await call('observe_screen',{},'甲',{},control);work.foreground(false);work.foreground(true);assert.equal(work.state.phase,'paused');
  let ready=false;const going=work.resume().then(()=>{ready=true;});
  for(let i=0;i<4;i++)await sleep(1);assert.equal(ready,false);assert.equal(work.state.phase,'paused');
  work.foreground(false);await going;assert.equal(work.state.phase,'operating');
  work.foreground(true);assert.equal(work.state.phase,'paused');assert.equal(work.state.byReturn,true);
});
test('一整段操作做到一半回来，点继续会切回刚才的应用接着做完',async()=>{
  const {phone,work,call,sleep}=bench();await work.load();phone.front=PANG;const control=new RunControl();let asked=0;
  const done=call('operate_screen',{goal:'看蓝牙',app:'设置'},'甲',{ask:async()=>{
    if(++asked>1)return '{"done":"看到了"}';
    work.foreground(false);phone.front=PANG;work.foreground(true);return '{"tap":"蓝牙"}';
  }},control);
  for(let i=0;i<200&&work.state.phase!=='paused';i++)await sleep(1);
  assert.equal(work.state.phase,'paused');assert.equal(work.state.app,SETTINGS);phone.commands=[];
  const going=work.resume(),again=work.resume();for(let i=0;i<40&&phone.front!==SETTINGS;i++)await sleep(1);
  assert.equal(phone.front,SETTINGS);work.foreground(false);await going;await again;
  const result=await done;assert.equal(result.completed,true,JSON.stringify(result));assert.equal(phone.page,'蓝牙');
  assert.equal(phone.commands.filter(command=>command.startsWith('aa start')).length,1);
});
test('看截图的模型只在同一个服务商里借，截图不发给没选的服务商',async()=>{
  const row=(id:string,more:Json={})=>({id,name:id,source:'provider',...more}),eyes={vision:true,inputModalities:['text','image']};
  const own=(metadata:unknown[],more:Json={})=>({id:'a',name:'演示甲',baseUrl:'https://a.example/v1',model:'words',screenshots:false,allowInsecureHttp:false,metadata,...more}) as unknown as ModelProfile;
  assert.equal(borrowViewer(own([row('words',{vision:false})]),'words'),undefined);
  assert.equal(borrowViewer(own([row('words',{vision:false}),row('big-eyes',eyes),row('eyes-flash',eyes)]),'words'),'eyes-flash');
  assert.equal(borrowViewer(own([row('words',{vision:false}),row('big-eyes',{...eyes,enabled:false})]),'words'),undefined);
  assert.equal(borrowViewer(own([row('big-eyes',eyes)],{isEnabled:false}),'words'),undefined);
  // 没写明的照样放行图片，明说只认文字的才不给，和安卓版一样。
  assert.equal(seesPictures(own([]),'words'),true);assert.equal(seesPictures(own([row('words')]),'words'),true);
  assert.equal(seesPictures(own([row('words',{source:'catalog'})]),'words'),false);assert.equal(seesPictures(own([row('words',{vision:false})]),'words'),false);
  const sent:{url:string;key:string;model:string}[]=[];
  const transport={post:async(url:string,headers:Record<string,string>,body:string)=>{sent.push({url,key:headers.Authorization,model:JSON.parse(body).model});return JSON.stringify({choices:[{message:{role:'assistant',content:'好'},finish_reason:'stop'}]});},cancel:()=>{}} as unknown as HttpTransport;
  const quick=quickModel({runId:'r',profile:own([row('words',{vision:false}),row('eyes-flash',eyes)]),model:'words',preferences:defaultRuntimePreferences(),apiKey:'test-key',transport:()=>transport,interrupted:()=>false});
  await quick.ask('看','字',[],new RunControl());await quick.ask('看','图',['data:image/jpeg;base64,AA=='],new RunControl());
  assert.deepEqual(sent.map(item=>item.model),['words','eyes-flash']);assert.ok(sent.every(item=>item.url.startsWith('https://a.example/')&&item.key==='Bearer test-key'));
});
test('翻页动画放到一半的一屏认得出来，弹窗和同一页的小变化不算',()=>{
  const item=(text:string,top:number,left=0):Json=>({text,desc:'',class:'Text',bounds:`[${left},${top}][${left+300},${top+40}]`}),page=(nodes:Json[]):PhoneLayout=>({nodes,front:SETTINGS,width:360,height:720,truncated:false} as unknown as PhoneLayout);
  const old=['设置','WLAN','蓝牙','移动网络','显示','声音','通知'].map((text,at)=>item(text,60+at*60)),next=[item('返回',50,10),item('蓝牙',50,60),item('开关',160,30),item('已配对',260,30)];
  assert.equal(halfTurned(page(old),page([...old,...next])),true);assert.equal(halfTurned(page(old),page(next)),false);
  // 旧的一屏正往左边挪、最边上的已经出去了，照样认得出。
  const sliding=old.slice(1).map(node=>({...node,bounds:String(node.bounds).replace(/^\[0,/,'[-80,').replace('][300,','][220,')}));
  assert.equal(halfTurned(page(old),page([...sliding,...next])),true);
  assert.equal(halfTurned(page(old),page([...old,item('要删除吗',300,30),item('取消',400,30),item('确定',400,200)])),false);
  assert.equal(halfTurned(page(old),page([...old.slice(0,6),item('通知，2 条',420)])),false);
});
test('没有回应的动作算不知道，不当成没做',async()=>{
  const {phone,work,call}=bench();await work.load();await call('observe_screen');phone.hang='uiInput click';
  const tapped=await call('tap',{x:500,y:120,coordinate_space:'normalized',name:'显示'});assert.equal(tapped.code,'ACTION_OUTCOME_UNKNOWN');assert.equal(tapped.operationMayHaveRun,true);
});
test('敏感字照安卓：查看入口不算，删除记录算；读坏的设置用出厂的',()=>{
  for(const [label,kind] of [['立即支付','pay'],['发送(2)','send'],['删除聊天记录','delete'],['Pay now','pay']] as const)assert.equal(classifyCritical(label),kind,label);
  for(const label of ['转账记录','支付设置','sender','这是一段很长很长的说明文字里面提到了支付'])assert.equal(classifyCritical(label),undefined,label);
  assert.equal(readSafety('坏的').confirm.length,3);assert.ok(readSafety(undefined).apps.length>20);assert.deepEqual(readSafety({apps:[],confirm:['pay','x']}),{apps:[],confirm:['pay']});
});

// tests/fixtures/phone 是公开模拟器（OpenHarmony 7.0.0.39，uitest 7.0.0.1）里系统设置的真实界面树，只删了用不上的属性。
const real=(name:string)=>parseLayout(readFileSync(new URL('../../fixtures/phone/'+name+'.json',import.meta.url),'utf8'),100)!;
test('真实界面树：没有内容的容器、状态栏不进表，搜索框只留一个',()=>{
  const page=real('layout-settings');
  assert.equal(page.front,'com.ohos.settings');assert.deepEqual([page.width,page.height],[360,720]);assert.deepEqual(page.keyboard,{known:true,visible:false});
  assert.ok(page.nodes.some(item=>item.text==='Bluetooth'));assert.ok(page.nodes.every(item=>item.package==='com.ohos.settings'));
  assert.ok(page.nodes.every(item=>item.text||item.desc||item.clickable||item.scrollable||item.editable));
  assert.deepEqual(page.nodes.filter(item=>item.editable).map(item=>[item.class,item.hint,item.scrollable]),[['SearchField','Search',false]]);
});
test('真实界面树：名字里看不出是输入法的键盘也认得出',()=>{
  const page=real('layout-keyboard');
  assert.equal(page.front,'com.ohos.settings');assert.equal(page.keyboard.visible,true);
  const top=Number(/^\[\d+,(\d+)/.exec(page.keyboard.bounds!)![1]);assert.ok(top>=501&&top<560,String(top));
  assert.ok(page.nodes.every(item=>item.package==='com.ohos.settings'));assert.deepEqual(page.nodes.filter(item=>item.focused).map(item=>item.class),['SearchField']);
});
test('应用名：真实的 bm dump -a -l 是一段 JSON',()=>{
  const names=parseLabels('[\n    {\n        "bundleName": "com.ohos.calculator",\n        "label": "Calculator"\n    },\n    {\n        "bundleName": "com.ohos.callsetting",\n        "label": "Call settings"\n    }\n]');
  assert.equal(names.get('com.ohos.calculator'),'Calculator');assert.equal(names.get('com.ohos.callsetting'),'Call settings');
});
