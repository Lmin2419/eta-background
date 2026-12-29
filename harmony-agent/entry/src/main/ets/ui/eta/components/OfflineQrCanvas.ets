// Ported from agent/roleplay/CharacterQr.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LengthMetricsUnit } from '@kit.ArkUI';
import { OfflineQr } from '../../../core/eta/offlineQr';

// Paint the same module matrix we export, on pixel boundaries at any density.
// A quiet zone of at least four modules is required on each edge.
@Component
export struct OfflineQrCanvas {
  symbol?:OfflineQr;
  controlId:string='';
  label:Resource=$r('app.string.skill_transfer_qr');
  private canvas:CanvasRenderingContext2D=new CanvasRenderingContext2D(new RenderingContextSettings(false),LengthMetricsUnit.PX);
  private render():void{
    const qr=this.symbol;
    if(!qr)return;
    const c=this.canvas;
    const width=Math.round(c.width);
    const height=Math.round(c.height);
    const step=Math.floor(Math.min(width,height)/(qr.side+8));
    if(!step)return;
    const left=Math.floor((width-step*qr.side)/2);
    const top=Math.floor((height-step*qr.side)/2);
    c.fillStyle='#ffffff';
    c.fillRect(0,0,width,height);
    c.fillStyle='#000000';
    for(let y=0;y<qr.side;y++){
      let x=0;
      while(x<qr.side){
        if(!qr.modules[y*qr.side+x]){x++;continue;}
        const start=x++;
        while(x<qr.side&&qr.modules[y*qr.side+x])x++;
        c.fillRect(left+start*step,top+y*step,(x-start)*step,step);
      }
    }
  }
  build(){
    Canvas(this.canvas).width('100%').height('100%').backgroundColor('#ffffff')
      .id(this.controlId).accessibilityText(this.label).onReady(()=>this.render())
  }
}
