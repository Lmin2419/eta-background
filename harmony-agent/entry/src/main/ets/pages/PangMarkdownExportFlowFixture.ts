// Previewer only: explicit own synthetic conversation selection, no native picker,
// file, network or tool dispatch. The synthetic destination always cancels.
import { ConversationRepository } from '../core/conversations';
import { DraftRepository } from '../core/drafts';
import { ProfileRepository } from '../core/profiles';
import { FoundationController } from '../core/foundation/controller';
import { ExportLabels, ConversationMarkdownExporter } from '../core/eta/conversationMarkdownExporter';

const labels:ExportLabels={user:'User',assistant:'Assistant',thinking:'Thinking',toolLineFormat:'%s %s',
  toolsLineFormat:'%s',argumentsFormat:'%s',resultFormat:'%s',imagesFormat:'%d',toolStatusRunning:'Running',
  toolStatusSuccess:'Success',toolStatusFailed:'Failed',toolStatusUnknown:'Unknown',noticeStopped:'Stopped',
  noticeEmptyResult:'Empty',noticeModelRetry:'Retry',noticeRuntimeFailed:'Failed',noticeInterrupted:'Interrupted'};
export const MARKDOWN_EXPORT_FIXTURE_TEXT='# Export source A\n\n## User\n\nSynthetic 中文 question A\n\n## Assistant\n\nSynthetic 日本語 answer A\n';
export interface MarkdownExportFlowFixture{
  controller:FoundationController;
  sourceId:()=>string;
  selectedOtherId:()=>string;
  attempts:()=>number;
  rejectedRequests:()=>number;
  capturedName:()=>string;
  capturedText:()=>string;
}
export function createMarkdownExportFlowFixture():MarkdownExportFlowFixture{
  let seq=0,source='',other='',attempts=0,requests=0,name='',text='';
  const now=1000,next=():string=>'markdown-flow-'+(++seq);
  const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const profiles=new ProfileRepository(memory(),{put:async()=>{throw Error('No fixture credentials');},
    get:async()=>{throw Error('No fixture credentials');},remove:async()=>{throw Error('No fixture credentials');}},next);
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),next,()=>now,()=>controller?.changed(),2),drafts=new DraftRepository(memory());
  controller=new FoundationController({chats,profiles,drafts,uuid:next,
    transport:()=>({post:async()=>{requests++;throw Error('No fixture requests');},cancel:()=>{}}),
    paneDate:()=>({now,locale:'zh',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'昨天',recentLabel:'最近',
      formatter:{calendarDate:(ms:number)=>{const d=new Date(ms);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},
      format:(ms:number)=>new Date(ms).toISOString().slice(11,16),mediumDate:(ms:number)=>new Date(ms).toISOString().slice(0,10)}}),
    exportLabels:()=>labels,exportName:(title:string)=>ConversationMarkdownExporter.defaultFileName(title,'conversation',now),
    exportMarkdown:async(fileName:string,markdown:string)=>{attempts++;name=fileName;text=markdown;return false;},
    load:async()=>{
      await profiles.load();await chats.load();await drafts.load();
      if(!source){
        source=await chats.create('','chat');
        const a=await chats.begin(source,'Synthetic 中文 question A','','','chat');
        await chats.finish(source,a.turnId,'completed','Synthetic 日本語 answer A');
        await chats.rename(source,'Export source A');
        other=await chats.create('','chat');
        const b=await chats.begin(other,'Synthetic selected question B','','','chat');
        await chats.finish(other,b.turnId,'completed','Synthetic selected answer B');
        await chats.rename(other,'Selected source B');
      }
    }});
  return {controller,sourceId:()=>source,selectedOtherId:()=>other,attempts:()=>attempts,rejectedRequests:()=>requests,
    capturedName:()=>name,capturedText:()=>text};
}
