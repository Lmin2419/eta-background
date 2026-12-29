// Android ConversationLongImage.project and MessageSelectionBottomBar at bc970716.
// Pure ordinary local terminal text projection ONLY: no renderer, picker, file,
// clipboard, model, gallery, image, sharing or production message-selection route.
import { validAttachment, isChatImage } from '../media/attachmentKeys';
import type { Conversation, ChatTurn } from '../../conversations';
import { AgentFileReferencePromptCodec } from '../../eta/model/agentFileReferencePrompt';
export interface ExplicitLongImageSelection { conversationId:string; messageIds:readonly string[] }
export interface LongImageTextBlock { speaker:'user'|'assistant';text:string;omittedImages?:number }
// These are ConversationLongImage.render budgets, not MessageSelection text limits.
export const ARTICLE_LIMITS={blocks:2000,characters:300_000,blockCharacters:100_000,pages:300};
const {blocks:MAX_BLOCKS,characters:MAX_INPUT_CHARS,blockCharacters:MAX_BLOCK_CHARS}=ARTICLE_LIMITS;
const HEADER='# Files mentioned by the user:';
function envelope(text:string):boolean{return text===HEADER||text.startsWith(HEADER+'\n')||text.startsWith(HEADER+'\r');}
function terminal(turn:ChatTurn):boolean{return turn.mode==='chat'&&(turn.status==='completed'||turn.status==='failed'||turn.status==='stopped'||turn.status==='interrupted');}
/** Use exact existing UI message IDs from durable ordinary chat turn identities
 * (`<turn>-user`/`<turn>-assistant` in foundationChatMessages). Every explicit
 * selection must resolve exactly once; never silently export a smaller subset.
 * Count only validated sandbox image keys. No image bytes, paths or filenames
 * leave the conversation, and no assistant receives the user’s image count.
 * Literal user-authored text stays uninterpreted; internal reference metadata is stripped. */
export function projectSelectedLongImageText(conversation:Conversation|null,selection:ExplicitLongImageSelection):LongImageTextBlock[]|null {
  return selectedBlocks(conversation,selection,true);
}
/** Android selectionPlainText does not inherit bitmap or article budgets. */
export function projectSelectedChatText(conversation:Conversation|null,selection:ExplicitLongImageSelection):LongImageTextBlock[]|null {
  return selectedBlocks(conversation,selection,false);
}
function selectedBlocks(conversation:Conversation|null,selection:ExplicitLongImageSelection,image:boolean):LongImageTextBlock[]|null {
  if(!conversation||conversation.mode!=='chat'||!selection||selection.conversationId!==conversation.id||!Array.isArray(selection.messageIds)||!selection.messageIds.length||(image&&selection.messageIds.length>MAX_BLOCKS))return null;
  const requested=new Set<string>();for(const id of selection.messageIds){if(typeof id!=='string'||!id||requested.has(id))return null;requested.add(id);}
  const found=new Set<string>(),blocks:LongImageTextBlock[]=[];let length=0;
  for(const turn of conversation.turns){
    const userId=turn.id+'-user',assistantId=turn.id+'-assistant';
    for(const speaker of ['user','assistant'] as const){
      const id=speaker==='user'?userId:assistantId;if(!requested.has(id))continue;
      const keys=turn.attachments??[];
      if(found.has(id)||!terminal(turn)||!Array.isArray(keys)||keys.some(k=>typeof k!=='string'||!validAttachment(k)))return null;
      found.add(id);
      const omittedImages=speaker==='user'?keys.filter(isChatImage).length:0;
      let text=speaker==='user'?turn.request:turn.reply;
      if(typeof text!=='string'||(image&&text.length>MAX_BLOCK_CHARS))return null;
      if(speaker==='user'){
        const parsed=AgentFileReferencePromptCodec.parse(text);
        if(envelope(text)&&parsed.references.length===0)return null;
        text=parsed.request;
      }
      // Malformed or nested envelope (including an assistant echo) is not text
      // eligible for this narrow projection. Do not emit internal path headers.
      if(envelope(text)||(!text.trim()&&!omittedImages)||(image&&text.length>MAX_BLOCK_CHARS))return null;
      length+=text.length;if(image&&length>MAX_INPUT_CHARS)return null;
      blocks.push(omittedImages?{speaker,text,omittedImages}:{speaker,text});
    }
  }
  return found.size===requested.size&&blocks.length===requested.size?blocks:null;
}

/** ConversationLongImage appends the localized omission note before measuring pages. */
export function composeLongImageText(blocks:LongImageTextBlock[],format:(n:number)=>string):void {
  for(const block of blocks){
    if(!block.omittedImages)continue;
    const note=format(block.omittedImages);
    if(!note.trim())throw Error('Missing localized image count');
    block.text+=(block.text?'\n\n':'')+note;
  }
}
