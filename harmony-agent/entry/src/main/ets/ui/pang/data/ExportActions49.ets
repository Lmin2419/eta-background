// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ArtifactExport,WebArtifactBar}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LengthMetrics } from '@kit.ArkUI';
import { ReplyArtifact } from '../../../core/pang/data/artifactHistory49';
import { exportArtifact } from '../../../platform/ExportArtifact49';

@Component
export struct ExportActions49 {
  @Prop card:ReplyArtifact={kind:'',body:'',title:'',complete:false};
  @Prop version:number=1;
  @Prop webBar:boolean=false;
  close:()=>void=()=>{};
  write:(ui:UIContext,item:ReplyArtifact,share:boolean,layer:string)=>Promise<boolean>=exportArtifact;
  @State private working:boolean=false;
  @State private result:string='';
  @State private stack:boolean=false;
  private generation:number=0;
  aboutToDisappear():void{this.generation++;}
  private async run(share:boolean):Promise<void>{
    if(this.working)return;
    const generation=++this.generation;
    this.working=true;this.result='';
    try{
      const ok=await this.write(this.getUIContext(),this.card,share,'artifact-view-chart-export');
      if(generation===this.generation&&ok&&!share)this.result='saved';
    }catch(_){
      if(generation===this.generation)this.result='failed';
    }finally{
      if(generation===this.generation)this.working=false;
    }
  }
  private adjustLayout(width:number):void{
    const ui=this.getUIContext();
    this.stack=width<324||ui.px2vp(ui.fp2px(10))>13;
  }
  @Builder private title(){
    Column(){
      Text(this.card.title||(this.card.kind==='html'?$r('app.string.artifact_html'):$r('app.string.artifact_svg')))
        .fontSize(17).lineHeight('22fp').fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).id('artifact-web-title')
      Text($r('app.string.artifact_version',this.version)).fontSize(13).lineHeight('18fp')
        .fontColor($r('app.color.pang_text_secondary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        .id('artifact-view-version')
    }.width(this.stack?'100%':undefined).layoutWeight(this.stack?0:1).alignItems(HorizontalAlign.Start)
  }
  @Builder private action(mode:string){
    Button(mode==='close'?$r('app.string.artifact_close'):mode==='share'?$r('app.string.artifact_share'):$r('app.string.artifact_save'))
      .type(ButtonType.Capsule).fontSize(16).fontWeight(FontWeight.Normal).fontColor($r('app.color.pang_text_primary'))
      .backgroundColor($r('app.color.pang_control_fill')).padding({left:this.webBar?12:16,right:this.webBar?12:16,top:6,bottom:6})
      .constraintSize({minWidth:48,minHeight:this.stack?53:44}).layoutWeight(this.webBar&&this.stack?1:0)
      .enabled(mode==='close'||!this.working).id('artifact-'+mode)
      .onClick(()=>{if(mode==='close')this.close();else void this.run(mode==='share');})
  }
  build(){
    Column(){
      if(this.webBar){
        Column({space:4}){
          if(this.stack){this.title()}
          Row({space:8}){
            if(!this.stack){this.title()}
            this.action('save')
            this.action('close')
          }.width('100%')
        }.width('100%').padding({left:12,right:12,top:6,bottom:6}).onAreaChange((_:Area,a:Area)=>this.adjustLayout(Number(a.width)))
      }else{
        Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(8)}}){
          this.action('save')
          this.action('share')
        }.width('100%')
      }
      if(this.result){
        Text(this.result==='saved'?$r('app.string.artifact_saved'):$r('app.string.artifact_failed'))
          .fontColor($r('app.color.pang_text_secondary')).id('artifact-export-result').padding({left:this.webBar?12:0})
      }
      if(this.webBar){Divider().color($r('app.color.pang_outline')).strokeWidth(1)}
    }.width('100%').alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_canvas'))
  }
}
