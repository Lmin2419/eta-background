// Actual app-owned selected-message preview entry, from Android LongImagePreviewSheet @ bc970716.
// No save/share or external destination yet; native bitmap preview only.
import { FoundationController } from '../../../core/foundation/controller';
import { PangLongImageMemoryPreview,LongImagePaletteInput } from './PangLongImageMemoryPreview';

@Component
export struct ChatLongImagePreviewPage {
  @Prop conversationId:string='';
  @Prop session:number=0;
  controller:FoundationController|undefined=undefined;
  readPreviewFixturePalette:()=>LongImagePaletteInput|null=()=>null;
  private mountedId:string='';
  private mountedSession:number=0;
  aboutToAppear():void{this.mountedId=this.conversationId;this.mountedSession=this.session;}
  build(){
    PangLongImageMemoryPreview({
      readConversation:()=>this.controller?.readSelectedLongImageConversation(this.mountedId,this.mountedSession)??null,
      readSelection:()=>this.controller?.readSelectedLongImage(this.mountedId,this.mountedSession)??null,
      readPreviewFixturePalette:this.readPreviewFixturePalette,
      onClose:()=>this.controller?.closeSelectedLongImage(this.mountedId,this.mountedSession)
    })
  }
}
