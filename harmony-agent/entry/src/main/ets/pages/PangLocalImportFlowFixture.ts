// Dedicated Previewer-only app flow. Fixed fabricated text, all stores in
// memory, no actual picker/file, credential, model request or tool dispatch.
import { ConversationRepository } from '../core/conversations';
import { DraftRepository } from '../core/drafts';
import { ProfileRepository } from '../core/profiles';
import { FoundationController } from '../core/foundation/controller';
import { ConversationImportSource } from '../core/import/conversationPreview';

export interface LocalImportFlowFixture {
  controller:FoundationController;
  selectedInputs:()=>number;
  rejectedRequests:()=>number;
  existingId:()=>string;
}
const syntheticMapping={root:{id:'root',parent:null,message:null},question:{id:'question',parent:'root',
      message:{author:{role:'user'},content:{content_type:'text',parts:['Synthetic imported question']}}},
      answer:{id:'answer',parent:'question',
        message:{author:{role:'assistant'},content:{content_type:'text',parts:['Synthetic imported answer']}}}};
function pagedChatGptExport():string {
  // The real preview selects across all pages. Supply only raw export records.
  const rows=Array.from({length:51},(_,index)=>({
    id:'external-page-'+(index+1),title:'Import page '+(index+1),current_node:'answer',mapping:syntheticMapping
  }));
  return JSON.stringify(rows);
}
const fixtures:Partial<Record<ConversationImportSource,string>>={
  chatgpt:JSON.stringify([{id:'external-fixture-chatgpt',title:'Import fixture ChatGPT',current_node:'answer',
    mapping:syntheticMapping}]),
  claude:JSON.stringify([{uuid:'external-fixture-claude',name:'Import fixture Claude',chat_messages:[
    {uuid:'c-question',sender:'human',text:'Synthetic Claude question'},
    {uuid:'c-answer',sender:'assistant',content:[{type:'text',text:'Synthetic Claude answer'}]}]}])
};
const subsetFixture=JSON.stringify(['Keep','Exclude'].map((name,i)=>({uuid:'external-subset-'+i,name:'Import subset '+name,chat_messages:[
    {uuid:'q-'+i,sender:'human',text:'Synthetic subset '+name+' question'},
    {uuid:'a-'+i,sender:'assistant',text:'Synthetic subset '+name+' answer'}
]})));
export function createLocalImportFlowFixture(subset:boolean=false):LocalImportFlowFixture {
  let seq=0,inputs=0,requests=0,existing='';
  const fixtureNow=1000;
  const next=():string=>'import-flow-'+(++seq);
  const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const profiles=new ProfileRepository(memory(),{put:async()=>{throw Error('Fixture has no credentials');},
    get:async()=>{throw Error('Fixture has no credentials');},remove:async()=>{throw Error('Fixture has no credentials');}},next);
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),next,()=>fixtureNow,()=>controller?.changed(),2);
  const drafts=new DraftRepository(memory());
  controller=new FoundationController({chats,profiles,drafts,uuid:next,
    transport:()=>({post:async()=>{requests++;throw Error('Fixture forbids requests');},cancel:()=>{}}),
    // Actual app sidebar requires a date context. Use the same fabricated
    // clock as the stored fixture, never device time or external data.
    paneDate:()=>({now:fixtureNow,locale:'zh',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'昨天',recentLabel:'最近',
      formatter:{calendarDate:(ms:number)=>{const d=new Date(ms);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},
      format:(ms:number)=>new Date(ms).toISOString().slice(11,16),mediumDate:(ms:number)=>new Date(ms).toISOString().slice(0,10)}}),
    testOnlyLocalImportInput:async(source,stillCurrent)=>{
      if(!stillCurrent())return null;
      inputs++;
      if(subset&&source==='chatgpt')return pagedChatGptExport();
      return subset&&source==='claude'?subsetFixture:fixtures[source]??null;
    },
    load:async()=>{
      await profiles.load();await chats.load();await drafts.load();
      if(!existing){
        existing=await chats.create('','chat');
        const turn=await chats.begin(existing,'Retained fixture question','','','chat');
        await chats.finish(existing,turn.turnId,'completed','Retained fixture answer');
        await chats.rename(existing,'Retained import fixture');
      }
    }});
  return {controller,selectedInputs:()=>inputs,rejectedRequests:()=>requests,existingId:()=>existing};
}
