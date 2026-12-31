// 页面预览用的假手机：设置里能连上、能列应用、有几条操作记录和一次复盘。内容全是编造的，不碰真手机。
import {PhoneLink,LinkChannel} from '../pang/phone/phoneLink';
import {PhoneWork,SafetyDocument} from '../pang/phone/phoneWork';
import {ReviewArchive,ReviewFile,ReviewTask} from '../pang/phone/screenReview';
import {TimelineEntry} from '../pang/phone/actionSafety';

const APPS:Record<string,string>={'com.demo.settings':'设置','com.demo.chat':'演示聊天','com.demo.note':'演示便签','com.demo.bank':'支付宝'};
function answer(command:string):string{
  if(command.includes('dumpLayout')){
    const row=(text:string,top:number):object=>({attributes:{type:'Row',text,bounds:`[0,${top}][1080,${top+120}]`,clickable:'true'},children:[]});
    return JSON.stringify({attributes:{bounds:'[0,0][1080,2340]'},children:[{attributes:{bounds:'[0,0][1080,2340]',bundleName:'com.demo.settings',abilityName:'EntryAbility',type:'root'},children:[row('WLAN',300),row('蓝牙',420)]}]});
  }
  if(command.includes('snapshot_display'))return '/9j/'+'A'.repeat(64_000);
  if(command.startsWith('param get'))return 'PANG Demo 1.0';
  if(command==='bm dump -a -l')return JSON.stringify(Object.entries(APPS).map(([bundleName,label])=>({bundleName,label})));
  if(command==='bm dump -a')return Object.keys(APPS).join('\n');
  return command.startsWith('uitest --version')?'6.0.2.1':'No Error';
}
const channel:LinkChannel={available:true,connect:async()=>'Connect OK',drop:async()=>{},identity:async()=>'uid=2000(shell)',findPort:async()=>40001,run:async(_target,command)=>({code:0,text:answer(command)})};

function sampleReview():ReviewTask{
  const nodes=[{i:0,kind:'label',box:[60,180,420,280],click:false,text:'设置',class:'letters',length:2},{i:1,kind:'button',box:[0,300,1080,420],click:true,text:'T1',class:'letters',length:4},
    {i:2,kind:'button',box:[0,440,1080,560],click:true,text:'T2',class:'letters',length:2},{i:3,kind:'list',box:[0,300,1080,2200],click:false,text:'',class:'empty',length:0}];
  const step=(decision:string,why:string,target:number,ms:number,result:string)=>({decision,why,target,x:-1,y:-1,calls:decision==='open'?['launch_app']:['tap_element'],ms,result,nodes});
  return {format:1,elapsed:9400,stop:'LOOPING',steps:[step('open','navigate',-1,1800,'RETURNED'),step('tap','matched',2,900,'RETURNED'),step('scroll','seek',3,700,'UNCHANGED'),step('tap','matched',1,800,'LOOPING')],phase_ms:{observe:2100,model:4300,action:1900,wait:600,recheck:300}};
}
export function previewPhone():PhoneWork{
  const now=Date.now(),minute=60_000;
  const entry=(ago:number,tool:string,bundle:string,detail:string,outcome:TimelineEntry['outcome']='done'):TimelineEntry=>({at:now-ago,conversation:'preview',tool,bundle,detail,outcome});
  const documents:Partial<Record<SafetyDocument,unknown>>={timeline:[entry(26*60*minute,'launch_app','com.demo.note','演示便签'),entry(26*60*minute-20_000,'type_text','com.demo.note','12'),
    entry(3*minute,'launch_app','com.demo.settings','设置'),entry(3*minute-8000,'tap_element','com.demo.settings','蓝牙'),entry(2*minute,'tap_element','com.demo.chat','发送','confirm'),entry(minute,'launch_app','com.demo.bank','支付宝','protected')]};
  const files=new Map<string,{text:string;at:number}>([[`run${now-3*minute}-1.json`,{text:JSON.stringify(sampleReview()),at:now-3*minute}]]);
  const reviews=new ReviewArchive({list:async()=>[...files].map(([name,file]):ReviewFile=>({name,bytes:file.text.length,at:file.at})),read:async name=>files.get(name)?.text||'',
    write:async(name,text)=>{files.set(name,{text,at:Date.now()});},remove:async name=>{files.delete(name);}});
  let endpoint='',work:PhoneWork|undefined;
  const link=new PhoneLink(channel,{read:async()=>endpoint,write:async value=>{endpoint=value;}},()=>{work?.linkChanged();});
  work=new PhoneWork({link,ownBundle:'com.example.harmonyagent',keep:{start:async()=>{},say:()=>{},stop:async()=>{}},reviews,
    store:{read:async name=>documents[name],write:async(name,value)=>{documents[name]=value;}}});
  return work;
}
