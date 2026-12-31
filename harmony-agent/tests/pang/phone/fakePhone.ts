// 会动的假手机，移植自安卓 agent/operate/FakePhone.kt @ bc97071：点了真的会变，参数和返回跟真机一样。
import type {Json} from '../../../entry/src/main/ets/core/pang/phone/screenTable';
import type {PhoneResult} from '../../../entry/src/main/ets/core/pang/phone/screenLoop';
interface Widget {text?:string;desc?:string;hint?:string;kind?:string;checked?:boolean;selected?:boolean;inner?:string[];columns?:number;field?:string;
  type?:(value:string)=>void;enter?:()=>void;tap?:()=>void}
export class FakePhone {
  calls:string[]=[];beforeAction?:()=>void;toast='';bluetooth=true;sent:string[][]=[];typed:Record<string,string>={};display='0';
  app='launcher';stack:string[]=[];page=0;
  private pending?:[number,string];private fresh=true;private ids=0;private latest='';
  private readonly apps:Record<string,string>={设置:'com.demo.settings',微信:'com.demo.chat',计算器:'com.demo.calculator',网易云音乐:'com.demo.music',淘宝:'com.demo.shop'};
  private go(name:string):void{this.stack.push(name);this.page=0;}
  private back():void{if(this.stack.length){this.stack.pop();this.page=0;}else this.app='launcher';}
  launch(app:string):void{this.app=app;this.stack=[];this.page=0;this.typed={};}
  private row(title:string,more:string[]=[],tap:()=>void=()=>{}):Widget{return {kind:'Row',inner:[title,...more],tap};}
  private icon(desc:string,tap:()=>void=()=>{}):Widget{return {desc,kind:'Image',tap};}
  private button(text:string,tap:()=>void=()=>{}):Widget{return {text,kind:'Button',tap};}
  private toggle(title:string,on:boolean,tap:()=>void=()=>{}):Widget[]{return [{text:title},{kind:'Toggle',checked:on,tap}];}
  private input(id:string,hint:string,enter?:()=>void):Widget{return {text:this.typed[id]||'',hint,kind:'TextInput',field:id,type:value=>{this.typed[id]=value;},enter,tap:()=>{}};}
  private pages():Widget[][]{
    const at=this.stack[this.stack.length-1];
    if(this.app==='com.demo.settings'){
      if(at==='连接')return [[this.icon('返回',()=>this.back()),{text:'连接'},this.row('WLAN',['Home-5G'],()=>this.go('WLAN')),...this.toggle('蓝牙',this.bluetooth,()=>{this.bluetooth=!this.bluetooth;}),
        ...this.toggle('NFC',true),...this.toggle('飞行模式',false),this.row('SIM 卡管理器'),this.row('移动热点和网络共享'),this.row('更多连接设置')]];
      if(at==='WLAN')return [[this.icon('返回',()=>this.back()),{text:'WLAN'},...this.toggle('开启',true),{text:'可用网络'},this.row('Office-5G',['加密']),this.row('Office-Guest',['加密'])]];
      if(at==='关于手机')return [[this.icon('返回',()=>this.back()),{text:'关于手机'},this.row('型号',['DEMO-1']),this.row('状态信息')]];
      return [[{text:'设置'},{text:'搜索',tap:()=>{}},this.row('账户',['云服务']),this.row('连接',['WLAN','蓝牙'],()=>this.go('连接')),this.row('声音和振动'),this.row('通知'),this.row('显示',['亮度']),this.row('电池',['电源'])],
        [this.row('壁纸和样式'),this.row('主题'),this.row('位置'),this.row('应用程序')],[this.row('软件更新'),this.row('使用手册'),this.row('关于手机',['状态'],()=>this.go('关于手机'))]];
    }
    if(this.app==='com.demo.chat'){
      if(at){const draft=this.typed.chat||'';return [[this.icon('返回',()=>this.back()),{text:at},{text:'好的，明天见'},...this.sent.filter(m=>m[0]===at).map(m=>({text:m[1]})),this.input('chat',''),this.icon('表情'),
        ...(draft?[this.button('发送',()=>{this.sent.push([at,draft]);this.typed.chat='';})]:[this.icon('更多功能按钮')])]];}
      const chat=(name:string):Widget=>this.row(name,['收到'],()=>{this.typed.chat='';this.go(name);});
      return [[{text:'微信'},this.icon('搜索'),chat('文件传输助手'),chat('张三丰'),chat('张三'),chat('李四'),{text:'通讯录',tap:()=>{}}]];
    }
    if(this.app==='com.demo.calculator')return [[{text:this.display,desc:'结果'},...['AC','⌫','%','÷','7','8','9','×','4','5','6','-','1','2','3','+','0','.','='].map(key=>({text:key,kind:'Button',columns:4,tap:()=>this.press(key)}))]];
    if(this.app==='com.demo.music'||this.app==='com.demo.shop'){
      const id=this.app.split('.')[2],done=():void=>this.go('结果');
      if(at==='搜索')return [[this.icon('返回',()=>this.back()),this.input(id,'热门',done),this.button('搜索',done),{text:'历史搜索'}]];
      if(at)return [[this.icon('返回',()=>this.back()),{text:'综合',selected:true,tap:()=>{}},this.row('第一条'),this.row('第二条')]];
      return [[{text:'首页'},{text:id==='music'?'晴天 周杰伦':'充电宝 20000毫安',tap:()=>this.go('搜索')},this.row('每日推荐'),this.row('排行榜')]];
    }
    return [Object.entries(this.apps).map(([name,app])=>this.button(name,()=>this.launch(app)))];
  }
  private press(key:string):void{
    const calculate=():void=>{if(!this.pending)return;const [left,op]=this.pending,right=Number(this.display);this.display=String(op==='×'?left*right:op==='+'?left+right:op==='-'?left-right:Math.trunc(left/right));};
    if(key==='AC'){this.display='0';this.pending=undefined;this.fresh=true;}
    else if(/\d/.test(key)){this.display=this.fresh?key:this.display+key;this.fresh=false;}
    else if(key==='='){calculate();this.pending=undefined;this.fresh=true;}
    else if('×+-÷'.includes(key)){calculate();this.pending=[Number(this.display),key];this.fresh=true;}
  }
  private nodes():{widget:Widget;json:Json}[]{
    const out:{widget:Widget;json:Json}[]=[],all=this.pages();
    const add=(widget:Widget,text:string,kind:string,l:number,t:number,r:number,b:number,main:boolean,more:Json={}):void=>{out.push({widget,json:{index:out.length,text,desc:main||!widget.inner?widget.desc||'':'',class:kind,package:this.app,
      bounds:`[${l},${t}][${r},${b}]`,center:{x:(l+r)/2,y:(t+b)/2},clickable:main&&!!widget.tap,editable:main&&!!widget.type,enabled:true,
      ...(main&&widget.checked!==undefined?{checked:widget.checked}:{}),...(widget.selected?{selected:true}:{}),...(main&&widget.hint?{hint:widget.hint}:{}),...more}});};
    if(all.length>1)add({},'','List',0,200,1080,2300,true,{scrollable:true});
    let top=200,column=0;
    for(const widget of all[Math.min(this.page,all.length-1)]){
      const kind=widget.kind||'Text';
      if(kind==='Toggle')add(widget,'',kind,880,top-170,1040,top-50,true);
      else if(widget.columns){add(widget,widget.text!,kind,column*270,top,column*270+270,top+180,true);if(++column===widget.columns){column=0;top+=200;}}
      else if(widget.inner){add(widget,'',kind,0,top,860,top+180,true);widget.inner.forEach((value,line)=>add(widget,value,'Text',60,top+10+line*40,800,top+45+line*40,false));top+=200;}
      else{add(widget,widget.text||'',kind,60,top,860,top+160,true);top+=200;}
    }
    return out;
  }
  private observation():Json{this.latest='o'+ ++this.ids;return {ok:true,observation_id:this.latest,package:this.app,focus:{package:this.app},screen:{width:1080,height:2400},ui_nodes:this.nodes().map(node=>node.json)};}
  readonly run=async(name:string,args:Json):Promise<PhoneResult>=>({json:this.execute(name,args),images:[]});
  execute(name:string,args:Json):Json{
    this.calls.push(name);
    if(name==='observe_screen')return this.observation();
    if(name==='launch_app'){
      const app=(args.package_name as string)||this.apps[args.app_name as string];
      if(!app||!Object.values(this.apps).includes(app))return {ok:false,code:'APP_NOT_FOUND',message:'没有这个应用'};
      this.launch(app);return {ok:true,package_name:app};
    }
    const hook=this.beforeAction;this.beforeAction=undefined;hook?.();
    if(args.observation_id&&args.observation_id!==this.latest)return {ok:false,code:'OBSERVATION_STALE',operationMayHaveRun:false};
    const target=typeof args.index==='number'?this.nodes()[args.index]?.widget:undefined,result:Json={ok:true};
    if(name==='tap_element')target?.tap?.();
    else if(name==='press_key')this.back();
    else if(name==='type_text'){(target||this.nodes().find(node=>node.widget.type)?.widget)?.type?.(args.text as string);if(args.submit)target?.enter?.();}
    else if(name==='scroll'||name==='scroll_element'){const last=this.pages().length-1,next=Math.max(0,Math.min(last,this.page+(args.direction==='down'?1:-1)));result.moved=next!==this.page;this.page=next;}
    if(this.toast){result.action_feedback={texts:[{text:this.toast}]};this.toast='';}
    return {...result,after:this.observation()};
  }
}
