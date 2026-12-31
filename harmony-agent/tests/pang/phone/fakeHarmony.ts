// 会回答系统命令的假鸿蒙手机：界面树、点按、打字、开应用都走真实的命令写法。内容全是编造的。
import type {LinkChannel} from '../../../entry/src/main/ets/core/pang/phone/phoneLink';
import type {ShellSaid} from '../../../entry/src/main/ets/core/pang/phone/harmonyScreen';
type Node={attributes:Record<string,string>;children:Node[]};
export function node(type:string,bounds:string,more:Record<string,string>={},children:Node[]=[]):Node{return {attributes:{type,bounds,visible:'true',enabled:'true',...more},children};}
export const PANG='com.example.harmonyagent',SETTINGS='com.demo.settings',CHAT='com.demo.chat',BANK='com.demo.bank',SHOP='com.demo.shop';
export class FakeHarmony implements LinkChannel {
  available=true;front=SETTINGS;commands:string[]=[];draft='';sent:string[]=[];page='';bluetooth=true;keyboard=false;
  port=40001;trust:'yes'|'ask'|'no'='yes';asked=0;alive=true;hang='';found=0;shopLogin=false;dropped:string[]=[];names=true;
  apps:Record<string,string>={[SETTINGS]:'设置',[CHAT]:'演示聊天',[BANK]:'支付宝',[PANG]:'PANG'};
  async connect(target:string):Promise<string>{return this.alive&&target==='127.0.0.1:'+this.port?'Connect OK':'[Fail]Connect failed';}
  async drop(target:string):Promise<void>{this.dropped.push(target);}
  async identity():Promise<string>{this.asked++;return this.trust==='yes'?'uid=2000(shell)':this.trust==='no'?'[Fail][E000003]:The device denied the access':'[Fail][E000002]:The device unauthorized.';}
  async findPort():Promise<number>{return this.found;}
  async run(_target:string,command:string):Promise<ShellSaid>{
    if(!this.alive||this.hang&&command.includes(this.hang))throw Error('连接中断');
    this.commands.push(command);return this.answer(command);
  }
  private answer(command:string):ShellSaid{
    const ok=(text=''):ShellSaid=>({code:0,text});
    if(command==='true')return ok();
    if(command.includes('dumpLayout'))return ok('DumpLayout saved to:x\n'+JSON.stringify(this.tree()));
    if(command.includes('snapshot_display'))return ok('/9j/'+'A'.repeat(400)+'\n'+'B'.repeat(76)+'==');
    if(command.startsWith('param get'))return ok('演示系统 1.0');
    if(command.startsWith('uitest --version'))return ok('6.0.2.1');
    if(command==='bm dump -a -l')return ok(this.names?Object.entries(this.apps).map(([bundle,name])=>`${bundle} ${name}`).join('\n'):'error: unknown option.');
    if(command==='bm dump -a')return ok('ID: 100:\n'+Object.keys(this.apps).map(bundle=>'\t'+bundle).join('\n'));
    const dump=/^bm dump -n (\S+)$/.exec(command);
    if(dump)return ok(this.apps[dump[1]]?dump[1]+':\n'+JSON.stringify({entryModuleName:'entry',hapModuleInfos:[{name:'lib',mainAbility:''},{name:'entry',mainAbility:'EntryAbility'}]}):'error: failed to get information');
    const start=/^aa start -b (\S+) -a EntryAbility$/.exec(command);
    if(start){this.front=start[1];this.page='';return ok('start ability successfully.');}
    const click=/^uitest uiInput click (\d+) (\d+)$/.exec(command);
    if(click){this.click(Number(click[1]),Number(click[2]));return ok('No Error');}
    const type=/^uitest uiInput inputText (\d+) (\d+) '([\s\S]*)'$/.exec(command);
    // 真手机上 inputText 会先点一下那个位置：点在框外，光标就没了，字也不会出来。
    if(type&&this.front===SHOP&&!(this.page&&Number(type[2])<160)){this.keyboard=false;return ok('No Error');}
    if(type){this.draft+=type[3].replace(/'\\''/g,"'");this.keyboard=true;return ok('No Error');}
    if(command==='uitest uiInput keyEvent 2055'){this.draft='';return ok('No Error');}
    if(command==='uitest uiInput keyEvent Home'){this.front='com.demo.launcher';this.page='';this.keyboard=false;return ok('No Error');}
    if(command==='uitest uiInput keyEvent Back'){if(this.keyboard)this.keyboard=false;else this.page='';return ok('No Error');}
    return ok('No Error');
  }
  private click(x:number,y:number):void{
    if(this.front===SETTINGS&&!this.page&&y>=200&&y<300)this.page='蓝牙';
    else if(this.front===SETTINGS&&this.page&&x>800&&y>=200&&y<300)this.bluetooth=!this.bluetooth;
    else if(this.front===SHOP&&!this.page&&y>=300&&y<400){this.page=this.shopLogin?'登录':'搜索';this.keyboard=true;}
    else if(this.front===CHAT&&y>=1800&&x<700)this.keyboard=true;
    else if(this.front===CHAT&&y>=1800&&this.draft){this.sent.push(this.draft);this.draft='';}
  }
  tree():Node{
    const rows=(this.front===SETTINGS?this.page?[node('Text','[60,100][400,180]',{text:'蓝牙'}),node('Text','[60,200][400,300]',{text:'蓝牙'}),node('Toggle','[850,210][1000,290]',{clickable:'true',checkable:'true',checked:String(this.bluetooth)})]
        :[node('Text','[60,100][400,180]',{text:'设置'}),node('Row','[0,200][1080,300]',{clickable:'true'},[node('Text','[60,210][300,290]',{text:'蓝牙'})]),node('List','[0,300][1080,1900]',{scrollable:'true'},[node('Text','[60,310][300,390]',{text:'显示和亮度'})])]
      :this.front===SHOP?this.page?[node('TextInput','[40,60][900,140]',{text:this.draft,hint:this.shopLogin?'登录密码':'搜商品',focused:String(this.keyboard),clickable:'true'})]
        :[node('Text','[60,100][400,180]',{text:'演示商店'}),node('Search','[40,300][1040,400]',{hint:'搜商品',clickable:'true'})]
      :this.front===CHAT?[node('Text','[60,100][400,180]',{text:'小明'}),node('TextInput','[40,1800][700,1880]',{text:this.draft,hint:'说点什么',focused:String(this.keyboard),clickable:'true'}),node('Button','[800,1800][1000,1880]',{text:'发送',clickable:'true'})]
      :[node('Text','[60,100][400,180]',{text:'页面'}),node('Text','[60,300][400,380]',{text:'一行'}),node('Text','[60,500][400,580]',{text:'两行'}),node('TextInput','[40,900][700,980]',{hint:'请输入登录密码',clickable:'true'})]);
    const windows=[node('root','[0,0][1080,60]',{bundleName:'com.ohos.sceneboard'},[node('Text','[20,5][100,50]',{text:'08:00'})]),node('root','[0,0][1080,2000]',{bundleName:this.front},rows)];
    if(this.keyboard)windows.push(node('root','[0,0][1080,2000]',{bundleName:'com.demo.inputmethod'},[node('Button','[0,1500][100,1700]',{text:'q',clickable:'true'}),node('Button','[980,1700][1080,1790]',{text:'l',clickable:'true'})]));
    return node('','[0,0][1080,2000]',{},windows);
  }
}
