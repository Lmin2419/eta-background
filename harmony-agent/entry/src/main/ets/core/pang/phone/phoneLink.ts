// Ported from agent/device/harmony/HarmonyLink.kt @ bc97071。鸿蒙版和手机共用网络，直接连自己，不用电脑转接。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {connectAccepted,trustAnswer} from '../../trial/hdcAnswers';
import {HarmonyScreen,ShellSaid} from './harmonyScreen';

export type LinkPhase='idle'|'connecting'|'trust'|'checking'|'ready'|'failed';
/** port 没找到端口；refused 端口连不上；denied 用户点了拒绝；timeout 没等到；lost 连着的时候断了；unavailable 这个安装包没带连接部件。 */
export type LinkProblem='unavailable'|'port'|'refused'|'denied'|'timeout'|'lost';
/** 连上以后逐项试一遍的结果；detail 是看到了什么（几个控件、多大的图），不含屏幕内容。 */
export interface LinkCheck {id:'system'|'screenshot'|'layout'|'input'|'apps';ok:boolean;detail:string}
export interface LinkState {phase:LinkPhase;problem?:LinkProblem;checks:LinkCheck[];paired:boolean}
export interface LinkChannel {
  readonly available:boolean;
  /** 发连接请求，返回原文。 */
  connect(target:string):Promise<string>;
  drop(target:string):Promise<void>;
  /** 问一次身份，返回原文（没授权时是一段说明）。 */
  identity(target:string):Promise<string>;
  /** 命令没送到或连接断了要抛错；命令自己失败用 code 表示。 */
  run(target:string,command:string,timeoutMs:number):Promise<ShellSaid>;
  /** 问手机自己：调试服务现在开在哪个端口。问不到为 0。 */
  findPort():Promise<number>;
}
export interface EndpointStore {read():Promise<string>;write(endpoint:string):Promise<void>}
const LOCAL='127.0.0.1',TRUST_BY_HAND_MS=60_000,TRUST_IN_TASK_MS=20_000,TRUST_POLL_MS=1500,PROBE_MS=2500,IDLE_PROBE_MS=5000;

function ownNetwork(host:string):boolean{
  const part=host.split('.').map(Number);
  if(part.length!==4||part.some(n=>!Number.isInteger(n)||n<0||n>255))return false;
  return part[0]===127||part[0]===10||part[0]===192&&part[1]===168||part[0]===172&&part[1]>=16&&part[1]<=31;
}
/** 「43210」或手机设置里显示的「192.168.1.5:43210」。这条通道权限很高，只收本机和局域网地址。 */
export function parseEndpoint(text:string):{host:string;port:number}|undefined{
  const found=/^(?:(\d{1,3}(?:\.\d{1,3}){3}):)?(\d{1,5})$/.exec(text.replace(/：/g,':').replace(/\s/g,''));
  if(!found)return undefined;
  const host=found[1]||'',port=Number(found[2]);
  return port<1||port>65535||host&&!ownNetwork(host)?undefined:{host,port};
}

