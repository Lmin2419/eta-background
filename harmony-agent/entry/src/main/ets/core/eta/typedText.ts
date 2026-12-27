// PANG 原创代码：输入框的文字来自控制器快照时，快照会晚一两帧到。人还在打字，旧内容写回去就会丢字。
// 这里记住「刚打的是什么」：晚到的旧内容不写回；别处真的改了内容（清空、换了一项）照常显示。
export class TypedText {
  private latest:string|undefined=undefined;
  private behind:string[]=[];
  /** onChange 里先调它，再交给控制器。 */
  typed(value:string):string {
    if(this.latest!==undefined&&value!==this.latest)this.behind.push(this.latest);
    this.latest=value;return value;
  }
  /** 输入框的 text 参数用它。 */
  show(incoming:string):string {
    if(this.latest===undefined||incoming===this.latest||!this.behind.includes(incoming)){this.latest=incoming;this.behind=[];return incoming;}
    return this.latest;
  }
}
