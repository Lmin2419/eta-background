// Offline home journey only. Never registered in the production page list.
// Start with two generated session values. Saving, closing and reopening use
// the same editor, profile and metadata paths as the regular application.
import { utf8Size } from '../core/eta/searchSuggestionsBudget';
import { previewController } from '../core/foundation/previewFixture';
import { SecretStorage } from '../core/profiles';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { WorkspaceMetrics as W } from '../core/pang/shell/workspaceSizing';
import { registerEtaFonts } from '../platform/EtaFonts';

class ProfilePreviewStorage implements SecretStorage {
  private data:Map<string,string>=new Map();
  async put(alias:string,value:string):Promise<void>{
    // Mirror the platform ASSET byte limit. Native replays use the real ASSET port.
    if(utf8Size(value)>1024){
      throw Error('安全存储的 API Key 不能超过 1024 字节，可关闭保存密钥');
    }
    this.data.set(alias,value);
  }
  async get(alias:string):Promise<string>{
    const value=this.data.get(alias);if(!value)throw Error('无法读取已保存密钥，请重新填写；原配置尚未改动');
    return value;
  }
  async remove(alias:string):Promise<void>{this.data.delete(alias);}
}

@Entry
@Component
struct PangSecureProfilePreview {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  @State private preferredVp:number=W.DefaultListWidth;
  private controller=previewController(false,undefined,{profileSecrets:new ProfilePreviewStorage()});
  private unsubscribe:(()=>void)|undefined;
  private ready:boolean=false;
  private async initialize():Promise<void>{
    await this.controller.initialize();
    const store=this.controller.ports.profiles;
    const longer=await store.save({id:'',name:'超长测试服务',baseUrl:'https://overflow.invalid/v1',model:'示例模型',
      models:['示例模型','示例推理模型'],protocol:'chat_completions',streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    longer.id='oversize';
    const sample=store.document.profiles.find(row=>row.id==='preview');
    if(!sample)throw Error('Missing sample profile');
    // Previewer's UUID API returns an empty mock. Use distinct generated
    // ASCII test data, never a usable model credential.
    const value=Date.now().toString(36)+Math.random().toString(36).slice(2);
    const overflow=value.repeat(Math.ceil(1025/value.length));
    store.rememberSessionKey(longer.id,longer.baseUrl,overflow);
    store.rememberSessionKey(sample.id,sample.baseUrl,value);
    if(await store.key(longer)!==overflow||await store.key(sample)!==value)throw Error('Missing session input');
    const first=['preview','oversize'];
    await store.reorder([...first,...store.document.profiles.filter(p=>!first.includes(p.id)).map(p=>p.id)]);
    await store.select('preview');
    this.ready=true;this.state=this.controller.shellProperties();
  }
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.controller.subscribe(()=>{if(this.ready)this.state=this.controller.shellProperties();});
    void this.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      if(this.state.ready){
        PangShellWorkspace({controller:this.controller,preview:true,preferredVp:this.preferredVp,
          onResizeEnd:(width:number)=>{this.preferredVp=width;}})
      }
    }.width('100%').height('100%')
  }
}
