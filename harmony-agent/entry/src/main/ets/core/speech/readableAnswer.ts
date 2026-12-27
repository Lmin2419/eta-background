// Ported from agent/voice/SpeechText.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { StreamingGfmParserSession } from '../eta/markdown/streamingGfmParser';
import { MarkdownBlock } from '../eta/markdown/markdownModel';

function readable(blocks:MarkdownBlock[]):string{
  const lines:string[]=[];
  for(const block of blocks){
    if(block.kind==='paragraph'||block.kind==='heading')lines.push(block.text.text);
    else if(block.kind==='quote'||block.kind==='alert')lines.push(readable(block.blocks));
    else if(block.kind==='list'){
      for(const item of block.items){
        const marker=item.number===null?'':'第 '+item.number+' 项：';
        const check=item.checked===null?'':item.checked?'已完成：':'未完成：';
        lines.push(marker+check+readable(item.blocks));
      }
    }
    // Code fences, tables, display math and horizontal rules are omitted.
  }
  return lines.join('\n');
}

/** Speak only the displayed label of a Markdown link. Drop images and HTML before
 * parsing, since the renderer treats an unlabelled image as its destination. */
export function readableAnswer(content:string):string{
  const markdown=content.replace(/!\[[^\]\n]*\](?:\([^\n]*?\)|\[[^\]\n]*\])?/g,' ')
    .replace(/<!--[\s\S]*?(?:-->|$)/g,' ')
    .replace(/<(script|style|pre|table|details)\b[^>]*>[\s\S]*?(?:<\/\1\s*>|$)/gi,' ')
    .replace(/<\/?[a-z][^>\n]*>/gi,' ');
  const doc=new StreamingGfmParserSession().parse(markdown,true).document;
  return readable(doc.blocks).replace(/(?:https?:\/\/|www\.|mailto:)[^\s<>"，。！？、；：]+/gi,' ')
    .replace(/[\u0000-\u0009\u000b-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g,' ')
    .replace(/[ \t]+/g,' ').replace(/\n{3,}/g,'\n\n').trim();
}
