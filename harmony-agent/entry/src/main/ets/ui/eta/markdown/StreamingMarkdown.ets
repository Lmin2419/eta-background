// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/StreamingMarkdown.kt,
// StaticMarkdown.kt, StreamingMarkdownStateCache.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { Revisions } from '../../../core/pang/data/artifactHistory49';
import { MarkdownBlock } from '../../../core/eta/markdown/markdownModel';
import { replyTailStart } from '../../../core/eta/markdown/replyPages';
import { MarkdownTone } from '../../../core/eta/markdown/markdownStylePolicy';
import { MarkdownRenderSession } from '../../../core/eta/markdown/markdownRendering';
import { EtaFrameLoop } from '../../../platform/EtaFrameLoop';
import { MarkdownBlocks } from './MarkdownContent';
@Component
export struct StreamingMarkdown {
  @Prop revisions:Revisions|undefined=undefined;
  @Prop @Watch('updateTarget') content:string='';
  @Prop @Watch('updateTarget') streaming:boolean=false;
  @Prop replyTail:boolean=false;
  @Prop tone:MarkdownTone='Answer';
  session:MarkdownRenderSession|undefined=undefined;
  @State private blocks:MarkdownBlock[]=[];
  @State private startedKeys:number[]=[];
  @State private mathLayoutReady:boolean=false;
  onRevealComplete:(complete:boolean)=>void=()=>{};
  private unsubscribe:(()=>void)|undefined=undefined;
  private frames:EtaFrameLoop|undefined=undefined;
  private mounted:boolean=false;
  aboutToAppear():void {
    this.mounted=true;this.session?.attach();
    this.frames=new EtaFrameLoop(this.getUIContext(),(seconds:number)=>{const coordinator=this.session?.state.revealCoordinator;coordinator?.advanceFrame(seconds);this.syncStarted();const complete=!!coordinator&&coordinator.drained&&!this.streaming&&!!this.session?.state.snapshot?.isComplete;if(this.mathLayoutReady!==complete)this.mathLayoutReady=complete;this.onRevealComplete(complete);return !!coordinator&&!coordinator.drained;});
    if(this.session)this.session.state.revealCoordinator.onPending=()=>{if(this.mounted)this.frames?.start();};
    this.unsubscribe=this.session?.subscribe(()=>this.publish());this.updateTarget();this.publish();
  }
  aboutToDisappear():void {this.mounted=false;if(this.session)this.session.state.revealCoordinator.onPending=null;this.unsubscribe?.();this.frames?.stop();this.session?.detach();}
  // Read at once after every step that can finish blocks, so a marker never blinks out for a frame.
  private syncStarted():void {const keys=Array.from(this.session?.state.revealCoordinator.started||new Set<number>());if(keys.join()!==this.startedKeys.join())this.startedKeys=keys;}
  private updateTarget():void {if(!this.mounted)return;this.session?.update(this.content,this.streaming);this.syncStarted();}
  private publish():void {
    if(!this.mounted||!this.session)return;
    const ready=!this.streaming&&!!this.session.state.snapshot?.isComplete&&this.session.state.revealCoordinator.isAnimationPaused;if(this.mathLayoutReady!==ready)this.mathLayoutReady=ready;
    const document=this.session.document;
    this.onRevealComplete(ready);
    this.blocks=this.replyTail?document.blocks.slice(replyTailStart(document.blocks)):document.blocks;
    this.session.state.revealCoordinator.retainBlocks(document.revealKeys);this.syncStarted();this.frames?.start();
  }
  build(){MarkdownBlocks({blocks:this.blocks,revisions:this.revisions,tone:this.tone,startedKeys:this.startedKeys,mathLayoutReady:this.mathLayoutReady,reveal:this.session?.state.revealCoordinator})}
}
