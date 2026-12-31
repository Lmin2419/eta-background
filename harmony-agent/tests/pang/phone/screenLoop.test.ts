// 移植自安卓 agent/operate/ScreenLoopTest.kt、ScreenPictureTest.kt @ bc97071。
import test from 'node:test';
import assert from 'node:assert/strict';
import {ScreenLoop,LoopPorts,PhoneResult,stepProgress} from '../../../entry/src/main/ets/core/pang/phone/screenLoop';
import {parseReply,parseReading,handBack} from '../../../entry/src/main/ets/core/pang/phone/screenAct';
import {Json,namedRow,screenRows} from '../../../entry/src/main/ets/core/pang/phone/screenTable';
import {comparePictures,GrayPicture,pictureMoved,toScreen} from '../../../entry/src/main/ets/core/pang/phone/screenPicture';
import {FakePhone} from './fakePhone';

const steps=(result:Json):string[]=>result.steps as string[];
const names=(...values:string[]):Json[]=>values.map((text,index)=>({index,text,class:'Button',clickable:true,bounds:`[0,${index*100}][500,${index*100+90}]`}));
function bench(phone=new FakePhone()){
  const asked:string[]=[],shown:string[]=[];
  /** 依次给出 replies；回复里的 «名字» 换成这一屏上那一行的编号。 */
  const run=async(goal:string,app:string,replies:string[],more:Partial<LoopPorts>={}):Promise<Json>=>{
    const left=[...replies];
    const loop=new ScreenLoop({tools:phone.run,sleep:async()=>{},onStep:(number,act,target)=>shown.push(`${number} ${stepProgress(act,target,(key,name)=>key+':'+name)}`),
      ask:async(_system,user)=>{
        asked.push(user);const reply=left.shift();if(reply===undefined)throw Error('没有准备第 '+asked.length+' 次的回复');
        return reply.replace(/«(.+?)»/g,(_all,name)=>{const line=user.split('\n').find(row=>/^\d+ /.test(row)&&row.includes(name));assert.ok(line,'屏幕上没有 '+name+'：\n'+user);return line!.split(' ')[0];});
      },...more});
    return (await loop.execute({goal,...(app?{app}:{})})).json;
  };
  return {phone,asked,shown,run};
}