export class PhoneLink {
  readonly screen:HarmonyScreen;
  private current:LinkState={phase:'idle',checks:[],paired:false};
  private target='';private saved='';private loaded=false;private usedAt=0;
  /** 命令一条一条来；连接也排在这条队里。 */
  private queue:Promise<unknown>=Promise.resolve();private opening:Promise<boolean>|undefined;private round=0;
  constructor(private readonly channel:LinkChannel,private readonly store:EndpointStore,private readonly changed:()=>void=()=>{},
    private readonly sleep:(ms:number)=>Promise<void>=ms=>new Promise(resolve=>setTimeout(resolve,ms)),private readonly now:()=>number=Date.now){
    this.screen=new HarmonyScreen((command,timeoutMs)=>this.run(command,timeoutMs));
  }
  get state():LinkState{return {...this.current,checks:this.current.checks.map(check=>({...check}))};}
  get busy():boolean{return ['connecting','trust','checking'].includes(this.current.phase);}
  get available():boolean{return this.channel.available;}
  /** 以前连上过：断了也能自己重连，工具照样给模型用。 */
  get paired():boolean{return this.channel.available&&this.saved!=='';}
  async load():Promise<void>{
    if(this.loaded)return;
    this.loaded=true;
    const raw=await this.store.read().catch(()=>'');
    if(!this.saved&&parseEndpoint(raw))this.saved=raw;
    this.set({});
  }
  private set(next:Partial<LinkState>):void{
    this.current={...this.current,...next,paired:this.paired};
    if(next.phase&&next.phase!=='failed')delete this.current.problem;
    this.changed();
  }
  /** 界面上点「连接」。address 是手填的端口或 IP:端口，空的就自动找。已经在连时返回 false。 */
  async connect(address=''):Promise<boolean>{
    await this.load();
    if(this.busy||this.opening)return false;
    if(!await this.open(address||this.saved,TRUST_BY_HAND_MS))return false;
    const round=this.round;
    this.set({phase:'checking'});
    const checks=await this.check();
    if(round!==this.round)return false;
    if(!this.target)this.set({phase:'failed',problem:'lost',checks});
    else this.set({phase:'ready',checks});
    return !!this.target;
  }
  /** 不再用这条通道：断开并忘掉地址。手机那边的信任要在开发者选项里撤销。 */
  async forget():Promise<void>{
    this.round++;
    const old=this.target;this.target='';this.saved='';
    this.set({phase:'idle',checks:[]});
    await this.store.write('').catch(()=>{});
    if(old)await this.channel.drop(old).catch(()=>{});
  }
  /** 操作屏幕之前调：连着就用，断了就用上次的地址重连，端口变了就再找一次。 */
  async ensure():Promise<boolean>{
    await this.load();
    if(this.target){
      // 放了一会儿的连接可能已经被手机收掉，先探一下，别让点按发到断掉的连接上。
      if(this.now()-this.usedAt<IDLE_PROBE_MS)return true;
      if((await this.run('true',PROBE_MS)).code===0)return true;
    }
    return this.paired&&await this.open(this.saved,TRUST_IN_TASK_MS);
  }
  /** 回到前台时看一眼：原来连着的还在不在。只探测，不弹任何东西。 */
  async glance():Promise<void>{
    await this.load();
    if(this.target&&!this.busy&&this.now()-this.usedAt>=IDLE_PROBE_MS)await this.run('true',PROBE_MS);
  }
  private open(address:string,trustMs:number):Promise<boolean>{
    if(!this.opening)this.opening=this.openNow(address,trustMs).catch(()=>{this.set({phase:'failed',problem:'refused'});return false;}).finally(()=>{this.opening=undefined;});
    return this.opening;
  }
  private async openNow(address:string,trustMs:number):Promise<boolean>{
    const round=++this.round;
    this.target='';
    if(!this.channel.available){this.set({phase:'failed',problem:'unavailable'});return false;}
    this.set({phase:'connecting',checks:[]});
    const given=parseEndpoint(address),tried=new Set<string>();let problem:LinkProblem|undefined;
    // 手填的（或上次的）先试，不行再问手机现在开在哪个端口。
    for(const candidates of [async()=>given?[LOCAL,given.host].filter(Boolean).map(host=>host+':'+given.port):[],async()=>{const port=await this.channel.findPort().catch(()=>0);return port>0&&port<65536?[LOCAL+':'+port]:[];}])
      for(const target of await candidates()){
        if(tried.has(target))continue;
        tried.add(target);
        const failure=await this.tryOnce(target,trustMs,round);
        if(round!==this.round)return false;
        if(!failure){
          this.target=target;this.usedAt=this.now();this.saved=target;
          await this.store.write(target).catch(()=>{});
          this.set({phase:'ready'});return true;
        }
        await this.channel.drop(target).catch(()=>{});
        // 手机明确说不，或者等人点「信任」超时：换个地址也一样，别再弹第二次。
        if(failure==='denied'||failure==='timeout'){this.set({phase:'failed',problem:failure});return false;}
        problem=problem||failure;
      }
    if(round===this.round)this.set({phase:'failed',problem:problem||'port'});
    return false;
  }
  private async tryOnce(target:string,trustMs:number,round:number):Promise<LinkProblem|undefined>{
    try{if(!connectAccepted(await this.channel.connect(target)))return 'refused';}catch{return 'refused';}
    const deadline=this.now()+trustMs;
    while(round===this.round){
      const answer=trustAnswer(await this.channel.identity(target).catch(()=>''));
      if(answer==='trusted')return undefined;
      if(answer==='denied')return 'denied';
      if(answer==='lost')return 'refused';
      if(this.now()>=deadline)return 'timeout';
      if(this.current.phase!=='trust')this.set({phase:'trust'});
      await this.sleep(TRUST_POLL_MS);
    }
    return 'lost';
  }
  private run(command:string,timeoutMs:number):Promise<ShellSaid>{
    const work=async():Promise<ShellSaid>=>{
      const target=this.target;if(!target)return {code:null,text:''};
      try{return await this.channel.run(target,command,timeoutMs);}
      catch{
        // 断了，或者没等到回答：这一条算「不知道做没做」，下次用之前重新探。
        if(this.target===target){this.target='';if(this.current.phase!=='checking')this.set({phase:'failed',problem:'lost'});}
        return {code:null,text:''};
      }finally{this.usedAt=this.now();}
    };
    const next=this.queue.then(work,work);this.queue=next.catch(()=>{});return next;
  }
  /** 逐项试：看得到什么就说什么，不替用户点任何东西。 */
  private async check():Promise<LinkCheck[]>{
    const one=async(id:LinkCheck['id'],body:()=>Promise<[boolean,string]>):Promise<LinkCheck>=>{try{const [ok,detail]=await body();return {id,ok,detail};}catch{return {id,ok:false,detail:''};}};
    const screen=this.screen;
    return [
      await one('system',async()=>{const text=await screen.systemVersion();return [!!text,text];}),
      await one('screenshot',async()=>{const shot=await screen.screenshot();return [!!shot,shot?Math.round(shot.length*0.75/1024)+' KB':screen.problem];}),
      await one('layout',async()=>{const layout=await screen.layout(120);return [!!layout?.nodes.length,layout?`${layout.nodes.length} · ${layout.width}×${layout.height}`:screen.problem];}),
      await one('input',async()=>{const found=await screen.inputVersion();return [found.ok,found.text];}),
      await one('apps',async()=>{const count=(await screen.bundles()).length;return [count>0,String(count)];})
    ];
  }
}
