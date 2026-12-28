// Explicit local PNG picker surface for an actual foreground owner. Unregistered
// candidate until the host can supply real route/ability lifecycle and SDK receipt.
import { EtaTextButton } from '../../eta/components/EtaControls';
import { common } from '@kit.AbilityKit';
import { LocalPngPickerSession } from '../../../core/pang/media/localPngPicker';
import { SelectedPngBytes } from '../../../core/pang/media/selectedPngPreview';
import { LocalPngDocumentPicker } from '../../../platform/pang/media/LocalPngDocumentPicker';
import { SelectedPngViewer } from './SelectedPngViewer';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
@Component
export struct LocalPngPickerSurface {
  context:common.UIAbilityContext|undefined=undefined;
  // Must read the real current foreground owner/route at the instant of invocation.
  // A host without a proven foreground identity cannot activate the picker.
  currentForeground:()=>boolean=()=>false;
  onClose:()=>void=()=>{};
  @State private pending:boolean=false;
  @State private failed:boolean=false;
  @State private blocked:boolean=false;
  @State private chosen:SelectedPngBytes|null=null;
  private mounted:boolean=false;
  private generation:number=0;
  private session:LocalPngPickerSession|undefined=undefined;
  aboutToAppear():void{this.mounted=true;this.generation++;if(this.context&&!this.session)this.session=new LocalPngPickerSession(new LocalPngDocumentPicker(this.context));}
  aboutToDisappear():void{this.mounted=false;this.invalidate();}
  private invalidate():void{this.generation++;this.session?.cancel();this.chosen=null;}
  private close():void{this.invalidate();this.onClose();}
  private async open():Promise<void>{
    const session=this.session;if(!session||!this.mounted||!this.currentForeground()||this.pending||this.blocked||this.chosen)return;
    const own=++this.generation;this.pending=true;this.failed=false;
    const result=await session.choose(()=>this.mounted&&own===this.generation&&this.currentForeground());
    this.pending=false;
    if(result.status==='close-failed'){this.blocked=true;this.failed=true;return;}
    if(!this.mounted||own!==this.generation||!this.currentForeground())return;
    if(result.status==='opened')this.chosen=result.selection;else if(result.status==='invalid')this.failed=true;
  }
  build(){Column({space:S.Dp12}){
    if(this.chosen){SelectedPngViewer({selected:this.chosen,selectedId:this.chosen.candidate.id,onClose:()=>{this.invalidate();}})}
    else{
      Row(){EtaTextButton({text:$r('app.string.action_close'),onAction:()=>this.close()})}.width('100%')
      EtaTextButton({text:$r('app.string.chat_image_attachment'),controlId:'pang-media-local-png-open',
        isEnabled:this.context!==undefined&&this.currentForeground()&&!this.pending&&!this.blocked,onAction:()=>{void this.open();}})
      if(this.pending){LoadingProgress().width(S.Dp24).height(S.Dp24)}
      if(this.failed){Text($r('app.string.imagegen_store_error_read_image_failed')).fontSize(F.Body1)}
    }
  }.width('100%').height('100%')}
}
