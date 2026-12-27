import { FoundationController } from '../../../core/foundation/controller';
import { ImageEntry } from '../../../core/pang/media/imageGen';
import { PangShapes as R } from '../../../core/eta/pangTokens';

/** Images remain on the device even if the final model step returned no text. */
@Component
export struct GeneratedStrip {
  controller?:FoundationController;
  @Prop messageId:string='';
  @State private rows:ImageEntry[]=[];
  private unsubscribe?:()=>void;
  aboutToAppear():void{
    const studio=this.controller?.ports.images,owner=this.controller?.ports.chats.selectedId;
    if(!studio||!owner)return;
    this.unsubscribe=studio.observe(()=>{
      this.rows=studio.snapshot().gallery.filter(v=>v.owner===owner&&v.turn+'-user'===this.messageId);
    });
  }
  aboutToDisappear():void{this.unsubscribe?.();this.unsubscribe=undefined;}
  build(){
    Column({space:8}){
      ForEach(this.rows,(entry:ImageEntry)=>{
        Image(entry.uri).width('100%').aspectRatio(entry.width/entry.height).constraintSize({maxHeight:360})
          .objectFit(ImageFit.Contain).borderRadius(R.Md).accessibilityText(entry.prompt)
          .onClick(()=>this.controller?.openLinePage('ImageGenGallery'))
      },(entry:ImageEntry)=>entry.id)
    }.width('100%').visibility(this.rows.length?Visibility.Visible:Visibility.None)
  }
}
