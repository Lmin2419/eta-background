// Ported from agent/voice/SpokenSentences.kt and SpeechPlaybackController.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { readableAnswer } from './readableAnswer';
export interface SpokenSentence {text:string;start:number;end:number}
export interface SpokenNotices {code:string;table:string;link:string}
export class SpokenSentences {
  private previous='';
  private offset=0;
  private done=false;
  private fence='';
  private table=false;
  private indented=false;
  constructor(private notices:SpokenNotices){}
  feed(source:string,final:boolean):SpokenSentence[]{
    if(this.done)return [];
    // Android's stream splitter stops on a rewrite or at 30,000 UTF-16
    // units. This applies to speech alone, never the stored or shown answer.
    if(source.length>30000||!source.startsWith(this.previous.slice(0,this.offset))){
      this.done=true;return [];
    }
    if(source===this.previous&&!final)return [];
    this.previous=source;
    this.done=final;
    const parts:SpokenSentence[]=[];
    const emit=(text:string,end:number):void=>{
      if(text.trim())parts.push({text,start:this.offset,end});
      this.offset=end;
    };
    while(this.offset<source.length){
      const newline=source.indexOf('\n',this.offset),end=newline<0?source.length:newline;
      const complete=newline>=0||final,next=Math.min(end+1,source.length);
      const line=source.slice(this.offset,end),left=line.trimStart();
      const beginning=this.offset===0||source[this.offset-1]==='\n';
      if(this.fence){
        if(!complete)break;
        if(left.startsWith(this.fence)&&left.trimEnd().split('').every(ch=>ch===this.fence[0]))this.fence='';
        this.offset=next;continue;
      }
      const fence=beginning?/^(`{3,}|~{3,})/.exec(left):null;
      if(fence){
        if(!complete)break;
        this.fence=fence[0];emit(this.notices.code,next);continue;
      }
      if(beginning&&(line.startsWith('    ')||line.startsWith('\t'))){
        if(!complete)break;
        emit(this.indented?'':this.notices.code,next);
        this.indented=true;continue;
      }
      this.indented=false;
      if(line.includes('|')){
        if(!complete)break;
        const followingEnd=source.indexOf('\n',next);
        if(!this.table&&!final&&followingEnd<0)break;
        const following=source.slice(next,followingEnd<0?source.length:followingEnd);
        if(this.table||(following.includes('|')&&/^[-|: \t\r]+$/.test(following))){
          emit(this.table?'':this.notices.table,next);this.table=true;continue;
        }
      }
      this.table=false;
      let i=this.offset,text='',blocked=false;
      while(i<end){
        const ch=source[i],code=ch==='`';
        const url=/^(https?:\/\/|www\.)/i.test(source.slice(i,i+8));
        if(code||url||ch==='['||ch==='<'){
          let close=-1;
          if(code){
            let j=i+1;
            while(j<end&&source[j]==='`')j++;
            const marker=source.slice(i,j),last=source.indexOf(marker,j);
            if(last>=0)close=last+marker.length;
          }else if(ch==='['){
            const label=source.indexOf(']',i+1);
            if(label>=0){
              const opener=source[label+1];
              const last=opener==='('||opener==='['?source.indexOf(opener==='('?')':']',label+2):label;
              if(last>=0)close=last+1;
            }
          }else if(ch==='<'){
            const last=source.indexOf('>',i+1);
            if(last>=0)close=last+1;
          }else{
            let j=i+1;
            while(j<end&&!/[\s，。！？；、）＞]/u.test(source[j]))j++;
            if(complete||j!==end)close=j;
          }
          if(close<0&&!complete){blocked=true;break;}
          text+=code?this.notices.code:this.notices.link;
          i=close<0?end:Math.min(close,end);
        }else{
          text+=ch;i++;
          if('。！？!?'.includes(ch)||(ch==='.'&&/\s/u.test(source[i]||'')))break;
        }
      }
      if(blocked||(i===end&&!complete&&!/[。！？!?]$/u.test(text)))break;
      emit(readableAnswer(text),i===end?next:i);
    }
    return parts;
  }
}

export class ChatSentenceReader {
  private parts:SpokenSentences;
  private queue:string[]=[];
  private playing=false;
  private final=false;
  private closed=false;
  constructor(readonly owner:string,readonly run:string,notices:SpokenNotices,
    private play:(text:string,next:()=>void)=>void){
    this.parts=new SpokenSentences(notices);
  }
  get active():boolean{return !this.closed;}
  // A manual stop invalidates the entire pending suffix. The next accepted
  // sentence is advanced only by the previous utterance's completion callback.
  cancel():boolean{
    const stop=this.playing&&!this.closed;
    this.closed=true;this.queue=[];return stop;
  }
  observe(owner:string,phase:string,run:string,text?:string):void{
    if(this.closed)return;
    if(owner!==this.owner||run!==this.run||
      (this.playing?!['preparing','playing','paused'].includes(phase):phase!=='idle')){
      this.cancel();return;
    }
    if(!this.final&&text!==undefined)this.feed(text,false);
  }
  finish(text:string):void{if(!this.closed&&!this.final)this.feed(text,true);}
  private feed(text:string,final:boolean):void{
    this.final=final;
    for(const part of this.parts.feed(text,final))this.queue.push(part.text);
    this.advance();
  }
  private advance():void{
    if(this.closed||this.playing)return;
    const text=this.queue.shift();
    if(!text){if(this.final)this.closed=true;return;}
    this.playing=true;
    let used=false;
    this.play(text,()=>{
      if(this.closed||used)return;
      used=true;
      this.playing=false;
      this.advance();
    });
  }
}
