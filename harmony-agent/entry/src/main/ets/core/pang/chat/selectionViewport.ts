// The selection toolbar replaces both the editor and bottom navigation.
// Keep the existing viewport while selecting, even when that frees extra space.
// A new page receipt or window size invalidates this one-shot measurement.
export class SelectionViewport {
  private width=0;
  private height=0;
  private active=false;
  private pageToken=0;
  private measuredSelection=false;
  private retainedHeight=0;

  update(active:boolean,pageToken:number,keyboardVisible:boolean):number {
    if(active&&!this.active){
      this.retainedHeight=this.height;
      this.pageToken=pageToken;
      this.measuredSelection=false;
    }
    if(!active||keyboardVisible||this.pageToken!==pageToken)this.retainedHeight=0;
    this.active=active;
    return this.retainedHeight;
  }

  measure(width:number,height:number):number {
    if(width!==this.width||(this.measuredSelection&&height!==this.height))this.retainedHeight=0;
    this.measuredSelection=this.active;
    this.width=width;
    this.height=height;
    return this.retainedHeight;
  }
}
