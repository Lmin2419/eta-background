// Ported from ui/components/ChatMessageItem.kt（revealedContent）@ bc97071。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
/** 一份回复放完一次就算放完：后面只是重新排版时不改回去，免得底下的按钮和结果卡片撤掉又重建、闪一下。正文变了或又开始生成才重新算。 */
export class RevealLatch {
  private text:string|undefined;
  next(complete:boolean,streaming:boolean,text:string):boolean{
    if(streaming||this.text!==text)this.text=undefined;
    if(complete&&!streaming)this.text=text;
    return complete||this.text!==undefined;
  }
}
