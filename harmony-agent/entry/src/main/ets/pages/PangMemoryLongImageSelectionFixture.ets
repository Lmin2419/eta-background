// Independent Previewer-only selected literal message fixture.
// Explicit buttons select existing synthetic IDs; no production route.
import { memoryLongImageFixture } from './PangMemoryLongImageFlowFixture';
import { PangLongImageMemoryPreview,NativeLongImageReceipt,LongImagePaletteInput } from '../ui/pang/data/PangLongImageMemoryPreview';

@Component
export struct PangMemoryLongImageSelectionFixture {
  onBack:()=>void=()=>{};
  private source=memoryLongImageFixture();
  // These literal ARGB values and user label must exactly match committed
  // base zh-Hans light pang_color/pang_line_data resources (asserted in tests).
  // This is only native renderer input; no replacement for native canvas APIs.
  private previewPalette():LongImagePaletteInput{
    return {paperArgb:0xFFFFFFFF,inkArgb:0xFF1A1A19,secondaryArgb:0xFF555450,questionArgb:0xFFF0EFEC,userLabel:'我'};
  }
  @State private ids:string[]=[];
  @State private showing:boolean=false;
  @State private receipt:string='';
  private choose(id:string):void{
    this.ids=this.ids.includes(id)?this.ids.filter(value=>value!==id):[...this.ids,id];
  }
  @Builder private choice(id:string,label:string){
    Button((this.ids.includes(id)?'Selected: ':'Choose: ')+label).id('pang-long-image-choose-'+id).onClick(()=>this.choose(id))
  }
  build(){
    Column({space:12}){
      if(this.showing){
        if(this.receipt){Text(this.receipt).id('pang-long-image-native-receipt').fontSize(10)}
        PangLongImageMemoryPreview({readConversation:()=>this.source,readSelection:()=>({conversationId:this.source.id,messageIds:this.ids}),
          readPreviewFixturePalette:()=>this.previewPalette(),
          onClose:()=>{this.showing=false;this.receipt='';},
          onFailure:(stage:string)=>{this.receipt='Test-only native preview failed at: '+stage;},
          onRendered:(receipt:NativeLongImageReceipt)=>{this.receipt='Test-only native memory bitmap: '+receipt.blocks+' blocks; every body line has ink; no filesystem';}}).layoutWeight(1)
      }else{
        Text('Test-only existing synthetic message selection').id('pang-long-image-selection-heading')
        this.choice('first-user','Selected question: 中文问候')
        this.choice('first-assistant','Selected multiline answer')
        this.choice('second-user','DO NOT RENDER UNSELECTED QUESTION')
        this.choice('second-assistant','Selected closing answer')
        Button($r('app.string.longimage39_preview')).id('pang-long-image-preview-action').enabled(this.ids.length>0).onClick(()=>{this.receipt='';this.showing=true;})
        Button('Test-only return').id('pang-long-image-fixture-return').onClick(this.onBack)
      }
    }.width('100%').height('100%')
  }
}