test('一屏一屏做到模型说做完，只看一次屏，最后一屏带编号交回',async()=>{
  const {phone,asked,run}=bench();
  const result=await run('关掉蓝牙','设置',['{"do":[{"tap":«连接»}]}','{"do":[{"off":«蓝牙»}]}','{"do":[{"done":"蓝牙关着"}]}']);
  assert.equal(result.completed,true);assert.equal(result.result,'蓝牙关着');assert.equal(phone.bluetooth,false);
  assert.deepEqual(steps(result),['打开「设置」','点「连接 · WLAN · 蓝牙」 → 换了一屏','关掉「蓝牙」 → 现在关着']);
  assert.equal(result.requests,3);assert.deepEqual(phone.calls,['launch_app','observe_screen','tap_element','tap_element']);
  assert.ok((result.screen as Json).observation_id);assert.ok(asked[1].includes('1. 打开「设置」\n2. 点「连接'));
  assert.ok(asked.every(text=>text.startsWith('目标：关掉蓝牙\n')));
});
test('一次回复按名字走几屏，进度里不写输入的字',async()=>{
  const {phone,shown,run}=bench();
  const result=await run('关掉蓝牙','设置',['{"do":[{"tap":«连接»},{"off":"蓝牙"},{"done":"蓝牙已关"}]}']);
  assert.equal(result.completed,true);assert.equal(phone.bluetooth,false);assert.equal(result.requests,1);
  assert.deepEqual(shown,['1 open:设置','2 tap:连接','3 tap:蓝牙']);
});
test('名字不在就重新看，不猜差不多的，也不点没看过状态的开关',async()=>{
  const first=bench();
  const result=await first.run('看型号','设置',['{"do":[{"tap":«连接»},{"tap":"移动网络"},{"done":"好了"}]}','{"do":[{"stop":"没有移动网络"}]}']);
  assert.equal(result.stopped,'GAVE_UP');assert.ok(first.asked[1].includes('移动热点和网络共享'));
  assert.equal(namedRow('张三',screenRows(names('张三丰','李四'))),undefined);
  assert.equal(namedRow('晴天',screenRows(names('晴天','晴天'))),undefined);
  assert.equal(namedRow('Wi-Fi 设置',screenRows(names('连接','wi-fi设置')))?.index,1);
  const second=bench();second.phone.bluetooth=false;
  const kept=await second.run('关掉蓝牙','设置',['{"do":[{"tap":«连接»},{"tap":"蓝牙"}]}','{"do":[{"done":"蓝牙本来就关着"}]}']);
  assert.equal(kept.completed,true);assert.equal(second.phone.bluetooth,false);assert.ok(second.asked[1].includes('蓝牙 开关，关着'));
});
test('开关已经是要的样子就不点',async()=>{
  const {phone,run}=bench();phone.bluetooth=false;
  const result=await run('关掉蓝牙','设置',['{"do":[{"tap":«连接»},{"off":"蓝牙"},{"done":"蓝牙关着"}]}']);
  assert.equal(result.completed,true);assert.equal(phone.bluetooth,false);assert.equal(steps(result).pop(),'关掉「蓝牙」 → 本来就关着，没有点');
});
test('键盘按键上的字来点，只有最后一下等页面静下来',async()=>{
  const {phone,asked,run}=bench(),hurried:boolean[]=[];
  const result=await run('算 37 乘 48','计算器',['{"do":[{"tap":"3"},{"tap":"7"},{"tap":"×"},{"tap":"4"},{"tap":"8"},{"tap":"="}]}','{"do":[{"done":"1776"}]}'],
    {tools:async(name,args)=>{if(name==='tap_element')hurried.push(args.after_hurry===true);return phone.run(name,args);}});
  assert.equal(result.completed,true);assert.equal(phone.display,'1776');assert.ok(asked[0].includes('按键（按名字点）："AC" "⌫"'));
  assert.doesNotMatch(asked[0],/^\d+ 7$/m);assert.deepEqual(hurried,[true,true,true,true,true,false]);
});
test('一直滑到看见为止；滑到头先提醒一次，再滑才交回',async()=>{
  const found=bench();
  const result=await found.run('看型号','设置',['{"do":[{"scroll":"down","until":"关于手机"},{"tap":"关于手机"}]}','{"do":[{"done":"型号 DEMO-1"}]}']);
  assert.equal(result.completed,true);assert.equal(found.phone.calls.filter(name=>name==='scroll').length,2);assert.ok(found.asked[1].includes('DEMO-1'));
  const none=bench();
  const stopped=await none.run('找开发者选项','设置',['{"do":[{"scroll":"down","until":"开发者选项"},{"tap":"开发者选项"}]}','{"do":[{"stop":"没有开发者选项"}]}']);
  assert.equal(stopped.stopped,'GAVE_UP');assert.ok(none.asked[1].includes('已经到头了，没有动'));assert.ok(none.asked[1].includes('刚才那步没有反应'));
  const end=bench();
  assert.equal((await end.run('找没有的','设置',Array(12).fill('{"do":[{"scroll":"down"}]}'))).stopped,'LIST_END');
  assert.equal(end.asked.filter(text=>text.includes('已经滑到头了')).length,1);assert.ok(end.asked[end.asked.length-1].includes('已经滑到头了'));
});
test('发送前停下，把按钮交给主模型，编号当场能用',async()=>{
  const {phone,run}=bench();
  const result=await run('给张三发：晚上一起吃饭吗','微信',['{"do":[{"tap":"张三"},{"type":"晚上一起吃饭吗"},{"tap":"发送"}]}','{"do":[{"tap":«发送»}]}']);
  assert.equal(result.completed,false);assert.equal(result.stopped,'SENSITIVE');assert.deepEqual(phone.sent,[]);assert.equal(phone.typed.chat,'晚上一起吃饭吗');
  const next=result.next as Json;assert.equal(next.name,'发送');
  phone.execute('tap_element',{index:next.index,observation_id:(result.screen as Json).observation_id});
  assert.deepEqual(phone.sent,[['张三','晚上一起吃饭吗']]);
});
test('只在搜索的地方按回车，写字省掉点输入框那一下',async()=>{
  const music=bench();
  await music.run('放晴天','网易云音乐',['{"do":[{"tap":«晴天 周杰伦»},{"type":"晴天 周杰伦","enter":true}]}','{"do":[{"done":"看到结果了"}]}']);
  assert.equal(music.phone.stack.pop(),'结果');
  const chat=bench();
  await chat.run('写给张三','微信',['{"do":[{"tap":"张三"},{"type":"在吗","enter":true}]}','{"do":[{"done":"写好了"}]}']);
  assert.deepEqual(chat.phone.sent,[]);assert.ok(chat.asked[1].includes('没有按回车'));
  const shop=bench();
  await shop.run('搜充电宝','淘宝',['{"do":[{"tap":«充电宝 20000毫安»}]}','{"do":[{"tap":«输入框»},{"type":"充电宝"},{"tap":«搜索»}]}','{"do":[{"done":"到了结果页"}]}']);
  assert.equal(shop.phone.calls.filter(name=>name==='tap_element').length,2);assert.equal(shop.phone.stack.pop(),'结果');
});
test('想的时候屏幕变了：要点的还在就照点，不在了就重新问',async()=>{
  const {phone,asked,run}=bench();
  phone.beforeAction=()=>{phone.execute('observe_screen',{});};
  assert.equal((await run('进连接','设置',['{"do":[{"tap":«连接»}]}','{"do":[{"done":"到了"}]}'])).completed,true);
  phone.beforeAction=()=>{phone.launch('com.demo.calculator');phone.execute('observe_screen',{});};asked.length=0;
  await run('进显示','设置',['{"do":[{"tap":«显示»}]}','{"do":[{"stop":"到了别的应用"}]}']);
  assert.ok(asked[1].includes('com.demo.calculator'));assert.equal(phone.display,'0');
});
test('读不懂的回复再问一次就交回，原地打转、没反应会停',async()=>{
  const {asked,run}=bench();
  assert.equal((await run('进连接','设置',['我觉得应该点连接','{"do":[{"tap":«连接»},{"done":"到了"}]}'])).completed,true);
  assert.ok(asked[1].includes('注意：上一次的回复不是要求的 JSON'));
  assert.equal((await run('进连接','设置',['{"do":[{"tap":99}]}','{"do":[{"tap":98}]}'])).stopped,'CONFUSED');
  const same='{"do":[{"tap":«电池»}]}';assert.equal((await run('看电池','设置',[same,same,same])).stopped,'LOOPING');
  const idle=await run('看电池','设置',['电池','通知','声音和振动','账户'].map(name=>`{"do":[{"tap":«${name}»}]}`));
  assert.equal(idle.stopped,'NO_CHANGE');assert.ok(((idle.screen as Json).ui_nodes as Json[]).length);
});
test('用户补一句先停，停止任务直接抛出、不再碰屏幕',async()=>{
  const {phone,asked,run}=bench();let heard=false;
  const result=await run('进连接','设置',['{"do":[{"tap":«连接»},{"tap":"WLAN"}]}'],{interrupted:()=>{const now=heard;heard=asked.length>0;return now;}});
  assert.equal(result.stopped,'USER_MESSAGE');
  const before=phone.calls.length,count=asked.length;
  await assert.rejects(run('进连接','设置',['{"do":[{"tap":«连接»}]}'],{checkpoint:async()=>{if(asked.length>count)throw Error('CANCELLED');}}),/CANCELLED/);
  assert.equal(phone.calls.length,before+2);
});
test('请求失败重试一次再交回，缺应用缺目标说清原因',async()=>{
  const phone=new FakePhone(),loop=new ScreenLoop({tools:phone.run,ask:async()=>{throw Error('断线');},sleep:async()=>{}});
  const failed=(await loop.execute({goal:'进连接',app:'设置'})).json;
  assert.equal(failed.stopped,'MODEL_FAILED');assert.equal(failed.requests,2);assert.ok((failed.screen as Json).observation_id);
  const {run}=bench(),missing=await run('看看','不存在的应用',[]);
  assert.equal(missing.ok,false);assert.equal(missing.code,'APP_NOT_FOUND');assert.equal((await run('','',[])).ok,false);
});
test('读不出字的页面改看截图按位置点；不能看图就交回；截图上的付款一样停',async()=>{
  const blank={ok:true,observation_id:'o1',package:'com.web',ui_nodes:[]},calls:[string,Json][]=[];
  const tools=async(name:string,args:Json):Promise<PhoneResult>=>{calls.push([name,args]);return {json:{...blank},images:args.include_screenshot?['data:image/png;base64,x']:[]};};
  const {asked,run}=bench();
  const seen=await run('点开始','',['{"do":[{"xy":[500,900],"name":"开始"}]}','{"do":[{"done":"开始了"}]}'],{tools,sees:true});
  assert.equal(seen.completed,true);assert.ok(asked[0].includes('后面这张截图'));
  const tap=calls.find(call=>call[0]==='tap')![1];assert.equal(tap.y,900);assert.equal(tap.coordinate_space,'normalized');
  asked.length=0;assert.equal((await run('点开始','',[],{tools})).stopped,'UNREADABLE');assert.equal(asked.length,0);
  assert.equal((await run('付款','',['{"do":[{"xy":[500,900],"name":"立即支付"}]}'],{tools,sees:true})).stopped,'SENSITIVE');
});
test('密码框、授权窗口只交给用户；键盘挡住先收起再点一次',async()=>{
  const screen=(app:string,nodes:Json[],more:Json={}):Json=>({ok:true,observation_id:'o1',package:app,screen:{width:1000,height:2000},ui_nodes:nodes,...more});
  const calls:string[]=[],once=(json:Json)=>async(name:string):Promise<PhoneResult>=>{calls.push(name);return {json,images:[]};};
  const {run}=bench(),box={index:3,text:'',hint:'支付密码',class:'TextInput',editable:true,clickable:true,bounds:'[0,500][500,590]'};
  const typed=await run('输密码','',['{"do":[{"type":"123456"}]}'],{tools:once(screen('com.demo.shop',[...names('甲','乙','丙'),box]))});
  assert.equal(typed.stopped,'SENSITIVE');assert.match(String(typed.reason),/用户本人填写/);assert.deepEqual(calls,['observe_screen']);
  assert.equal((await run('允许','',[],{tools:once(screen('com.ohos.permissionmanager',names('允许','不允许','取消')))})).stopped,'PERMISSION_REQUIRED');
  let ime=true;const done:string[]=[];
  const covered=async(name:string):Promise<PhoneResult>=>{done.push(name);if(name==='press_key')ime=false;return {json:screen('com.demo.form',names('甲','乙','完成'),{keyboard:{known:true,visible:ime,bounds:'[0,150][1000,2000]'}}),images:[]};};
  assert.equal((await run('点完成','',['{"do":[{"tap":2}]}','{"do":[{"done":"好了"}]}'],{tools:covered})).completed,true);
  assert.deepEqual(done.slice(0,3),['observe_screen','press_key','observe_screen']);assert.ok(done.includes('tap_element'));
});
test('回复读得宽，断在动作里的不照做',()=>{
  const acts=(raw:string)=>parseReply(raw)?.acts;
  assert.deepEqual(acts('{"do":[{"tap":3}]}'),[{kind:'tap',spot:{index:3,name:''}}]);
  assert.deepEqual(acts('好的 {"do":{"tap":"3"}} 就这样'),[{kind:'tap',spot:{name:'3'}}]);
  assert.deepEqual(acts('{"back":true}'),[{kind:'back'}]);
  assert.deepEqual(acts('```json\n{"do":[{"type":"a}b","into":2,"enter":true}]}\n```'),[{kind:'type',text:'a}b',into:{index:2,name:''},enter:true}]);
  assert.deepEqual(acts('{"do":[{"scroll":"down","until":"语言"}]}'),[{kind:'scroll',direction:'down',until:'语言'}]);
  assert.equal(acts('{"do":[{"fly":1}]}'),undefined);assert.equal(acts('点第三个'),undefined);
  assert.deepEqual(acts('{"do":[{"done":"第一条 52 分钟，第二'),[{kind:'done',result:'第一条 52 分钟，第二'}]);
  assert.equal(acts('{"do":[{"tap":3},{"tap":1'),undefined);assert.equal(acts('{"do":[{"xy":[12,30],"name":"发'),undefined);
  assert.equal(parseReply('{"do":[{"back":true}],"note":"价格 79"}')?.note,'价格 79');
  assert.deepEqual(parseReading('{"page":"设置","items":[["返回",50,60],["蓝牙",500,1200],["显示",400,30')?.items,[{x:50,y:60,name:'返回'}]);
});
test('付款、登录这类按钮要停，普通导航不停，「确定」看在问什么',()=>{
  for(const label of ['发送','立即支付','删除','呼叫快车','登录','提交订单','拨打','注销账号','Sign in','Buy','确定（删除照片）'])assert.ok(handBack(label),label);
  for(const label of ['搜索','连接','蓝牙','确定','下一步','Signature','通话记录'])assert.ok(!handBack(label),label);
  assert.ok(handBack('确定',screenRows(names('要删除这条记录吗','取消','确定'))));assert.ok(!handBack('确定',screenRows(names('选择日期','取消','确定'))));
});
test('比画面：状态栏不算，换屏算；补黑边的位置换回屏幕',()=>{
  const draw=(ink:(x:number,y:number)=>boolean):GrayPicture=>{const gray=new Uint8Array(270*600);for(let y=0;y<600;y++)for(let x=0;x<270;x++)gray[y*270+x]=ink(x,y)?20:240;return {width:270,height:600,gray};};
  const list=draw((x,y)=>x<120&&y%40<12),clock=draw((x,y)=>x<120&&y%40<12||y<10&&x>200);
  assert.equal(comparePictures(list,clock)?.cells,0);assert.equal(comparePictures(undefined,list),undefined);
  assert.ok(pictureMoved(comparePictures(list,draw((x,y)=>x>150&&y%60<20))!));
  assert.deepEqual(toScreen({image:'',across:2.25,down:1},444,500),{x:999,y:500});assert.equal(toScreen({image:'',across:2.25,down:1},700,500),undefined);
});
